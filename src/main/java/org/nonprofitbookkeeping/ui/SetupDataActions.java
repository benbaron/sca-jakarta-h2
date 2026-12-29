package org.nonprofitbookkeeping.ui;

import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TextArea;
import javafx.scene.Node;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import org.nonprofitbookkeeping.interchange.InterchangeIdentityMatch;
import org.nonprofitbookkeeping.interchange.InterchangeMessageSeverity;
import org.nonprofitbookkeeping.interchange.InterchangeValidationMessage;
import org.nonprofitbookkeeping.interchange.sclx.SclxImportConflictChoice;
import org.nonprofitbookkeeping.interchange.sclx.SclxImportConflictSelection;
import org.nonprofitbookkeeping.interchange.sclx.SclxImportEntityPreview;
import org.nonprofitbookkeeping.interchange.sclx.SclxImportPreview;
import org.nonprofitbookkeeping.interchange.sclx.SetupDataTransfer.Section;
import org.nonprofitbookkeeping.service.ApplicationPermission;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Workspace SCLX commands and inline review for one master-data section. */
final class SetupDataActions
{
    private final FlowPane actions;
    private final Section section;
    private final AppPanel panel;
    private final BorderPane workspace;
    private final Node editor;
    private final VBox root = new VBox(5);
    private final PanelStatus status = new PanelStatus();
    private final PanelStatus warnings = new PanelStatus();
    private final TextArea details = new TextArea();
    private final Button read = new Button("Import SCLX…");
    private final Button write = new Button("Export SCLX…");
    private final Button commit = new Button("Import reviewed records");
    private final ErrorAction chooseAnother = new ErrorAction("setupImportChooseAnother");
    private final MenuButton existingRecords = new MenuButton("Open existing record");
    private final ErrorAction keepExisting = new ErrorAction("setupImportKeepExisting");
    private final Button dismiss = new Button("Cancel review");
    private final Node reviewPane;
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

    SetupDataActions(FlowPane actions, Section section, AppPanel panel, BorderPane workspace, Node editor)
    {
        this.actions = actions;
        this.section = section;
        this.panel = panel;
        this.workspace = workspace;
        this.editor = editor;
        Label title = Wizard.label("SCLX Import Review");
        title.getStyleClass().add("panel-title");
        VBox reviewContent = new VBox(8, title, details);
        reviewContent.setId("workspaceSclxImportReview");
        reviewContent.setPadding(new javafx.geometry.Insets(8));
        VBox.setVgrow(details, Priority.ALWAYS);
        PanelViewport.prepare(reviewContent, "workspace-sclx-review");
        reviewPane = PanelViewport.section(reviewContent);
        read.setId("setupImportJson");
        write.setId("setupExportJson");
        commit.setId("setupImportCommit");
        dismiss.setId("setupImportCancel");
        status.setId("setupImportStatus");
        existingRecords.setId("setupImportOpenExisting");
        existingRecords.visibleProperty().bind(javafx.beans.binding.Bindings.isNotEmpty(existingRecords.getItems()));
        existingRecords.managedProperty().bind(existingRecords.visibleProperty());
        FlowPane fileActions = panel instanceof FundsPanel funds ? funds.setupFileActions() : actions;
        fileActions.getChildren().addAll(read, write);
        actions.getChildren().addAll(commit, dismiss, chooseAnother, existingRecords, keepExisting);
        var editing = workspace.centerProperty().isEqualTo(editor);
        var reviewing = workspace.centerProperty().isEqualTo(reviewPane);
        read.visibleProperty().bind(editing);
        read.managedProperty().bind(read.visibleProperty());
        write.visibleProperty().bind(editing);
        write.managedProperty().bind(write.visibleProperty());
        dismiss.visibleProperty().bind(reviewing);
        dismiss.managedProperty().bind(dismiss.visibleProperty());
        commit.managedProperty().bind(commit.visibleProperty());
        workspace.centerProperty().addListener((observable, previous, current) -> updateCommitVisibility());
        UiPermissionGate.gate(read, ApplicationPermission.BOOKKEEPING_WRITE, "Review a setup import");
        UiPermissionGate.gate(write, ApplicationPermission.EXPORT, "Export setup SCLX");
        if (fileActions != actions)
        {
            root.disabledProperty().addListener((observable, previous, disabled) ->
            {
                read.setDisable(disabled);
                write.setDisable(disabled);
            });
        }
        UiPermissionGate.gate(commit, ApplicationPermission.BOOKKEEPING_WRITE, "Import setup records");
        read.setOnAction(event -> {
            if (source == null) chooseImport();
            else preview(source);
        });
        write.setOnAction(event -> export());
        commit.setOnAction(event -> commit());
        dismiss.setOnAction(event -> returnToEditor("Import review cancelled."));
        details.setEditable(false);
        details.setWrapText(true);
        details.setPrefRowCount(4);
        status.visibleProperty().bind(editing.or(reviewing));
        status.managedProperty().bind(status.visibleProperty().and(status.textProperty().isNotEmpty()));
        warnings.visibleProperty().bind(reviewing.and(warnings.textProperty().isNotEmpty()));
        warnings.managedProperty().bind(warnings.visibleProperty());
        root.getChildren().addAll(actions, status, warnings);
        updateCommitVisibility();
    }

    VBox root() { return root; }

    Node visibleReview() { return workspace.getCenter() == reviewPane ? reviewPane : null; }

    private void chooseImport()
    {
        if (panel.hasUnsavedChanges())
        {
            status.warning("Save or cancel this panel’s edits before importing.");
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Choose workspace SCLX");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("SCLX files", "*.sclx", "*.json"));
        var file = chooser.showOpenDialog(actions.getScene().getWindow());
        if (file != null) preview(file.toPath());
    }

    void preview(Path path)
    {
        preview(path, List.of());
    }

    private void preview(Path path, List<SclxImportConflictSelection> choices)
    {
        if (panel.hasUnsavedChanges() || root.isDisabled()
                || workspace.getCenter() != editor && visibleReview() == null) return;
        preview = null;
        chooseAnother.clear();
        existingRecords.getItems().clear();
        keepExisting.clear();
        warnings.setText("");
        source = path;
        scope = CoaJsonReviewPane.Scope.current();
        var service = UiServiceRegistry.setupDataTransfer(scope);
        read.setText("Resume SCLX import review");
        details.clear();
        workspace.setCenter(reviewPane);
        updateCommitVisibility();
        run("Reading " + path.getFileName() + "…", () -> service.preview(section, path, choices), result ->
        {
            preview = result;
            status.setText("Review " + path.getFileName() + " for " + result.targetCompanyCode() + ".");
            var text = new StringBuilder();
            result.operation().items().forEach(item -> text.append(item.entityType()).append("  ")
                    .append(item.externalId()).append("  ").append(item.identityMatch()).append('\n'));
            result.operation().messages().stream()
                    .filter(message -> !message.blocking() && message.severity() != InterchangeMessageSeverity.WARNING)
                    .forEach(message -> text.append(message.message()).append('\n'));
            details.setText(text.toString());
            var errors = result.operation().messages().stream().filter(message -> message.blocking()).toList();
            var reviewWarnings = result.operation().messages().stream()
                    .filter(message -> message.severity() == InterchangeMessageSeverity.WARNING && !message.blocking())
                    .map(InterchangeValidationMessage::message).toList();
            if (!reviewWarnings.isEmpty()) warnings.warning(String.join("\n", reviewWarnings));
            if (!errors.isEmpty())
            {
                status.error(String.join("\n", errors.stream().map(InterchangeValidationMessage::message).toList()));
                showRecovery();
                showConflictActions(result);
            }
            updateCommitVisibility();
        });
    }

    private void commit()
    {
        if (visibleReview() == null || preview == null || !scope.currentScope()
                || panel.hasUnsavedChanges() || panel.root().isDisabled())
        {
            status.warning("Return to the original company and save or cancel your edits before importing.");
            return;
        }
        var service = UiServiceRegistry.setupDataTransfer(scope);
        run("Importing reviewed records…", () -> service.commit(section, source, preview), result ->
        {
            if (result.committed())
            {
                returnToEditor("Imported " + result.counts().created() + " new records.");
                panel.onPanelShown();
            }
            else
            {
                status.error(result.messages().stream().filter(message -> message.blocking())
                        .map(message -> message.message()).findFirst().orElse("Import could not be completed."));
                showRecovery();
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
        var operationScope = CoaJsonReviewPane.Scope.current();
        root.setDisable(true);
        boolean lock = lockEditor && !panel.root().disableProperty().isBound();
        if (lock) panel.root().setDisable(true);
        status.setText(message);
        UiAsync.run("setup-data", work, result ->
        {
            root.setDisable(false);
            if (lock) panel.root().setDisable(false);
            if (operationScope.currentScope()) completed.accept(result);
        }, failure ->
        {
            root.setDisable(false);
            if (lock) panel.root().setDisable(false);
            if (!operationScope.currentScope()) return;
            status.error(UiErrors.safeMessage(failure));
            if (visibleReview() != null) showRecovery();
        });
    }

    private void showRecovery()
    {
        chooseAnother.offer("Choose another SCLX file", this::chooseImport);
    }

    private void showConflictActions(SclxImportPreview result)
    {
        var reviewScope = scope;
        var conflicts = result.operation().items().stream()
                .filter(item -> item.identityMatch() == InterchangeIdentityMatch.CONFLICT)
                .filter(item -> item.localEntityId() != null).toList();
        for (SclxImportEntityPreview conflict : conflicts)
        {
            setupRecordId(conflict).ifPresent(id -> {
                MenuItem record = new MenuItem(conflict.entityType().replace('_', ' ') + " #" + id);
                record.setOnAction(event -> {
                    if (reviewScope.currentScope() && visibleReview() != null)
                    {
                        workspace.setCenter(editor);
                        panel.openRepairRecord(id);
                        status.setText("Use Resume SCLX import review to recheck the file after reviewing the record.");
                    }
                });
                existingRecords.getItems().add(record);
            });
        }
        if (conflicts.stream().anyMatch(conflict -> !conflict.conflictResolved()))
        {
            var choices = conflicts.stream().map(conflict -> new SclxImportConflictSelection(
                    conflict.entityType(), conflict.externalId(), SclxImportConflictChoice.KEEP_TARGET)).toList();
            keepExisting.offer("Keep existing records and preview again", () -> preview(source, choices));
        }
    }

    private OptionalLong setupRecordId(SclxImportEntityPreview item)
    {
        String type = item.entityType();
        boolean supported = switch (section)
        {
            case FUNDS -> type.equals("FUND");
            case PAYEES -> type.equals("COUNTERPARTY");
            case MERCHANTS -> type.equals("MERCHANT");
            case BANKING -> type.equals("CONFIGURED_BANK_ACCOUNT") || type.equals("BANK_ACCOUNT");
            case EVENTS -> type.equals("ACTIVITY");
            case BUDGET_CATEGORIES -> type.equals("BUDGET_CATEGORY");
        };
        if (!supported || item.localEntityId() == null) return OptionalLong.empty();
        return BankImportNavigationContext.recordId("id=" + item.localEntityId(), "id=");
    }

    private void updateCommitVisibility()
    {
        if (visibleReview() == null)
        {
            chooseAnother.clear();
            existingRecords.getItems().clear();
            keepExisting.clear();
        }
        commit.setVisible(visibleReview() != null && preview != null && !preview.hasBlockingErrors());
    }

    private void returnToEditor(String message)
    {
        source = null;
        preview = null;
        scope = null;
        read.setText("Import SCLX…");
        workspace.setCenter(editor);
        status.setText(message);
        warnings.setText("");
    }
}
