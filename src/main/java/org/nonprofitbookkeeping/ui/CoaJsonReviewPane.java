package org.nonprofitbookkeeping.ui;

import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.layout.GridPane;
import org.nonprofitbookkeeping.interchange.InterchangeValidationMessage;
import org.nonprofitbookkeeping.interchange.coa.*;
import org.nonprofitbookkeeping.model.*;
import org.nonprofitbookkeeping.service.ApplicationPermission;
import org.nonprofitbookkeeping.service.CompanyChartView;

import java.nio.file.Path;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.function.*;

/** Inline, transient chart import review with an atomic commit. */
final class CoaJsonReviewPane extends Wizard
{
    record Scope(String database, String company)
    {
        static Scope current()
        {
            var state = MainWindow.sharedSessionState();
            return new Scope(state.databaseSelection().activeDatabasePath(), state.multiCompany().activeCompanyCode());
        }
        boolean currentScope()
        {
            return equals(current());
        }
    }
    interface Operations
    {
        CoaImportPreview preview(CoaImportRequest request, Scope scope);
        String sourceText(CoaImportPreview preview, Scope scope);
        CoaImportResult commit(CoaImportPreview approved, Scope scope);
    }

    private record Row(int sourceRow, CoaPreviewItem item, boolean invalid, String validation)
    {
    }
    private final Operations operations;
    private final Function<Boolean, Optional<Path>> chooseFile;
    private final CompanyUiFormat format;
    private final TabPane pages = new TabPane();
    private final TableView<Row> accounts = new TableView<>();
    private final TableView<InterchangeValidationMessage> diagnostics = new TableView<>();
    private final TextArea originalText = new TextArea();
    private final Tab originalEvidence = new Tab("Original JSON", originalText);
    private final Label sourceLabel = new Label("No file selected.");
    private final Label summary = new Label();
    private final Label selectedMessage = new Label();
    private final ComboBox<CoaImportMode> mode = combo(CoaImportMode.values(), false);
    private boolean configuringTargets;
    private final ComboBox<CompanyChartView> targetChart = new ComboBox<>();
    private final Label targetChartLabel = new Label("Target existing chart");
    private final TextField chartName = text("coaJsonTargetChartName");
    private final TextField chartVersion = text("coaJsonTargetChartVersion");
    private final TextArea mappings = new TextArea();
    private final Label mappingsLabel = new Label("Code mappings");
    private enum Step { FILE, MODE, PROPOSALS, CONFIRM }
    private Step step = Step.FILE;
    private final Runnable returnToAccounts;
    private final Button choose = new Button("Choose JSON…");
    private final Button reviewSource = new Button("Choose a corrected JSON file");
    private final Button copy = new Button("Copy Selected");
    private final Node modePage;
    private final SplitPane proposalPage;
    private CoaAccountData pendingCopy;
    private final Button refresh = new Button("Refresh Review");
    private final Button edit = new Button("Edit Selected");
    private final Button delete = new Button("Delete Selected Proposals");
    private final Button apply = new Button("Apply Account Changes");
    private final Button cancelEdit = new Button("Cancel Account Changes");
    private final CheckBox reviewed = new CheckBox("I reviewed the proposed accounts and warnings");
    private final CheckBox opening = new CheckBox("Import opening-balance fields without creating accounting transactions");
    private final TextField code = text("coaReviewCode");
    private final TextField name = text("coaReviewName");
    private final ComboBox<AccountType> type = combo(AccountType.values(), false);
    private final ComboBox<AccountFunction> function = combo(AccountFunction.values(), true);
    private final ComboBox<AccountSubtype> subtype = combo(AccountSubtype.values(), true);
    private final ComboBox<NormalBalance> balance = combo(NormalBalance.values(), false);
    private final TextField parent = text("coaReviewParent");
    private final CheckBox posting = new CheckBox("Posting");
    private final CheckBox active = new CheckBox("Active");
    private final TextField from = text("coaReviewEffectiveFrom");
    private final TextField to = text("coaReviewEffectiveTo");
    private final TextField amount = text("coaReviewOpeningBalance");
    private final TextField currency = text("coaReviewCurrency");
    private final TextArea description = new TextArea();
    private final Label sourceCode = new Label();
    private final Label blockingMessage = new Label();
    private final FlowPane remedies = new FlowPane(8, 6);
    private final VBox blocker = new VBox(6, blockingMessage, remedies);

    private record ReviewResult(CoaImportReviewDraft draft, CoaImportPreview preview, String sourceText)
    {
    }
    private final Label editorValidation = new Label();
    private final TextArea compatibility = new TextArea();
    private final GridPane editor = new GridPane();
    private final GridPane setupForm = new GridPane();
    private Path source;
    private boolean csvFormat;
    private Scope scope;
    private CoaImportReviewDraft draft;
    private CoaImportPreview preview;
    private Integer editingRow;
    private boolean populating;
    private boolean editorDirty;
    private boolean busy;
    private boolean committed;
    private boolean setupDirty;
    private boolean validationUnavailable;
    private Runnable capabilitiesChanged = () ->
    {
    };
    private Consumer<RunCommandResult> resultListener = ignored ->
    {
    };
    private final javafx.beans.value.ChangeListener<Boolean> permissionChanged = (o, a, b) -> availability();
    CoaJsonReviewPane(Operations operations, Function<Boolean, Optional<Path>> chooseFile, Runnable back, CompanyUiFormat format)
    {
        super("coaReview");
        this.operations = operations;
        this.chooseFile = chooseFile;
        this.returnToAccounts = back;
        this.format = format;
        status.textProperty().addListener((observable, previous, current) ->
                status.pseudoClassStateChanged(WorkspaceTextContrastEnforcer.ERROR_TEXT, false));
        keepNavigationVisible();
        root().setId("coaJsonReviewPane");
        this.back.setId("coaReviewPrevious");
        finish.setId("coaReviewCommit");
        finish.setText("Done");
        Button pause = new Button("Return to Accounts");
        pause.setId("coaReviewBack");
        pause.setOnAction(event -> { if (!busy) returnToAccounts.run(); });
        choose.setId("coaReviewChooseFile");
        choose.setOnAction(event -> chooseSource());
        reviewSource.setId("coaReviewFixSource");
        reviewSource.setOnAction(event ->
        {
            showStep(Step.FILE);
            focus(choose);
        });
        show(reviewSource, false);
        refresh.setId("coaReviewRefresh");
        refresh.setOnAction(event -> revalidate());
        reviewed.setId("coaReviewAcknowledged");
        reviewed.setWrapText(true);
        opening.setId("coaJsonConfirmation");
        opening.setWrapText(true);
        reviewed.selectedProperty().addListener((o,a,b) -> availability());
        opening.selectedProperty().addListener((o,a,b) -> availability());
        sourceLabel.setWrapText(true);
        summary.setWrapText(true);
        blockingMessage.setId("coaReviewBlockingMessage");
        blockingMessage.setWrapText(true);
        blockingMessage.pseudoClassStateChanged(WorkspaceTextContrastEnforcer.ERROR_TEXT, true);
        blocker.setVisible(false);
        blocker.managedProperty().bind(blocker.visibleProperty());
        VBox header = new VBox(6, blocker, new FlowPane(8, 6, refresh, pause), sourceLabel, summary, reviewed, opening);
        ScrollPane headerScroll = scroll(header);
        headerScroll.setPrefHeight(165);
        modePage = setup();
        pages.setId("coaReviewPages");
        pages.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        pages.getTabs().setAll(new Tab("Proposed Accounts", proposals()), new Tab("Edit Account", editPage()),
                new Tab("Original Source and Diagnostics", evidence()));
        pages.getSelectionModel().selectedIndexProperty().addListener((o,a,b) ->
        {
            if (b.intValue() == 1 && pendingCopy == null) editSelected();
            availability();
        });
        proposalPage = new SplitPane(headerScroll, pages);
        proposalPage.setOrientation(Orientation.VERTICAL);
        proposalPage.setId("coaReviewSplit");
        proposalPage.setMinHeight(390);
        CompanySplitPaneStateBinder.bind(proposalPage,"coa-json-review",.28);
        VBox.setVgrow(proposalPage, Priority.ALWAYS);
        PanelViewport.prepare(proposalPage, "coa-json-review");
        UiPermissionGate.deniedProperty(ApplicationPermission.BOOKKEEPING_WRITE).addListener(new javafx.beans.value.WeakChangeListener<>(permissionChanged));
        var weakPanel = new java.lang.ref.WeakReference<>(this);
        Runnable scopeChanged = () ->
        {
            var panel = weakPanel.get();
            if (panel != null) panel.scopeChanged();
        };
        var session = MainWindow.sharedSessionState();
        session.onMultiCompanyChanged(ignored -> onFx(scopeChanged));
        session.onDatabaseSelectionChanged(ignored -> onFx(scopeChanged));
        CompanyTableStateBinder.applyProductionPanel(proposalPage, AppPanelId.CHART_OF_ACCOUNTS);
        FullTextTooltipInstaller.install(root());
        showStep(Step.FILE);
    }

    private Node setup()
    {
        mode.setId("coaJsonImportMode");
        ControlHelp.tip(mode, "Create a chart from the reviewed accounts or merge into the selected existing chart by account code.");
        ControlHelp.tip(finish, "Import the reviewed account proposals into the selected chart.");
        mode.setValue(CoaImportMode.MERGE_BY_CODE);
        mode.setConverter(new javafx.util.StringConverter<CoaImportMode>()
        {
            @Override public String toString(CoaImportMode value)
            {
                if (value == null) return "";
                return switch (value)
                {
                    case CREATE_NEW_CHART -> "Create a new chart";
                    case MERGE_BY_CODE -> "Merge into an existing chart";
                    case MAP_CODES -> "Map source codes into an existing chart";
                };
            }
            @Override public CoaImportMode fromString(String value)
            {
                throw new UnsupportedOperationException("Choose an import mode.");
            }
        });
        targetChart.setId("coaJsonTargetChart");
        targetChart.setMaxWidth(Double.MAX_VALUE);
        targetChart.setMinWidth(0);
        targetChart.setPromptText("Select the chart to merge into");
        targetChart.valueProperty().addListener((o,a,b) -> setupChanged());
        chartName.setText("Imported Chart");
        chartVersion.setText("1");
        mappings.setId("coaJsonCodeMappings");
        mappings.setPrefRowCount(6);
        mappings.setPromptText("One sourceCode=targetCode mapping per line");
        GridPane grid = setupForm;
        grid.setHgap(8);
        grid.setVgap(8);
        grid.addRow(0,new Label("Import mode"),ControlHelp.withButton(mode, "chart import mode"));
        grid.addRow(1,targetChartLabel,targetChart);
        grid.addRow(2,new Label("New chart name"),chartName);
        grid.addRow(3,new Label("New chart version"),chartVersion);
        grid.addRow(4,mappingsLabel,mappings);
        Label help = new Label("Choose Next to preview the selected mode. Review the proposed changes before importing.");
        help.setWrapText(true);
        grid.add(help,0,5,2,1);
        mode.valueProperty().addListener((o,a,b) ->
        {
            setupVisibility();
            setupChanged();
        });
        chartName.textProperty().addListener((o,a,b) -> setupChanged());
        chartVersion.textProperty().addListener((o,a,b) -> setupChanged());
        mappings.textProperty().addListener((o,a,b) -> setupChanged());
        setupVisibility();
        return grid;
    }

    private void setupVisibility()
    {
        boolean existing = mode.getValue() != CoaImportMode.CREATE_NEW_CHART;
        targetChart.setVisible(existing);
        targetChart.setManaged(existing);
        targetChartLabel.setVisible(existing);
        targetChartLabel.setManaged(existing);
        targetChart.setDisable(!existing);
        chartName.setDisable(existing);
        chartVersion.setDisable(mode.getValue() != CoaImportMode.CREATE_NEW_CHART);
        show(mappingsLabel, !csvFormat);
        show(mappings, !csvFormat);
        mappings.setDisable(mode.getValue() != CoaImportMode.MAP_CODES);
    }
    /** Refresh owned target choices without redirecting a retained review to another chart. */
    void configureTargets(List<CompanyChartView> choices, Long viewedId)
    {
        boolean fresh = !hasUnsavedChanges();
        if (!fresh && scope != null && !scope.currentScope()) return;
        CompanyChartView previous = targetChart.getValue();
        Long requested = fresh ? viewedId : previous == null ? null : previous.id();
        var eligible = choices.stream().filter(c -> c.status() != ChartStatus.RETIRED).toList();
        configuringTargets = true;
        try
        {
            targetChart.getItems().setAll(eligible);
            targetChart.setValue(eligible.stream().filter(c -> Objects.equals(c.id(),requested)).findFirst().orElse(null));
            if (fresh && eligible.isEmpty()) mode.setValue(CoaImportMode.CREATE_NEW_CHART);
            setupVisibility();
        }
        finally
        {
            configuringTargets = false;
        }
        if (!fresh && mode.getValue() != CoaImportMode.CREATE_NEW_CHART
            && !Objects.equals(previous, targetChart.getValue())) setupChanged();
    }

    private void setupChanged()
    {
        if (configuringTargets) return;
        if (draft != null)
        {
            setupDirty = true;
            reviewed.setSelected(false);
            status.setText("Import mode or target changed. Choose Next to recheck your proposals.");
            availability();
        }
    }

    private static void onFx(Runnable action)
    {
        if (javafx.application.Platform.isFxApplicationThread()) action.run();
        else javafx.application.Platform.runLater(action);
    }

    private void scopeChanged()
    {
        if (draft != null && !committed)
        {
            validationUnavailable = true;
            reviewed.setSelected(false);
            status.setText(scope.currentScope()
                    ? "Original scope restored. Refresh Review before continuing; editor values are retained."
                    : "Company/database changed. Return to the original scope and refresh; this review is retained.");
        }
        availability();
    }

    private Node proposals()
    {
        accounts.setId("coaJsonPreviewTable");
        accounts.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        accounts.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        accounts.setPlaceholder(new Label("No proposed accounts."));
        column(accounts,"Source code",r -> draft.isCopy(r.sourceRow()) ? "Copy" : r.item().account().sourceCode(),110);
        column(accounts,"Target code",r -> r.item().targetCode(),110);
        column(accounts,"Name",r -> r.item().account().name(),230);
        column(accounts,"Status",r -> rowStatus(r),130);
        column(accounts,"Action",r -> csvFormat ? switch (r.item().disposition())
        {
            case CREATE -> "Create";
            case UPDATE -> "Update";
            case IDENTICAL -> "Unchanged";
            case BLOCKED -> "Blocked";
        } : r.item().disposition().name(),100);
        column(accounts,"Type",r -> Objects.toString(r.item().account().type(),""),100);
        column(accounts,"Function",r -> Objects.toString(r.item().account().function(),""),100);
        column(accounts,"Subtype",r -> Objects.toString(r.item().account().subtype(),""),125);
        column(accounts,"Normal",r -> Objects.toString(r.item().account().normalBalance(),""),90);
        column(accounts,"Parent source code",r -> Objects.toString(r.item().account().parentCode(),""),140);
        column(accounts,"Validation",Row::validation,650);
        accounts.setRowFactory(t -> new TableRow<>()
        {
            @Override protected void updateItem(Row row, boolean empty)
            {
                super.updateItem(row,empty);
                getStyleClass().removeAll("import-entry-invalid","import-entry-updated");
                if (!empty && row != null)
                {
                    if (row.invalid() || editorDirty && Objects.equals(editingRow,row.sourceRow())) getStyleClass().add("import-entry-invalid");
                    else if (draft.updated(row.sourceRow())) getStyleClass().add("import-entry-updated");
                }
            }
        });
        accounts.getSelectionModel().selectedItemProperty().addListener((o,a,b) -> availability());
        accounts.setOnMouseClicked(e ->
        {
            if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY && e.getClickCount() == 2) editSelected();
        });
        edit.setId("coaReviewEdit");
        edit.setOnAction(e -> editSelected());
        copy.setId("coaReviewCopy");
        copy.setOnAction(e -> copySelected());
        delete.setId("coaReviewDelete");
        delete.setOnAction(e -> deleteSelected());
        var rowActions = RowActions.install(accounts, this::proposalActions);
        VBox body = new VBox(6,new FlowPane(8,6,copy,edit,delete,rowActions),accounts);
        VBox.setVgrow(accounts,Priority.ALWAYS);
        body.setMinSize(0,0);
        return body;
    }

    private Node editPage()
    {
        type.setId("coaReviewType");
        function.setId("coaReviewFunction");
        subtype.setId("coaReviewSubtype");
        balance.setId("coaReviewNormalBalance");
        active.setId("coaReviewActive");
        posting.setId("coaReviewPosting");
        description.setId("coaReviewDescription");
        description.setPrefRowCount(3);
        description.setWrapText(true);
        compatibility.setEditable(false);
        compatibility.setPrefRowCount(3);
        editor.setHgap(8);
        editor.setVgap(8);
        editor.setMinWidth(Region.USE_PREF_SIZE);
        editor.addRow(0,new Label("Original source code"),sourceCode);
        editor.addRow(1,new Label("Target code"),code,new Label("Name"),name);
        editor.addRow(2,new Label("Type"),type,new Label("Function (optional)"),optionalField(function,"coaReviewClearFunction"));
        editor.addRow(3,new Label("Subtype (optional)"),optionalField(subtype,"coaReviewClearSubtype"),new Label("Normal balance"),balance);
        editor.addRow(4,new Label("Parent source / existing code"),parent,posting,active);
        editor.addRow(5,new Label("Effective from"),from,new Label("Effective to"),to);
        editor.addRow(6,new Label("Opening balance field"),amount,new Label("Currency"),currency);
        editor.addRow(7,new Label("Description"),description);
        GridPane.setColumnSpan(description,3);
        editor.addRow(8,new Label("Retained compatibility facts"),compatibility);
        GridPane.setColumnSpan(compatibility,3);
        editorValidation.setId("coaReviewEditorValidation");
        editorValidation.setWrapText(true);
        editorValidation.setMaxWidth(750);
        editor.add(editorValidation,0,9,4,1);
        for (var control : List.of(code,name,parent,from,to,amount,currency,description))
        control.textProperty().addListener((o,a,b) -> editorChanged());
        for (var control : List.of(type,function,subtype,balance)) control.valueProperty().addListener((o,a,b) ->
        {
            if (!populating) control.getButtonCell().getStyleClass().remove("import-source-suggestion");
            editorChanged();
        });
        posting.selectedProperty().addListener((o,a,b) -> editorChanged());
        active.selectedProperty().addListener((o,a,b) -> editorChanged());
        apply.setId("coaReviewApply");
        apply.setOnAction(e -> applyEditor());
        cancelEdit.setId("coaReviewCancelEdit");
        cancelEdit.setOnAction(e -> cancelEditor());
        return scroll(new VBox(8,new FlowPane(8,6,apply,cancelEdit),editor));
    }

    private Node evidence()
    {
        diagnostics.setId("coaJsonValidationMessages");
        diagnostics.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        diagnostics.setRowFactory(table -> new TableRow<>()
        {
            @Override protected void updateItem(InterchangeValidationMessage message, boolean empty)
            {
                super.updateItem(message, empty);
                pseudoClassStateChanged(WorkspaceTextContrastEnforcer.ERROR_TEXT,
                        !empty && message != null && message.blocking());
            }
        });
        column(diagnostics,"Severity",m -> m.severity().name(),85);
        column(diagnostics,"Code",InterchangeValidationMessage::code,230);
        column(diagnostics,"Location",InterchangeValidationMessage::path,220);
        column(diagnostics,"Message",InterchangeValidationMessage::message,750);
        selectedMessage.setWrapText(true);
        diagnostics.getSelectionModel().selectedItemProperty().addListener((o,a,b) ->
        {
            selectedMessage.setText(b == null ? "" : b.path() + " — " + b.message());
            selectedMessage.pseudoClassStateChanged(WorkspaceTextContrastEnforcer.ERROR_TEXT, b != null && b.blocking());
            if (b != null && b.blocking()) showBlocker(b);
        });
        Button show = new Button("Show Account");
        show.setId("coaReviewShowDiagnosticAccount");
        show.setOnAction(e -> showDiagnosticAccount());
        VBox messageBox = new VBox(6,new FlowPane(show),diagnostics,selectedMessage);
        VBox.setVgrow(diagnostics,Priority.ALWAYS);
        originalText.setId("coaReviewOriginalSource");
        originalText.setEditable(false);
        originalText.setWrapText(false);
        TabPane evidence = new TabPane(new Tab("Validation Messages",messageBox), originalEvidence);
        evidence.setId("coaReviewEvidencePages");
        evidence.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        return evidence;
    }

    private void editorChanged()
    {
        if (!populating && editingRow != null)
        {
            editorDirty = true;
            reviewed.setSelected(false);
            accounts.refresh();
            availability();
        }
    }

    private void showStep(Step destination)
    {
        step = destination;
        page.getChildren().clear();
        switch (step)
        {
            case FILE -> {
                String formatName = csvFormat ? "CSV" : "JSON";
                stepTitle.setText("1. Import Chart " + formatName);
                page.getChildren().addAll(label("Choose the Chart of Accounts " + formatName + " file to review."), sourceLabel, choose);
            }
            case MODE -> {
                stepTitle.setText("2. Import Mode");
                page.getChildren().addAll(reviewSource, modePage);
            }
            case PROPOSALS -> {
                stepTitle.setText("3. Proposed Accounts");
                page.getChildren().add(proposalPage);
            }
            case CONFIRM -> {
                stepTitle.setText("4. Done");
                Label finalSummary = label("");
                finalSummary.textProperty().bind(summary.textProperty());
                page.getChildren().addAll(finalSummary,
                        label("Choose Done to import the reviewed accounts into this chart."));
            }
        }
        navigation(step == Step.FILE, step == Step.CONFIRM);
        availability();
    }

    @Override protected void nextPage()
    {
        if (busy) return;
        switch (step)
        {
            case FILE -> { if (source != null) showStep(Step.MODE); }
            case MODE -> {
                if (draft != null && !setupDirty)
                {
                    showStep(Step.PROPOSALS);
                    status.setText("Review the proposed accounts. Refresh Review if the source or scope changed.");
                }
                else startReview();
            }
            case PROPOSALS -> { if (ready()) showStep(Step.CONFIRM); }
            case CONFIRM -> { }
        }
    }

    @Override protected void previousPage()
    {
        if (busy || editorDirty) return;
        switch (step)
        {
            case MODE -> showStep(Step.FILE);
            case PROPOSALS -> showStep(Step.MODE);
            case CONFIRM -> showStep(Step.PROPOSALS);
            case FILE -> { }
        }
    }

    @Override protected void finishWizard()
    {
        if (step == Step.CONFIRM) commitReviewed();
    }

    @Override protected void cancelWizard()
    {
        if (busy || hasUnsavedChanges() && !confirmDiscardReview()) return;
        if (validationUnavailable) resultListener.accept(new RunCommandResult(true, ""));
        clearReview();
        returnToAccounts.run();
    }

    private boolean confirmDiscardReview()
    {
        var confirmation = new Alert(Alert.AlertType.CONFIRMATION, "Discard this chart import review?");
        if (root.getScene() != null) confirmation.initOwner(root.getScene().getWindow());
        return confirmation.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }

    private void clearReview()
    {
        source = null;
        scope = null;
        draft = null;
        preview = null;
        editingRow = null;
        pendingCopy = null;
        editorDirty = false;
        setupDirty = false;
        validationUnavailable = false;
        committed = false;
        reviewed.setSelected(false);
        opening.setSelected(false);
        sourceLabel.setText("No file selected.");
        accounts.getItems().clear();
        diagnostics.getItems().clear();
        originalText.clear();
        summary.setText("");
        status.setText("");
        show(reviewSource, false);
        showBlocker(null);
        showStep(Step.FILE);
    }

    boolean selectFormat(boolean csv)
    {
        if (csvFormat == csv) return true;
        if (hasUnsavedChanges() && !confirmDiscardReview()) return false;
        csvFormat = csv;
        String name = csv ? "CSV" : "JSON";
        choose.setText("Choose " + name + "…");
        reviewSource.setText("Choose a corrected " + name + " file");
        originalEvidence.setText("Original " + name);
        configuringTargets = true;
        try
        {
            var modes = csv ? List.of(CoaImportMode.CREATE_NEW_CHART, CoaImportMode.MERGE_BY_CODE)
                            : List.of(CoaImportMode.values());
            CoaImportMode previous = mode.getValue();
            mode.getItems().setAll(modes);
            mode.setValue(modes.contains(previous) ? previous : CoaImportMode.CREATE_NEW_CHART);
        }
        finally
        {
            configuringTargets = false;
        }
        clearReview();
        setupVisibility();
        return true;
    }

    void chooseSource()
    {
        if (busy) return;
        chooseFile.apply(csvFormat).ifPresent(path ->
        {
            if (ChartOfAccountsJsonService.isCsv(path) != csvFormat)
            {
                fail(new IllegalArgumentException(csvFormat ? "Choose a file with a .csv extension."
                        : "Use Import Chart CSV for a .csv file."));
                return;
            }
            if (draft == null && Objects.equals(source, path) && !validationUnavailable) return;
            if (draft != null && !confirmDiscardReview()) return;
            clearReview();
            source = path;
            sourceLabel.setText("Source: " + source);
            status.setText("Choose Next to set the import mode.");
            resultListener.accept(new RunCommandResult(true, ""));
            availability();
        });
    }

    private void startReview()
    {
        if (source == null || busy || !UiPermissionGate.allows(ApplicationPermission.BOOKKEEPING_WRITE)) return;
        try
        {
            if (mode.getValue() != CoaImportMode.CREATE_NEW_CHART && targetChart.getValue() == null)
            {
                throw new IllegalArgumentException("Select the target existing chart, or choose Create a new chart.");
            }
            Long target = mode.getValue() == CoaImportMode.CREATE_NEW_CHART ? null : targetChart.getValue().id();
            CoaImportRequest request = new CoaImportRequest(source,mode.getValue(),chartName.getText(),chartVersion.getText(),
                csvFormat ? Map.of() : ChartOfAccountsInterchangePanel.parseMappings(mappings.getText()),false,null,target);
            Scope requestedScope = Scope.current();
            CoaImportReviewDraft previous = draft;
            if (previous != null && (editorDirty || !scope.currentScope()))
            {
                throw new IllegalStateException("Apply or cancel the open account edit in the original company before reviewing a new target.");
            }
            run("coa-json-preview",() ->
            {
                var initial = operations.preview(request, requestedScope);
                var candidate = previous == null ? new CoaImportReviewDraft(initial) : previous.retarget(initial);
                var result = previous == null ? initial : operations.preview(candidate.request(false), requestedScope);
                return new ReviewResult(candidate, result, operations.sourceText(result, requestedScope));
            },result ->
            {
                scope = requestedScope;
                draft = result.draft();
                preview = result.preview();
                originalText.setText(result.sourceText());
                committed = false;
                editingRow = null;
                editorDirty = false;
                setupDirty = false;
                validationUnavailable = false;
                reviewed.setSelected(false);
                opening.setSelected(false);
                render();
                pages.getSelectionModel().select(0);
                showStep(Step.PROPOSALS);
                status.setText("Review the proposed accounts. Copy, edit or remove proposals, then confirm the review.");
            });
        }
        catch (RuntimeException ex)
        {
            fail(ex);
        }
    }

    private void render()
    {
        List<Row> rows = new ArrayList<>();
        List<Integer> sourceRows = draft.rows();
        Map<Integer,List<InterchangeValidationMessage>> byRow = new HashMap<>();
        for (var message : preview.messages())
        {
            Integer row = diagnosticIndex(message);
            if (row != null) byRow.computeIfAbsent(row, ignored -> new ArrayList<>()).add(message);
        }
        for (int i = 0; i < preview.items().size(); i++)
        {
            var messages = byRow.getOrDefault(i,List.of());
            boolean invalid = preview.items().get(i).disposition() == CoaPreviewItem.Disposition.BLOCKED
            || messages.stream().anyMatch(InterchangeValidationMessage::blocking);
            String validation = String.join(" | ",messages.stream().map(InterchangeValidationMessage::message).toList());
            rows.add(new Row(sourceRows.get(i),preview.items().get(i),invalid,validation));
        }
        accounts.getItems().setAll(rows);
        diagnostics.getItems().setAll(preview.messages());
        var blocking = preview.messages().stream().filter(InterchangeValidationMessage::blocking).toList();
        showBlocker(blocking.stream().filter(message -> "COA_TARGET_CHART_CONFLICT".equals(message.code()))
                .findFirst().orElse(blocking.isEmpty() ? null : blocking.get(0)));
        summary.setText("Target: " + preview.targetLabel() + " | " + rows.size() + " proposals | " + draft.removedCount()
            + " removed | " + preview.counts().errors() + " errors | " + preview.counts().warnings() + " warnings | SHA-256 " + preview.sourceSha256());
        opening.setVisible(!preview.confirmations().isEmpty());
        opening.setManaged(opening.isVisible());
        availability();
    }

    private String rowStatus(Row row)
    {
        if (editorDirty && Objects.equals(editingRow,row.sourceRow())) return "Unapplied edits";
        if (row.invalid()) return "Needs attention";
        return draft.updated(row.sourceRow()) ? "Updated — ready" : "Ready";
    }

    private void editSelected()
    {
        editProposal(accounts.getSelectionModel().getSelectedItem());
    }

    private List<RowActions.Action> proposalActions(Row selected)
    {
        var actions = new java.util.ArrayList<RowActions.Action>();
        if (!busy && !committed && scope.currentScope())
        {
            actions.add(new RowActions.Action("Edit Proposal", () -> editProposal(selected)));
            if (canEdit() && !editorDirty)
            {
                actions.add(new RowActions.Action("Duplicate Proposal", () -> copyProposal(selected)));
            }
            if (RowActions.hasText(selected.validation())) actions.add(RowActions.copy("Copy Validation Message", selected.validation()));
        }
        return actions;
    }

    private void editProposal(Row selected)
    {
        if (selected == null || busy || committed) return;
        if (editorDirty)
        {
            if (!Objects.equals(editingRow,selected.sourceRow())) status.setText("Apply or cancel the current account changes before editing another proposal.");
            return;
        }
        editingRow = selected.sourceRow();
        loadEditor();
        pages.getSelectionModel().select(1);
    }

    private void copySelected()
    {
        copyProposal(accounts.getSelectionModel().getSelectedItem());
    }

    private void copyProposal(Row selected)
    {
        if (!canEdit() || editorDirty || selected == null) return;
        pendingCopy = CoaImportReviewDraft.copyDefinition(draft.account(selected.sourceRow()));
        editingRow = null;
        loadEditor();
        editorDirty = true;
        reviewed.setSelected(false);
        pages.getSelectionModel().select(1);
        focus(code);
        availability();
    }

    private void loadEditor()
    {
        CoaAccountData value = pendingCopy != null ? pendingCopy : draft.account(editingRow);
        populating = true;
        try
        {
            sourceCode.setText(pendingCopy != null || draft.isCopy(editingRow) ? "Copied proposal" : value.sourceCode());
            code.setText(value.code());
            name.setText(value.name());
            type.setValue(value.type());
            function.setValue(value.function());
            subtype.setValue(value.subtype());
            balance.setValue(value.normalBalance());
            parent.setText(Objects.toString(value.parentCode(),""));
            posting.setSelected(value.posting());
            active.setSelected(value.active());
            from.setText(format.formatDate(value.effectiveFrom()));
            to.setText(format.formatDate(value.effectiveTo()));
            amount.setText(value.openingBalance().stripTrailingZeros().scale() > 2 ? value.openingBalance().toPlainString() : format.formatMoney(value.openingBalance()));
            currency.setText(Objects.toString(value.currency(),""));
            description.setText(Objects.toString(value.description(),""));
            compatibility.setText("Fund IDs: " + value.associatedFundIds() + "\nSupplemental kinds: " + value.supplementalLineKinds() + "\nUnsupported fields: " + value.unsupportedFields());
            Row row = accounts.getItems().stream().filter(item -> Objects.equals(item.sourceRow(), editingRow))
                    .findFirst().orElse(null);
            editorValidation.setText(row == null ? "" : row.validation());
            editorValidation.pseudoClassStateChanged(WorkspaceTextContrastEnforcer.ERROR_TEXT, row != null && row.invalid());
            int ordinal = editingRow == null ? -1 : draft.rows().indexOf(editingRow);
            Map<String,ComboBox<?>> lookupFields = Map.of("type",type,"function",function,"subtype",subtype,"normalBalance",balance);
            lookupFields.forEach((field,combo) ->
            {
                combo.getButtonCell().getStyleClass().remove("import-source-suggestion");
                if (preview.messages().stream().anyMatch(message -> message.blocking()
                        && Objects.equals(diagnosticIndex(message), ordinal)
                        && editorField(message).equals("." + field)))
                {
                    combo.getButtonCell().getStyleClass().add("import-source-suggestion");
                }
            });
            editorDirty = false;
        }
        finally
        {
            populating = false;
        }
        availability();
    }

    private void applyEditor()
    {
        if (!hasEditor() || !canEdit()) return;
        try
        {
            BigDecimal openingValue = format.parseMoney(amount.getText());
            if (openingValue == null) throw new IllegalArgumentException("Opening balance must be a valid amount.");
            openingValue = openingValue.setScale(2,RoundingMode.UNNECESSARY);
            if (pendingCopy != null && code.getText().isBlank())
                throw new IllegalArgumentException("Enter a new account code for this copy.");
            var value = CoaImportReviewDraft.definition(pendingCopy != null ? pendingCopy : draft.account(editingRow),code.getText(),name.getText(),type.getValue(),function.getValue(),
                subtype.getValue(),balance.getValue(),parent.getText(),posting.isSelected(),active.isSelected(),date(from),date(to),openingValue,
                description.getText(),currency.getText());
            var candidate = draft.copy();
            if (pendingCopy == null) candidate.apply(editingRow,value);
            else candidate.addCopy(value);
            revalidate(candidate,false,() ->
            {
                pendingCopy = null;
                editorDirty = false;
                pages.getSelectionModel().select(0);
                status.setText("Account changes applied to the proposal; all blocking errors must be resolved before import.");
            });
        }
        catch (RuntimeException ex)
        {
            fail(ex);
        }
    }

    private LocalDate date(TextField field)
    {
        if (field.getText().isBlank()) return null;
        LocalDate date = format.parseDate(field.getText());
        if (date == null) throw new IllegalArgumentException("Invalid date: " + field.getText());
        return date;
    }

    private void cancelEditor()
    {
        if (busy || !hasEditor()) return;
        if (pendingCopy != null) { pendingCopy = null; editorDirty = false; }
        else loadEditor();
        accounts.refresh();
        pages.getSelectionModel().select(0);
        status.setText("Unapplied account changes cancelled.");
    }

    private void deleteSelected()
    {
        if (!canEdit() || editorDirty) return;
        var selected = accounts.getSelectionModel().getSelectedItems().stream().map(Row::sourceRow).toList();
        if (selected.isEmpty()) return;
        var candidate = draft.copy();
        candidate.remove(selected);
        revalidate(candidate,false,() ->
        {
            editingRow = null;
            status.setText("Removed " + selected.size() + " proposed accounts; saved accounts and source file are unchanged.");
        });
    }

    private void revalidate()
    {
        if (draft == null || busy || committed || !scope.currentScope()) return;
        revalidate(draft.copy(),true,() -> status.setText(editorDirty ? "Review refreshed; unapplied editor fields are retained." : "Review refreshed; update markers cleared."));
    }

    private void revalidate(CoaImportReviewDraft candidate, boolean clearMarkers, Runnable completed)
    {
        reviewed.setSelected(false);
        opening.setSelected(false);
        run("coa-json-review-validate",() -> operations.preview(candidate.request(false),scope),result ->
        {
            draft = candidate;
            preview = result;
            validationUnavailable = false;
            if (clearMarkers) draft.clearUpdateMarkers();
            render();
            completed.run();
        });
    }

    private void commitReviewed()
    {
        if (!ready()) return;
        CoaImportRequest request = draft.request(opening.isSelected());
        Scope frozen = scope;
        run("coa-json-reviewed-import",() ->
        {
            CoaImportPreview confirmed = operations.preview(request,frozen);
            return operations.commit(confirmed,frozen);
        },result ->
        {
            if (!result.committed())
            {
                validationUnavailable = true;
                diagnostics.getItems().setAll(result.messages());
                showError("Import rolled back: " + result.messages().stream().filter(InterchangeValidationMessage::blocking)
                    .map(InterchangeValidationMessage::message).reduce((a,b) -> b).orElse("No accounts saved."));
                resultListener.accept(new RunCommandResult(false,status.getText()));
                return;
            }
            committed = true;
            editorDirty = false;
            status.setText("Imported reviewed accounts: " + result.counts().created() + " created, " + result.counts().updated() + " updated, " + result.counts().identical() + " identical.");
            resultListener.accept(new RunCommandResult(true,status.getText()));
            availability();
            returnToAccounts.run();
            clearReview();
        });
    }

    private <T> void run(String task, Supplier<T> action, Consumer<T> completed)
    {
        busy = true;
        show(reviewSource, false);
        status.setText("Working…");
        availability();
        Scope started = Scope.current();
        UiAsync.run(task,action,result ->
        {
            busy = false;
            if (!started.currentScope())
            {
                validationUnavailable = true;
                showError("Company/database changed. Return to the original company and database, then refresh the review.");
                availability();
                return;
            }
            if (validationUnavailable) resultListener.accept(new RunCommandResult(true, ""));
            completed.accept(result);
            availability();
        },error ->
        {
            busy = false;
            validationUnavailable = true;
            reviewed.setSelected(false);
            fail(error);
            show(reviewSource, step == Step.MODE && error instanceof ChartOfAccountsJsonService.SourceFormatException);
            resultListener.accept(new RunCommandResult(false,status.getText()));
            availability();
        });
    }

    private static Integer diagnosticIndex(InterchangeValidationMessage message)
    {
        var match = java.util.regex.Pattern.compile("^\\$\\.(?:accounts|chartOfAccounts)\\[(\\d+)\\]").matcher(message.path());
        return match.find() ? Integer.valueOf(match.group(1)) : null;
    }

    private static String editorField(InterchangeValidationMessage message)
    {
        String field = message.path().substring(message.path().indexOf(']') + 1);
        return field.equals(".increaseSide") ? ".normalBalance" : field;
    }

    private void showBlocker(InterchangeValidationMessage message)
    {
        blocker.setVisible(message != null);
        remedies.getChildren().clear();
        if (message == null) return;

        blockingMessage.setText(message.message());
        if ("COA_TARGET_CHART_CONFLICT".equals(message.code()))
        {
            var request = preview.request();
            blockingMessage.setText("A chart named " + request.targetChartName() + ", version " + request.targetChartVersion()
                    + ", already exists for " + scope.company() + ". Change the new chart name or version, or review a merge into that chart.");
            remedy("coaReviewChangeChart", "Change new chart name or version", () -> openTargetRepair(null));
            var matching = targetChart.getItems().stream()
                    .filter(chart -> chart.name().equalsIgnoreCase(request.targetChartName())
                            && chart.version().equals(request.targetChartVersion()))
                    .toList();
            if (matching.size() == 1)
            {
                remedy("coaReviewMergeConflict", "Review merge into existing chart", () -> openTargetRepair(matching.get(0)));
            }
        }
        else if (Set.of("COA_DONOR_ACCOUNTS_MISMATCH", "COA_DONOR_NAMES_MISMATCH",
                "COA_DONOR_ROOTS_TYPE", "COA_DONOR_ROOTS_MISMATCH", "COA_DONOR_EFFECTIVE_SIDE").contains(message.code()))
        {
            remedy("coaReviewChooseCorrectedSource", "Choose a corrected JSON file", () -> {
                if (editorDirty) return;
                showStep(Step.FILE);
                focus(choose);
            });
        }
        else if (message.path().startsWith("target."))
        {
            remedy("coaReviewFixSetup", "Open Import Setup", () ->
            {
                showStep(Step.MODE);
                focus(message.path().endsWith("chartVersion") ? chartVersion : chartName);
            });
        }
        else
        {
            Integer index = diagnosticIndex(message);
            if (index != null && index < draft.rows().size())
            {
                String field = editorField(message);
                boolean postingParent = "COA_POSTING_PARENT".equals(message.code());
                remedy("coaReviewFixAccount", postingParent ? "Edit child" : "Edit affected account", () -> openAccount(index, field));
                if (postingParent)
                {
                    int related = parentIndex(index);
                    if (related >= 0) remedy("coaReviewFixParent", "Edit parent", () -> openAccount(related, ".posting"));
                }
                if ("COA_HIERARCHY_CYCLE".equals(message.code()))
                {
                    addCycleRemedies(index);
                }
            }
        }
        remedy("coaReviewOpenDiagnostics", "View all validation messages", () -> pages.getSelectionModel().select(3));
    }

    private void addCycleRemedies(int index)
    {
        Set<Integer> visited = new HashSet<>();
        visited.add(index);
        int related = parentIndex(index);
        while (related >= 0 && visited.size() < 10 && visited.add(related))
        {
            int row = related;
            remedy("coaReviewFixCycleParent" + row, "Edit " + preview.items().get(row).targetCode(),
                    () -> openAccount(row, ".parentCode"));
            related = parentIndex(row);
        }
    }

    private int parentIndex(int child)
    {
        String parentCode = preview.items().get(child).account().parentCode();
        if (parentCode == null) return -1;
        int targetMatch = -1;
        for (int i = 0; i < preview.items().size(); i++)
        {
            var parentItem = preview.items().get(i);
            if (parentCode.equals(parentItem.account().sourceCode())) return i;
            if (targetMatch < 0 && parentCode.equals(parentItem.targetCode())) targetMatch = i;
        }
        return targetMatch;
    }

    private void remedy(String id, String label, Runnable action)
    {
        Button button = new Button(label);
        button.setId(id);
        button.setWrapText(true);
        button.setOnAction(event -> action.run());
        remedies.getChildren().add(button);
    }

    private void openTargetRepair(CompanyChartView merge)
    {
        if (!canEdit()) return;
        if (editorDirty)
        {
            status.setText("Apply or cancel the open account edit before changing the target.");
            pages.getSelectionModel().select(1);
            return;
        }
        if (merge == null)
        {
            mode.setValue(CoaImportMode.CREATE_NEW_CHART);
            showStep(Step.MODE);
            focus(chartName);
        }
        else
        {
            mode.setValue(CoaImportMode.MERGE_BY_CODE);
            targetChart.setValue(merge);
            showStep(Step.MODE);
        }
    }

    private void showDiagnosticAccount()
    {
        var selected = diagnostics.getSelectionModel().getSelectedItem();
        if (selected == null || draft == null) return;
        Integer index = diagnosticIndex(selected);
        if (index != null)
        {
            openAccount(index, editorField(selected));
        }
        else if ("COA_TARGET_CHART_CONFLICT".equals(selected.code()))
        {
            openTargetRepair(null);
        }
    }

    private void openAccount(int index, String field)
    {
        List<Integer> rows = draft.rows();
        if (!canEdit() || index >= rows.size()) return;
        int sourceRow = rows.get(index);
        accounts.getItems().stream().filter(row -> row.sourceRow() == sourceRow).findFirst().ifPresent(row ->
        {
            accounts.getSelectionModel().clearSelection();
            accounts.getSelectionModel().select(row);
            editSelected();
            if (!Objects.equals(editingRow, sourceRow)) return;
            pages.getSelectionModel().select(1);
            focus(switch (field)
            {
                case ".code" -> code;
                case ".name" -> name;
                case ".type" -> type;
                case ".function" -> function;
                case ".subtype" -> subtype;
                case ".normalBalance" -> balance;
                case ".parentCode" -> parent;
                case ".posting" -> posting;
                case ".effectiveFrom" -> from;
                case ".effectiveTo" -> to;
                case ".openingBalance" -> amount;
                case ".currency" -> currency;
                default -> code;
            });
        });
    }

    private static void focus(Node field)
    {
        javafx.application.Platform.runLater(field::requestFocus);
    }

    private boolean hasEditor()
    {
        return editingRow != null || pendingCopy != null;
    }

    private boolean onEditorPage()
    {
        return step == Step.PROPOSALS && pages.getSelectionModel().getSelectedIndex() == 1;
    }

    private boolean canEdit()
    {
        return draft != null && !busy && !committed && scope.currentScope() && UiPermissionGate.allows(ApplicationPermission.BOOKKEEPING_WRITE);
    }

    private boolean ready()
    {
        return canEdit() && !setupDirty && !validationUnavailable
        && !editorDirty && !preview.hasBlockingErrors() && !draft.rows().isEmpty()
        && reviewed.isSelected() && (!opening.isVisible() || opening.isSelected());
    }

    private void availability()
    {
        boolean writable = canEdit();
        finish.setDisable(!ready());
        choose.setDisable(busy);
        back.setDisable(busy || editorDirty);
        cancel.setDisable(busy);
        next.setDisable(busy || switch (step)
        {
            case FILE -> source == null;
            case MODE -> source == null || !UiPermissionGate.allows(ApplicationPermission.BOOKKEEPING_WRITE);
            case PROPOSALS -> !ready();
            case CONFIRM -> true;
        });
        remedies.setDisable(!writable);
        refresh.setDisable(draft == null || busy || committed || scope != null && !scope.currentScope());
        edit.setDisable(!writable || accounts.getSelectionModel().getSelectedItem() == null);
        delete.setDisable(!writable || editorDirty || accounts.getSelectionModel().getSelectedItems().isEmpty());
        copy.setDisable(!writable || editorDirty || accounts.getSelectionModel().getSelectedItems().size() != 1);
        apply.setDisable(!writable || !hasEditor());
        cancelEdit.setDisable(busy || !hasEditor() || committed);
        editor.setDisable(!writable || !hasEditor());
        setupForm.setDisable(busy);
        reviewed.setDisable(!writable || editorDirty);
        opening.setDisable(!writable || editorDirty);
        capabilitiesChanged.run();
    }

    private void fail(Throwable error)
    {
        showError(UiErrors.safeMessage(error));
        availability();
    }

    private void showError(String message)
    {
        status.setText(message);
        status.pseudoClassStateChanged(WorkspaceTextContrastEnforcer.ERROR_TEXT, true);
    }

    @Override
    public void onPanelShown()
    {
        availability();
    }

    boolean busy()
    {
        return busy;
    }

    boolean hasReview()
    {
        return draft != null;
    }

    @Override
    public String title()
    {
        return csvFormat ? "Chart CSV Review" : "Chart JSON Review";
    }

    @Override
    public boolean hasUnsavedChanges()
    {
        return !committed && (source != null || draft != null || editorDirty);
    }

    @Override
    public Set<AppCommand> commandCapabilities()
    {
        return (onEditorPage() ? canEdit() && hasEditor() : step == Step.CONFIRM && ready())
        ? AppPanel.capabilities(AppCommand.SAVE_ACTIVE) : Set.of();
    }

    @Override
    public String commandLabel(AppCommand command)
    {
        return onEditorPage() ? "Apply Account Changes" : "Done";
    }

    @Override
    public Optional<ApplicationPermission> requiredPermission(AppCommand command)
    {
        return Optional.of(ApplicationPermission.BOOKKEEPING_WRITE);
    }

    @Override
    public void onSave()
    {
        if (onEditorPage()) applyEditor();
        else finishWizard();
    }

    @Override
    public String commandResultMessage(AppCommand command)
    {
        return status.getText();
    }

    @Override
    public String saveUnavailableReason()
    {
        return "Resolve blocking errors, Apply/Cancel editor changes and review the proposals and opening balances before importing.";
    }

    @Override
    public void setCommandCapabilitiesChangedListener(Runnable listener)
    {
        capabilitiesChanged = listener;
    }

    @Override
    public void setCommandResultListener(Consumer<RunCommandResult> listener)
    {
        resultListener = listener;
    }

    private static TextField text(String id)
    {
        TextField field = new TextField();
        field.setId(id);
        return field;
    }

    private static Node optionalField(ComboBox<?> combo, String id)
    {
        Button clear = new Button("Clear");
        clear.setId(id);
        clear.setOnAction(event -> combo.setValue(null));
        return new HBox(6,combo,clear);
    }

    private static <T> ComboBox<T> combo(T[] values, boolean optional)
    {
        ComboBox<T> combo = new ComboBox<>();
        if (optional) combo.getItems().add(null);
        combo.getItems().addAll(values);
        combo.setMinWidth(100);
        Function<Boolean,ListCell<T>> cell = button -> new ListCell<>()
        {
            @Override
            protected void updateItem(T value, boolean empty)
            {
                super.updateItem(value,empty);
                setText(empty && !button ? null : value == null ? (optional ? "None" : "Choose…") : value.toString());
            }
        };
        combo.setCellFactory(ignored -> cell.apply(false));
        combo.setButtonCell(cell.apply(true));
        return combo;
    }

    private static ScrollPane scroll(Node content)
    {
        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setMinSize(0,0);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        return scroll;
    }

    private static <T> void column(TableView<T> table, String title, Function<T,String> value, double width)
    {
        TableColumn<T,String> column = new TableColumn<>(title);
        column.setUserData(title);
        column.setCellValueFactory(cell -> new SimpleStringProperty(value.apply(cell.getValue())));
        column.setPrefWidth(width);
        column.setMinWidth(65);
        column.setSortable(true);
        column.setResizable(true);
        column.setReorderable(true);
        table.getColumns().add(column);
    }
}
