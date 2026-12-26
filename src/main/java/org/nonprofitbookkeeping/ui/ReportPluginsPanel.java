package org.nonprofitbookkeeping.ui;

import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import org.nonprofitbookkeeping.report.ReportDefinition;
import org.nonprofitbookkeeping.report.ReportPluginStore;
import org.nonprofitbookkeeping.report.ReportPlugins;
import org.nonprofitbookkeeping.service.ApplicationPermission;

import java.io.IOException;

/** Administration page for optional report packages shared by this desktop user's companies. */
final class ReportPluginsPanel implements AppPanel
{
    private final ScrollPane root = new ScrollPane();
    private final Label summary = new Label();
    private final Label feedback = new Label();
    private final Button install = new Button("Install plugin…");
    private final Button update = new Button("Update plugin…");
    private final Button remove = new Button("Uninstall…");
    private final CheckBox enabled = new CheckBox("Enable SCA reports on next start");

    /** Builds the manager without opening a company database or changing the active catalog. */
    ReportPluginsPanel()
    {
        var heading = new Label("SCA reports");
        heading.getStyleClass().add("title");
        var description = new Label("Workbook Summary, WorkbookTables, Checks and Transfers, NMR reports "
                + "and the Exchequer layouts for Balance Sheet and Income Statement.");
        var scope = new Label("Applies to every company opened by this desktop user. "
                + "Restart the application after making changes. Accounting records stay in place.");
        for (var label : new Label[]{summary, description, scope, feedback})
            label.setWrapText(true);
        summary.setId("reportPluginStatus");
        feedback.setId("reportPluginFeedback");
        install.setId("reportPluginInstall");
        update.setId("reportPluginUpdate");
        remove.setId("reportPluginUninstall");
        enabled.setId("reportPluginEnabled");
        enabled.setWrapText(true);
        install.setOnAction(event -> choosePackage());
        update.setOnAction(event -> choosePackage());
        remove.setOnAction(event -> confirmRemoval());
        enabled.setOnAction(event -> applyChange(store -> store.setEnabled(enabled.isSelected())));
        var actions = new FlowPane(10, 8, install, update, remove);
        var content = new VBox(12, heading, summary, description, enabled, actions, scope, feedback);
        content.setPadding(new Insets(18));
        content.setMaxWidth(720);
        root.setContent(content);
        root.setFitToWidth(true);
        root.setId("reportPlugins");
        for (var control : new ButtonBase[]{install, update, remove, enabled})
            UiPermissionGate.gate(control, ApplicationPermission.SECURITY_ADMIN, "Manage report plugins");
    }

    /** Synchronizes controls with the persisted choice and the running catalog. */
    @Override public void onPanelShown()
    {
        boolean external = ReportPlugins.isLauncherManaged();
        boolean running = ReportPlugins.isAvailable(ReportDefinition.WORKBOOK_SUMMARY);
        var state = UiServiceRegistry.reportPluginStore().state();
        boolean absent = state == ReportPluginStore.State.ABSENT;
        boolean damaged = state == ReportPluginStore.State.INCOMPATIBLE;
        enabled.setSelected(external || state == ReportPluginStore.State.ENABLED);
        enabled.setDisable(external || absent || damaged);
        install.setDisable(external || !absent);
        update.setDisable(external || absent);
        remove.setDisable(external || absent);
        String next = switch (state)
        {
            case ABSENT -> "Not installed";
            case DISABLED -> "Disabled";
            case ENABLED -> "Enabled";
            case INCOMPATIBLE -> "Package needs repair. Update it using the matching JAR or uninstall it.";
        };
        summary.setText(external
                ? "Enabled by the launcher. Restart without the report plugin classpath entry to manage it here."
                : "Current session • " + (running ? "Enabled" : "Inactive") + "     Next start • " + next);
    }

    /** Chooses the optional JAR without modifying the current installation on cancel. */
    private void choosePackage()
    {
        var chooser = new FileChooser();
        chooser.setTitle("Select the SCA reports package");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Report plugin (*.jar)", "*.jar"));
        var file = chooser.showOpenDialog(root.getScene().getWindow());
        if (file != null)
            applyChange(store -> store.install(file.toPath()));
    }

    /** Confirms removal of the managed copy and leaves the original download intact. */
    private void confirmRemoval()
    {
        var dialog = new Alert(Alert.AlertType.CONFIRMATION,
                "Remove the installed copy for all companies on this desktop account? "
                        + "Your original file and accounting data will be kept.", ButtonType.CANCEL, ButtonType.OK);
        dialog.setHeaderText("Uninstall SCA reports?");
        dialog.initOwner(root.getScene().getWindow());
        if (dialog.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK)
            applyChange(ReportPluginStore::uninstall);
    }

    /** An authenticated change to the next launch. */
    @FunctionalInterface
    private interface Change
    {
        /**
         * Performs the requested package change.
         * @param store current authorized store
         * @throws IOException if validation or storage fails
         */
        void apply(ReportPluginStore store) throws IOException;
    }

    /**
     * Refreshes from disk after success or failure so a rejected change cannot appear saved.
     * @param change operation to perform
     */
    private void applyChange(Change change)
    {
        try
        {
            change.apply(UiServiceRegistry.reportPluginStore());
            feedback.setText("Saved. Restart the application to use the new selection.");
        }
        catch (IOException | RuntimeException failure)
        {
            feedback.setText("Plugin change failed. " + UiErrors.safeMessage(failure));
        }
        onPanelShown();
    }

    /** @return label used by the administration workspace */
    @Override public String title()
    {
        return "Plugins";
    }

    /** @return scrollable plugin controls */
    @Override public Node root()
    {
        return root;
    }
}
