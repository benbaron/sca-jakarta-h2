package org.nonprofitbookkeeping.ui;

import javafx.application.Platform;
import javafx.scene.Group;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.util.Map;

/** Displays a panel's existing maintenance view in a single owned desktop window. */
final class DetachedMaintenanceWindow
{
    private Parent launcher;
    private final Parent view;
    private Parent windowContent;
    private String title;
    private Map<AppCommand, Runnable> commands;
    private Stage stage;
    private boolean waitingForScene;
    private javafx.beans.value.ChangeListener<Scene> anchorListener;
    private final javafx.beans.property.ReadOnlyBooleanWrapper showing = new javafx.beans.property.ReadOnlyBooleanWrapper();

    DetachedMaintenanceWindow(Parent launcher, Parent view, String title, AppPanelId panelId,
                              Button newRecord, Button saveRecord)
    {
        this(launcher, view, title, panelId,
                Map.of(AppCommand.NEW_ACTIVE, newRecord::fire, AppCommand.SAVE_ACTIVE, saveRecord::fire));
    }

    DetachedMaintenanceWindow(Parent launcher, Parent view, String title, AppPanelId panelId,
                              Map<AppCommand, Runnable> commands)
    {
        this(launcher, view, title, commands);
        view.disableProperty().bind(launcher.disabledProperty());
        CompanyTableStateBinder.applyProductionPanel(view, panelId);
        PanelViewport.prepare(view, "panel-" + panelId.name());
    }

    DetachedMaintenanceWindow(Parent launcher, Parent view, String title, Map<AppCommand, Runnable> commands)
    {
        this.view = view;
        mount(launcher, view, title, commands);
    }

    void mount(Parent anchor, Parent content, String title, Map<AppCommand, Runnable> commands)
    {
        dispose();
        launcher = anchor;
        windowContent = content;
        this.title = title;
        this.commands = Map.copyOf(commands);
        content.getStyleClass().add("production-workspace");
        FullTextTooltipInstaller.install(content);
        WorkspaceTextContrastEnforcer.install(content);
        anchorListener = (observable, before, after) ->
        {
            if (before != null && before != after) close();
            if (after != null && waitingForScene)
            {
                waitingForScene = false;
                Platform.runLater(() -> { if (launcher == anchor) show(); });
            }
        };
        anchor.sceneProperty().addListener(anchorListener);
    }

    Button launcherButton(String label, String id)
    {
        var button = new Button(label);
        button.setId(id);
        button.setOnAction(event -> show());
        return button;
    }

    Parent view() { return view; }
    Parent windowContent() { return windowContent; }
    javafx.beans.property.ReadOnlyBooleanProperty showingProperty() { return showing.getReadOnlyProperty(); }

    boolean ownsFocusedWindow()
    {
        if (stage == null) return false;
        return Window.getWindows().stream().filter(Window::isFocused).anyMatch(window -> isOwnedBy(window, stage));
    }

    private static boolean isOwnedBy(Window window, Window ancestor)
    {
        for (Window current = window; current instanceof Stage owned; current = owned.getOwner())
        {
            if (current == ancestor) return true;
        }
        return false;
    }

    void showWhenMounted()
    {
        if (launcher == null) return;
        if (launcher.getScene() == null) waitingForScene = true;
        else show();
    }

    void show()
    {
        if (launcher == null) return;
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
        var scene = new Scene(windowContent, 980, 720);
        scene.getStylesheets().setAll(ownerScene.getStylesheets());
        var workspace = authenticatedOwner(owner);
        if (workspace != null)
        {
            var closeTabs = GlobalCommandRegistry.definition(AppCommand.CLOSE_ALL_TABS);
            scene.getAccelerators().put(closeTabs.accelerator(), () -> workspace.executeCommand(closeTabs.command()));
            scene.addEventFilter(javafx.scene.input.KeyEvent.ANY, event -> workspace.recordUserActivity());
            scene.addEventFilter(javafx.scene.input.MouseEvent.ANY, event -> workspace.recordUserActivity());
        }
        commands.forEach((command, action) ->
                scene.getAccelerators().put(GlobalCommandRegistry.definition(command).accelerator(), action));
        window.setScene(scene);
        window.setOnHidden(event ->
        {
            stopThemeUpdates.run();
            scene.setRoot(new Group());
            window.setScene(null);
            stage = null;
            showing.set(false);
        });
        stage = window;
        window.show();
        showing.set(window.isShowing());
    }

    void close()
    {
        waitingForScene = false;
        if (stage != null) stage.hide();
    }

    void dispose()
    {
        close();
        if (launcher != null && anchorListener != null) launcher.sceneProperty().removeListener(anchorListener);
        launcher = null;
        anchorListener = null;
    }

    private void applyTheme(org.nonprofitbookkeeping.model.AppPreferencesState preferences)
    {
        var theme = preferences.themePreference();
        AtlantaFxThemeManager.styleWorkspace(windowContent, theme);
        WorkspaceTextContrastEnforcer.apply(windowContent, AtlantaFxThemeManager.isDark(theme));
    }

    private static AuthenticatedWorkspaceRoot authenticatedOwner(Window owner)
    {
        for (Window current = owner; current != null; current = current instanceof Stage stage ? stage.getOwner() : null)
        {
            if (current.getScene() != null && current.getScene().getRoot() instanceof AuthenticatedWorkspaceRoot workspace)
                return workspace;
        }
        return null;
    }
}
