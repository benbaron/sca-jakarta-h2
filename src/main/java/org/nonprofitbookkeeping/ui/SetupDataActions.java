package org.nonprofitbookkeeping.ui;

import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import org.nonprofitbookkeeping.interchange.sclx.SclxImportPreview;
import org.nonprofitbookkeeping.interchange.sclx.SetupDataTransfer.Section;
import org.nonprofitbookkeeping.service.ApplicationPermission;

import java.nio.file.Path;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Workspace SCLX commands and inline review for one master-data section. */
final class SetupDataActions
{
    private final FlowPane actions;
    private final Section section;
    private final AppPanel panel;
    private final VBox root = new VBox(5);
    private final Label status = Wizard.label("");
    private final TextArea details = new TextArea();
    private final Button read = new Button("Import SCLX…");
    private final Button write = new Button("Export SCLX…");
    private final Button commit = new Button("Import reviewed records");
    private final Button dismiss = new Button("Cancel review");
    private Path source;
    private SclxImportPreview preview;
    private CoaJsonReviewPane.Scope scope;

    static Section section(AppPanelId id)
    {
        return switch (id)
        {
            case FUNDS -> Section.FUNDS;
            case COUNTERPARTIES -> Section.PAYEES;
            case MERCHANTS -> Section.MERCHANTS;
            case BANKING -> Section.BANKING;
            case ACTIVITIES -> Section.EVENTS;
            case BUDGET_CATEGORIES -> Section.BUDGET_CATEGORIES;
            default -> null;
        };
    }

    static VBox install(FlowPane actions, Section section, AppPanel panel)
    {
        return new SetupDataActions(actions, section, panel).root;
    }

    private SetupDataActions(FlowPane actions, Section section, AppPanel panel)
    {
        this.actions = actions;
        this.section = section;
        this.panel = panel;
        read.setId("setupImportJson");
        write.setId("setupExportJson");
        actions.getChildren().addAll(read, write, commit, dismiss);
        UiPermissionGate.gate(read, ApplicationPermission.BOOKKEEPING_WRITE, "Review a setup import");
        UiPermissionGate.gate(write, ApplicationPermission.EXPORT, "Export setup SCLX");
        UiPermissionGate.gate(commit, ApplicationPermission.BOOKKEEPING_WRITE, "Import setup records");
        read.setOnAction(event -> preview());
        write.setOnAction(event -> export());
        commit.setOnAction(event -> commit());
        dismiss.setOnAction(event -> clear());
        details.setEditable(false);
        details.setWrapText(true);
        details.setPrefRowCount(4);
        status.managedProperty().bind(status.textProperty().isNotEmpty());
        root.getChildren().addAll(actions, status, details);
        clear();
    }

    private void preview()
    {
        if (panel.hasUnsavedChanges())
        {
            status.setText("Save or cancel this panel’s edits before importing.");
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Choose workspace SCLX");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("SCLX files", "*.sclx", "*.json"));
        var file = chooser.showOpenDialog(actions.getScene().getWindow());
        if (file == null) return;
        clear();
        source = file.toPath();
        scope = CoaJsonReviewPane.Scope.current();
        var service = UiServiceRegistry.setupDataTransfer(scope);
        run("Reading " + file.getName() + "…", () -> service.preview(section, source), result ->
        {
            preview = result;
            status.setText("Review " + file.getName() + " for " + result.targetCompanyCode() + ".");
            var text = new StringBuilder();
            result.operation().items().forEach(item -> text.append(item.entityType()).append("  ")
                    .append(item.externalId()).append("  ").append(item.identityMatch()).append('\n'));
            result.operation().messages().forEach(message -> text.append(message.message()).append('\n'));
            details.setText(text.toString());
            Wizard.show(details, true);
            Wizard.show(dismiss, true);
            Wizard.show(commit, !result.hasBlockingErrors());
        });
    }

    private void commit()
    {
        if (preview == null || !scope.currentScope() || panel.hasUnsavedChanges() || panel.root().isDisabled())
        {
            status.setText("Return to the original company and save or cancel your edits before importing.");
            return;
        }
        var service = UiServiceRegistry.setupDataTransfer(scope);
        run("Importing reviewed records…", () -> service.commit(section, source, preview), result ->
        {
            if (result.committed())
            {
                clear();
                panel.onPanelShown();
                status.setText("Imported " + result.counts().created() + " new records.");
            }
            else
            {
                status.setText(result.messages().stream().filter(message -> message.blocking())
                        .map(message -> message.message()).findFirst().orElse("Import could not be completed."));
            }
        }, true);
    }

    private void export()
    {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export workspace SCLX");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("SCLX files", "*.sclx"));
        chooser.setInitialFileName(section.name().toLowerCase(Locale.ROOT).replace('_', '-') + ".sclx");
        var file = chooser.showSaveDialog(actions.getScene().getWindow());
        if (file == null) return;
        Path target = SclxExportCoordinator.normalizeSclxPath(file.toPath());
        var service = UiServiceRegistry.setupDataTransfer(CoaJsonReviewPane.Scope.current());
        run("Exporting saved records…", () -> service.export(section, target),
                path -> status.setText("Exported " + path.getFileName() + "."));
    }

    private <T> void run(String message, Supplier<T> work, Consumer<T> completed)
    {
        run(message, work, completed, false);
    }

    private <T> void run(String message, Supplier<T> work, Consumer<T> completed, boolean lockEditor)
    {
        root.setDisable(true);
        boolean lock = lockEditor && !panel.root().disableProperty().isBound();
        if (lock) panel.root().setDisable(true);
        status.setText(message);
        UiAsync.run("setup-data", work, result ->
        {
            root.setDisable(false);
            if (lock) panel.root().setDisable(false);
            completed.accept(result);
        }, failure ->
        {
            root.setDisable(false);
            if (lock) panel.root().setDisable(false);
            status.setText(UiErrors.safeMessage(failure));
        });
    }

    private void clear()
    {
        preview = null;
        status.setText("");
        Wizard.show(details, false);
        Wizard.show(commit, false);
        Wizard.show(dismiss, false);
    }
}
