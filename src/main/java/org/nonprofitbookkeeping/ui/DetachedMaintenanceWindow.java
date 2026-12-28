package org.nonprofitbookkeeping.ui;

import javafx.application.Platform;
import javafx.scene.Group;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.stage.Stage;

/** Displays a panel's existing maintenance view in a single owned desktop window. */
final class DetachedMaintenanceWindow
{
    private final Parent launcher;
    private final Parent view;
    private final String title;
    private final Button newRecord;
    private final Button saveRecord;
    private Stage stage;

    DetachedMaintenanceWindow(Parent launcher, Parent view, String title, AppPanelId panelId,
                              Button newRecord, Button saveRecord)
    {
        this.launcher = launcher;
        this.view = view;
        this.title = title;
        this.newRecord = newRecord;
        this.saveRecord = saveRecord;
        view.getStyleClass().add("production-workspace");
        view.disableProperty().bind(launcher.disabledProperty());
        CompanyTableStateBinder.applyProductionPanel(view, panelId);
        PanelViewport.prepare(view, "panel-" + panelId.name());
        FullTextTooltipInstaller.install(view);
        WorkspaceTextContrastEnforcer.install(view);
        launcher.sceneProperty().addListener((observable, before, after) ->
        {
            if (before != null && before != after) close();
        });
    }

    Button launcherButton(String label, String id)
    {
        var button = new Button(label);
        button.setId(id);
        button.setOnAction(event -> show());
        return button;
    }

    Parent view() { return view; }

    void showWhenMounted()
    {
        if (launcher.getScene() == null) Platform.runLater(this::show);
        else show();
    }

    void show()
    {
        Scene ownerScene = launcher.getScene();
        if (ownerScene == null || ownerScene.getWindow() == null || !ownerScene.getWindow().isShowing()) return;
        if (stage != null)
        {
            stage.toFront();
            stage.requestFocus();
            return;
        }

        var owner = ownerScene.getWindow();
        var window = new Stage();
        window.initOwner(owner);
        window.setTitle(title);
        window.setMinWidth(420);
        window.setMinHeight(420);
        if (owner instanceof Stage parent) window.getIcons().setAll(parent.getIcons());
        var session = MainWindow.sharedSessionState();
        applyTheme(session.preferences());
        Runnable stopThemeUpdates = session.onPreferencesChanged(this::applyTheme);
        var scene = new Scene(view, 980, 720);
        scene.getStylesheets().setAll(ownerScene.getStylesheets());
        if (ownerScene.getRoot() instanceof AuthenticatedWorkspaceRoot workspace)
        {
            GlobalShortcuts.install(scene, workspace);
            scene.addEventFilter(javafx.scene.input.KeyEvent.ANY, event -> workspace.recordUserActivity());
            scene.addEventFilter(javafx.scene.input.MouseEvent.ANY, event -> workspace.recordUserActivity());
        }
        scene.getAccelerators().put(GlobalCommandRegistry.definition(AppCommand.NEW_ACTIVE).accelerator(), newRecord::fire);
        scene.getAccelerators().put(GlobalCommandRegistry.definition(AppCommand.SAVE_ACTIVE).accelerator(), saveRecord::fire);
        window.setScene(scene);
        window.setOnHidden(event ->
        {
            stopThemeUpdates.run();
            scene.setRoot(new Group());
            window.setScene(null);
            stage = null;
        });
        stage = window;
        window.show();
    }

    void close()
    {
        if (stage != null) stage.hide();
    }

    private void applyTheme(org.nonprofitbookkeeping.model.AppPreferencesState preferences)
    {
        var theme = preferences.themePreference();
        AtlantaFxThemeManager.styleWorkspace(view, theme);
        WorkspaceTextContrastEnforcer.apply(view, AtlantaFxThemeManager.isDark(theme));
    }
}
