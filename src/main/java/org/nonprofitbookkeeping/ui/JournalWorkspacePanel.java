package org.nonprofitbookkeeping.ui;

import org.nonprofitbookkeeping.service.ApplicationPermission;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.event.Event;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceDialog;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableColumn.CellEditEvent;
import javafx.scene.control.TablePosition;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToolBar;
import javafx.scene.control.Tooltip;
import javafx.scene.control.cell.CheckBoxTableCell;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import org.nonprofitbookkeeping.model.CorrectionMethod;
import org.nonprofitbookkeeping.service.TransactionCommand;
import org.nonprofitbookkeeping.service.TransactionCommandValidator;
import org.nonprofitbookkeeping.service.TransactionEntryService;
import org.nonprofitbookkeeping.service.TransactionLineCommand;
import org.nonprofitbookkeeping.service.TransactionSupplementalLineCommand;
import org.nonprofitbookkeeping.service.TransactionSupplementalLineView;
import org.nonprofitbookkeeping.service.TransactionValidationResult;
import org.nonprofitbookkeeping.service.TransactionView;
import org.nonprofitbookkeeping.service.SupplementalOpenItemQueryService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Unified Journal workspace derived from the donor JournalPanelFX and
 * JournalEntryWorkspaceFX interaction model, backed only by current H2 services.
 */
public final class JournalWorkspacePanel implements AppPanel
{
    private static final String JOURNAL_TABLE_ID = "journalWorkspaceJournalTable";
    private static final String LINE_TABLE_ID = "journalWorkspaceEntryLineTable";
    private final BorderPane root = new BorderPane();
    private final BorderPane journal = new BorderPane();
    private final TableView<JournalTransactionRow> journalTable = new TableView<>();
    private final TableView<EditorLine> lineTable = new TableView<>();
    private final DatePicker fromDate = new DatePicker();
    private final DatePicker toDate = new DatePicker();
    private final TextField searchText = new TextField();
    private final TextField paymentBankFilter = new TextField();
    private final TextField fundFilter = new TextField();
    private final TextField eventFilter = new TextField();
    private final TextField fundChoiceSearch = new TextField();
    private final TextField eventChoiceSearch = new TextField();
    private final ComboBox<TransactionLineEditorModel.Option> selectedFund = new ComboBox<>();
    private final ComboBox<TransactionLineEditorModel.Option> selectedEvent = new ComboBox<>();
    private final Button applyFund = new Button("Apply Fund to Selected Lines");
    private final Button applyEvent = new Button("Apply Event to Selected Lines");
    private final Button clearEvent = new Button("Clear Event on Selected Lines");
    private long referenceGeneration;
    private long journalGeneration;
    private final DatePicker entryDate = new DatePicker();
    private final TextArea memoArea = new TextArea();
    private final TextField transferOrCheckReference = new TextField();
    private final DatePicker informationStatementDate = new DatePicker();
    private final DatePicker informationIncomingDate = new DatePicker();
    private final ComboBox<TransactionLineEditorModel.Option> payeeBox = new ComboBox<>();
    private final ComboBox<TransactionLineEditorModel.Option> bankAccountBox = new ComboBox<>();
    private final Label status = new Label("Journal is ready.");
    private final Label registerStatus = new Label();
    private final ErrorAction reconciliationRepair = new ErrorAction("journalProtectedReconciliation");
    private final ErrorAction entryReconciliationRepair = new ErrorAction("journalEntryProtectedReconciliation");
    private final javafx.scene.control.Hyperlink closedRangeLink = PeriodCloseNavigation.failureLink("journalClosedRangeLink");
    private final Label editorMode = new Label("New journal entry");
    private final Label transactionIdentity = new Label("Unsaved");
    private final Label transactionStatus = new Label("ENTERED after save");
    private final Label debitTotal = new Label("$0.00");
    private final Label creditTotal = new Label("$0.00");
    private final Label differenceTotal = new Label("$0.00");
    private final Label balanceStatus = new Label("Needs attention");
    private final Button goToInvalidLine = new Button("Go to line");
    private EditorLine invalidLine;
    private String invalidColumn;
    private final Label validationMessage = new Label("Enter at least two meaningful, balanced lines.");
    private final Button editButton = new Button("Edit Selected");
    private final Button saveButton = new Button("Save Entry");
    private final Button newButton = new Button("New Entry");
    private final Button deleteButton = new Button("Delete");
    private final Button removeLineButton = new Button("Remove Line");
    private final Button drillReconciliationButton = new Button("Open Selected Line Reconciliation");
    private static final int ENTRY_PANE = 1;
    private static final int ENTRY_LINES_PANE = 2;
    private final WorkPaneTabs workPanes = new WorkPaneTabs("journalWorkPanes");
    private final TabPane supplementalTabs = new TabPane();
    private final Map<SupplementalKind, CheckBox> supplementalSelections = new EnumMap<>(SupplementalKind.class);
    private final Map<SupplementalKind, TableView<SupplementalRow>> supplementalTables = new EnumMap<>(SupplementalKind.class);
    private final Map<SupplementalKind, Tab> supplementalTabIndex = new EnumMap<>(SupplementalKind.class);
    private final TransactionCommandValidator commandValidator = new TransactionCommandValidator();

    private TransactionLineEditorModel.ReferenceData referenceData = emptyReferenceData();
    private Long editTransactionId;
    private Long inspectedId;
    private Long requestedTransactionId;
    private boolean dirty;
    private boolean loading;
    private boolean saveInProgress;
    private java.util.function.Consumer<RunCommandResult> commandResults = ignored -> { };
    private UUID createRequestId;
    private long editorGeneration;
    private Runnable capabilitiesChanged = () -> {};

    public JournalWorkspacePanel()
    {
        root.setPadding(new Insets(8));
        root.getStyleClass().add("journal-workspace");
        Node workspaceHeader = buildWorkspaceHeader();

        buildJournalTable();
        buildLineTable();

        Node journalRegion = buildJournalRegion();
        Node entryHeaderRegion = buildEntryHeaderRegion();
        Node lineRegion = buildLineRegion();
        Node additionalDetails = buildAdditionalDetailsRegion();
        Node supplementalDetails = buildSupplementalRegion();

        SplitPane register = new SplitPane(workspaceHeader, journalRegion);
        register.setId("journalWorkspaceFiltersSplit");
        register.setOrientation(Orientation.VERTICAL);
        register.setDividerPositions(0.30);
        register.setMinSize(0, 0);
        workPanes.addPane("Journal", register)
                .addPane("Entry", entryHeaderRegion)
                .addPane("Entry Lines", lineRegion)
                .addPane("Additional Details", additionalDetails)
                .addPane("Supplemental Details", supplementalDetails);
        journal.setTop(new FlowPane(8, 6, newButton, saveButton));
        journal.setCenter(workPanes);
        status.setWrapText(true);
        var remedies = new FlowPane(8, 4, closedRangeLink, reconciliationRepair);
        remedies.visibleProperty().bind(closedRangeLink.visibleProperty().or(reconciliationRepair.visibleProperty()));
        remedies.managedProperty().bind(remedies.visibleProperty());
        journal.setBottom(new VBox(4, status, remedies));
        root.setCenter(journal);

        configureEditorListeners();
        loadReferenceData();
        startNew(false);
    }

    private Node buildWorkspaceHeader()
    {
        Label title = new Label("Journal");
        title.getStyleClass().add("panel-title");
        searchText.setTooltip(new javafx.scene.control.Tooltip("Fund and Event must match the same line. Results show complete transactions."));

        searchText.setPromptText("Memo, payee, check/reference or bank");
        searchText.setPrefColumnCount(18);
        Button applyFilters = new Button("Apply Filters");
        Button clearFilters = new Button("Clear Filters");
        Button refreshButton = new Button("Refresh");

        newButton.setId("journalWorkspaceNewButton");
        editButton.setId("journalWorkspaceEditButton");
        saveButton.setId("journalWorkspaceSaveButton");
        saveButton.getStyleClass().add("primary-action");
        deleteButton.setId("journalWorkspaceDeleteButton");
        refreshButton.setId("journalWorkspaceRefreshButton");
        status.setId("journalWorkspaceStatusLabel");

        javafx.scene.layout.FlowPane filters = new javafx.scene.layout.FlowPane(8, 6,
                new Label("From"), fromDate,
                new Label("To"), toDate,
                new Label("Search"), searchText,
                new Label("Fund name/code"), fundFilter,
                new Label("Event name/code"), eventFilter, new Label("Payment bank"), paymentBankFilter,
                applyFilters,
                clearFilters);
        filters.setAlignment(Pos.CENTER_LEFT);

        deleteButton.setText(deleteActionLabel());
        var rowActions = RowActions.install(journalTable, row -> List.of(
                new RowActions.Action("Open Journal Entry", () -> loadTransactionIntoEditor(row.transactionId(), true)),
                RowActions.copy("Copy Transaction #", row.transactionId())));
        javafx.scene.layout.FlowPane actions = new javafx.scene.layout.FlowPane(8, 6,
                editButton, deleteButton, refreshButton, rowActions);
        actions.setAlignment(Pos.CENTER_LEFT);

        applyFilters.setOnAction(event -> reloadJournal());
        clearFilters.setOnAction(event -> {
            fromDate.setValue(null);
            toDate.setValue(null);
            searchText.clear();
            fundFilter.clear();
            eventFilter.clear();
            paymentBankFilter.clear();
            reloadJournal();
        });
        newButton.setOnAction(event -> startNew(true));
        editButton.setOnAction(event -> editSelectedTransaction());
        saveButton.setOnAction(event -> saveCurrentEntry());
        deleteButton.setOnAction(event -> deleteOrReverseCurrentTransaction());
        UiPermissionGate.gate(newButton, ApplicationPermission.BOOKKEEPING_WRITE, "Create a journal entry");
        UiPermissionGate.gate(editButton, ApplicationPermission.BOOKKEEPING_WRITE, "Edit a journal entry");
        saveButton.setTooltip(new javafx.scene.control.Tooltip("Saves the header, entry lines, additional details and every supplemental tab together."));
        UiPermissionGate.gate(saveButton, ApplicationPermission.BOOKKEEPING_WRITE, "Save a journal entry");
        UiPermissionGate.gate(deleteButton, ApplicationPermission.BOOKKEEPING_WRITE, "Delete or reverse a journal entry");
        refreshButton.setOnAction(event -> reloadJournal());
        searchText.setOnAction(event -> reloadJournal());
        paymentBankFilter.setId("journalPaymentBankFilter");
        paymentBankFilter.setPromptText("Issuing bank code/name");
        paymentBankFilter.setOnAction(event -> reloadJournal());
        fundFilter.setId("journalFundFilter");
        eventFilter.setId("journalEventFilter");
        fundFilter.setPromptText("All funds");
        eventFilter.setPromptText("All events, including untagged");
        fundFilter.setOnAction(event -> reloadJournal());
        eventFilter.setOnAction(event -> reloadJournal());

        status.textProperty().addListener((observable, oldText, text) -> {
            PeriodCloseNavigation.clearFailure(closedRangeLink);
            reconciliationRepair.clear();
            ErrorAction.mark(status, false);
        });
        registerStatus.setId("journalRegisterStatus");
        registerStatus.setWrapText(true);
        VBox header = new VBox(6, title, filters, actions, registerStatus);
        ScrollPane headerScroll = scrollable(header, true);
        headerScroll.setId("journalWorkspaceFiltersScroll");
        headerScroll.setPrefHeight(155);

        return headerScroll;
    }

    private Node buildJournalRegion()
    {
        Label heading = sectionHeading("Journal Transactions");

        VBox region = new VBox(6, heading, journalTable);
        journalTable.setTooltip(new Tooltip("Double-click a transaction to open Entry."));
        region.setPadding(new Insets(4, 0, 4, 0));
        region.setMinSize(0, 0);
        VBox.setVgrow(journalTable, Priority.ALWAYS);
        return region;
    }

    private void buildJournalTable()
    {
        journalTable.setId(JOURNAL_TABLE_ID);
        journalTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        journalTable.setFixedCellSize(-1);
        journalTable.setPlaceholder(new Label("No journal transactions match the current filters."));
        journalTable.getColumns().add(journalColumn("Date", "date", 110, JournalTransactionRow::date));
        journalTable.getColumns().add(multilineJournalColumn("Account Title and Description", "accounts", 340, JournalTransactionRow::accounts));
        journalTable.getColumns().add(multilineJournalColumn("Fund", "funds", 180, JournalTransactionRow::funds));
        journalTable.getColumns().add(multilineJournalColumn("Event / Activity", "events", 210, JournalTransactionRow::events));
        var clearedColumn = journalColumn("Cleared", "cleared", 120, JournalTransactionRow::cleared);
        var clearedHeading = new Label("ⓘ");
        clearedHeading.setAccessibleText("Help for bank clearing");
        ControlHelp.tip(clearedHeading, "Shows the reconciliation state of the bank lines. Use Banking to match and clear them.");
        clearedColumn.setGraphic(clearedHeading);
        journalTable.getColumns().add(clearedColumn);
        journalTable.getColumns().add(multilineJournalColumn("Debit", "debits", 120, JournalTransactionRow::debits));
        journalTable.getColumns().add(multilineJournalColumn("Credit", "credits", 120, JournalTransactionRow::credits));
        journalTable.getColumns().add(journalColumn("Transaction ID", "transactionId", 110, row -> String.valueOf(row.transactionId())));
        journalTable.getColumns().add(journalColumn("Supplemental", "supplemental", 140, JournalTransactionRow::supplemental));
        journalTable.getColumns().add(multilineJournalColumn("Memo / Details", "details", 320, JournalTransactionRow::details));

        journalTable.setRowFactory(table -> {
            TableRow<JournalTransactionRow> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2 && !row.isEmpty())
                {
                    loadTransactionIntoEditor(row.getItem().transactionId(), true);
                }
            });
            return row;
        });
        journalTable.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, newValue) -> updateActionState());
    }

    private TableColumn<JournalTransactionRow, String> journalColumn(
            String title,
            String key,
            double width,
            Function<JournalTransactionRow, String> getter)
    {
        TableColumn<JournalTransactionRow, String> column = configuredColumn(title, key, width);
        column.setCellValueFactory(value -> new SimpleStringProperty(getter.apply(value.getValue())));
        return column;
    }

    private TableColumn<JournalTransactionRow, String> multilineJournalColumn(
            String title,
            String key,
            double width,
            Function<JournalTransactionRow, String> getter)
    {
        TableColumn<JournalTransactionRow, String> column = journalColumn(title, key, width, getter);
        column.setCellFactory(ignored -> new TableCell<>()
        {
            private final Label label = new Label();

            {
                label.setWrapText(false);
                label.setMaxWidth(Double.MAX_VALUE);
                label.setAlignment(Pos.TOP_LEFT);
            }

            @Override
            protected void updateItem(String item, boolean empty)
            {
                super.updateItem(item, empty);
                if (empty)
                {
                    setGraphic(null);
                    setText(null);
                }
                else
                {
                    label.setText(item == null ? "" : item);
                    setGraphic(label);
                    setText(null);
                }
            }
        });
        return column;
    }

    private Node buildEntryHeaderRegion()
    {
        editorMode.getStyleClass().add("panel-title");
        entryDate.setId("journalEntryDate");
        memoArea.setId("journalEntryMemo");
        memoArea.setWrapText(true);
        memoArea.setPrefRowCount(2);
        memoArea.setMaxWidth(Double.MAX_VALUE);

        GridPane form = new GridPane();
        form.setHgap(10);
        form.setVgap(8);
        form.setPadding(new Insets(6));
        ColumnConstraints labelColumn = new ColumnConstraints(70);
        ColumnConstraints dateColumn = new ColumnConstraints(180);
        ColumnConstraints memoLabelColumn = new ColumnConstraints(55);
        ColumnConstraints memoColumn = new ColumnConstraints();
        memoColumn.setHgrow(Priority.ALWAYS);
        form.getColumnConstraints().setAll(labelColumn, dateColumn, memoLabelColumn, memoColumn);
        form.add(new Label("Date"), 0, 0);
        form.add(entryDate, 1, 0);
        form.add(new Label("Memo"), 2, 0);
        form.add(memoArea, 3, 0);
        GridPane.setHgrow(memoArea, Priority.ALWAYS);

        HBox totals = new HBox(18,
                labelledValue("Debit", debitTotal),
                labelledValue("Credit", creditTotal),
                labelledValue("Difference", differenceTotal),
                balanceStatus);
        totals.setAlignment(Pos.CENTER_LEFT);
        validationMessage.setWrapText(true);
        validationMessage.setId("journalEntryValidation");

        goToInvalidLine.setId("journalGoToInvalidLine");
        Wizard.show(goToInvalidLine, false);
        goToInvalidLine.setOnAction(event ->
        {
            int row = lineTable.getItems().indexOf(invalidLine);
            if (row < 0) return;
            workPanes.getSelectionModel().select(ENTRY_LINES_PANE);
            var column = lineTable.getColumns().stream().filter(value -> invalidColumn.equals(value.getId()))
                    .findFirst().orElse(null);
            lineTable.getSelectionModel().clearAndSelect(row);
            lineTable.getFocusModel().focus(row, column);
            lineTable.scrollTo(row);
            if (column != null) lineTable.scrollToColumn(column);
            lineTable.requestFocus();
        });
        validationMessage.textProperty().addListener((o, a, b) -> {
            Wizard.show(goToInvalidLine, false);
            entryReconciliationRepair.clear();
            ErrorAction.mark(validationMessage, false);
        });
        Button openLines = new Button("Open Entry Lines");
        openLines.setId("journalOpenEntryLines");
        openLines.setOnAction(event -> workPanes.getSelectionModel().select(ENTRY_LINES_PANE));
        VBox content = new VBox(8, editorMode, form, totals, openLines, validationMessage, goToInvalidLine, entryReconciliationRepair);
        content.setPadding(new Insets(6));
        content.setMinSize(Region.USE_PREF_SIZE, 0);
        ScrollPane scroll = scrollable(content, true);
        scroll.setId("journalWorkspaceEntryHeaderScroll");
        return scroll;
    }

    private Node buildLineRegion()
    {
        Button addLine = new Button("Add Line");
        Button duplicateLine = new Button("Duplicate Line");
        addLine.setOnAction(event -> addEditorLine(null));
        duplicateLine.setOnAction(event -> duplicateSelectedLine());
        drillReconciliationButton.setOnAction(event -> openSelectedLineReconciliation());
        removeLineButton.setOnAction(event -> removeSelectedLine());
        ToolBar tools = new ToolBar(addLine, duplicateLine, removeLineButton, drillReconciliationButton);
        VBox region = new VBox(6, tools, buildTaggingControls(), lineTable);
        region.setPadding(new Insets(4));
        region.setMinSize(0, Region.USE_COMPUTED_SIZE);
        lineTable.setMinHeight(100);
        VBox.setVgrow(lineTable, Priority.ALWAYS);
        return region;
    }

    private Node buildTaggingControls()
    {
        fundChoiceSearch.setId("journalFundChoiceSearch");
        eventChoiceSearch.setId("journalEventChoiceSearch");
        selectedFund.setId("journalSelectedFund");
        selectedEvent.setId("journalSelectedEvent");
        applyFund.setId("journalApplyFund");
        applyEvent.setId("journalApplyEvent");
        clearEvent.setId("journalClearEvent");
        fundChoiceSearch.setPromptText("Find fund by name/code");
        eventChoiceSearch.setPromptText("Find event by name/code");
        selectedFund.setPrefWidth(230);
        selectedEvent.setPrefWidth(230);
        selectedFund.setConverter(new OptionConverter());
        selectedEvent.setConverter(new OptionConverter());
        fundChoiceSearch.textProperty().addListener((obs, oldValue, newValue) -> filterTagChoices());
        eventChoiceSearch.textProperty().addListener((obs, oldValue, newValue) -> filterTagChoices());
        selectedFund.valueProperty().addListener((obs, oldValue, newValue) -> updateTagActions());
        selectedEvent.valueProperty().addListener((obs, oldValue, newValue) -> updateTagActions());
        lineTable.getSelectionModel().getSelectedItems().addListener(
                (javafx.collections.ListChangeListener<EditorLine>) change -> updateTagActions());
        applyFund.setOnAction(event -> applyTags(true, false));
        applyEvent.setOnAction(event -> applyTags(false, false));
        clearEvent.setOnAction(event -> applyTags(false, true));
        applyFund.setTooltip(new Tooltip("Apply this Fund to selected lines only; Event assignments stay as entered."));
        applyEvent.setTooltip(new Tooltip("Apply this Event to selected lines only; Fund assignments stay as entered."));
        UiPermissionGate.gate(applyFund, ApplicationPermission.BOOKKEEPING_WRITE, "Assign a fund");
        UiPermissionGate.gate(applyEvent, ApplicationPermission.BOOKKEEPING_WRITE, "Assign an event");
        UiPermissionGate.gate(clearEvent, ApplicationPermission.BOOKKEEPING_WRITE, "Clear an event assignment");
        Button refresh = new Button("Refresh Fund/Event Choices");
        refresh.setId("journalRefreshChoices");
        refresh.setOnAction(event -> loadReferenceData());
        Button events = new Button("Events / Activities");
        events.setOnAction(event -> DrillThroughCoordinator.openPanelWithContext(AppPanelId.ACTIVITIES, ""));
        Button funds = new Button("Funds");
        funds.setOnAction(event -> DrillThroughCoordinator.openPanelWithContext(AppPanelId.FUNDS, ""));
        Button merchants = new Button("Merchants");
        merchants.setId("journalMerchants");
        merchants.setOnAction(event -> DrillThroughCoordinator.openPanelWithContext(AppPanelId.MERCHANTS, ""));
        Button counterparties = new Button("Payees / Counterparties");
        counterparties.setId("journalCounterparties");
        counterparties.setOnAction(event -> DrillThroughCoordinator.openPanelWithContext(AppPanelId.COUNTERPARTIES, ""));
        Button budgetCategories = new Button("Budget Categories");
        budgetCategories.setId("journalBudgetCategories");
        budgetCategories.setOnAction(event -> DrillThroughCoordinator.openPanelWithContext(AppPanelId.BUDGET_CATEGORIES, ""));

        javafx.scene.layout.FlowPane controls = new javafx.scene.layout.FlowPane(8, 6,
                new Label("Fund"), fundChoiceSearch, selectedFund, applyFund,
                new Label("Event / Activity"), eventChoiceSearch, selectedEvent, applyEvent, clearEvent,
                refresh, events, funds, budgetCategories, counterparties, merchants);
        updateTagActions();
        ScrollPane scroll = scrollable(new VBox(4, controls), true);
        scroll.setId("journalTaggingScroll");
        scroll.setMinHeight(90);
        scroll.setPrefHeight(130);
        return scroll;
    }

    private void filterTagChoices()
    {
        String fundText = fundChoiceSearch.getText().strip().toLowerCase(Locale.ROOT);
        String eventText = eventChoiceSearch.getText().strip().toLowerCase(Locale.ROOT);
        var previousFund = selectedFund.getValue();
        var previousEvent = selectedEvent.getValue();
        selectedFund.getItems().setAll(referenceData.funds().stream()
                .filter(option -> option.label().toLowerCase(Locale.ROOT).contains(fundText)).toList());
        selectedEvent.getItems().setAll(referenceData.activities().stream()
                .filter(option -> option.label().toLowerCase(Locale.ROOT).contains(eventText)).toList());
        selectedFund.setValue(selectedFund.getItems().stream()
                .filter(option -> previousFund != null && option.id().equals(previousFund.id())).findFirst().orElse(null));
        selectedEvent.setValue(selectedEvent.getItems().stream()
                .filter(option -> previousEvent != null && option.id().equals(previousEvent.id())).findFirst().orElse(null));
        updateTagActions();
    }

    private void updateTagActions()
    {
        boolean empty = lineTable.getSelectionModel().getSelectedItems().isEmpty();
        applyFund.setDisable(empty || selectedFund.getValue() == null);
        applyEvent.setDisable(empty || selectedEvent.getValue() == null);
        clearEvent.setDisable(empty);
    }

    private void applyTags(boolean fund, boolean clear)
    {
        if (!UiPermissionGate.allows(ApplicationPermission.BOOKKEEPING_WRITE))
        {
            return;
        }
        var value = fund ? selectedFund.getValue() : selectedEvent.getValue();
        if (!clear && value == null)
        {
            return;
        }
        for (EditorLine row : List.copyOf(lineTable.getSelectionModel().getSelectedItems()))
        {
            if (fund)
            {
                row.setFund(value);
            }
            else
            {
                row.setActivity(clear ? null : value);
            }
        }
        lineTable.refresh();
        recalculateTotals();
    }

    private void buildLineTable()
    {
        lineTable.setId(LINE_TABLE_ID);
        lineTable.setEditable(true);
        lineTable.getSelectionModel().setSelectionMode(javafx.scene.control.SelectionMode.MULTIPLE);
        lineTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        lineTable.setPlaceholder(new Label("Use Add Line to create accounting lines."));

        lineTable.getColumns().add(optionColumn("Account", "account", 250,
                EditorLine::accountProperty,
                () -> referenceData.accounts()));
        lineTable.getColumns().add(optionColumn("Fund", "fund", 185,
                EditorLine::fundProperty,
                () -> referenceData.funds()));
        lineTable.getColumns().add(optionColumn("Event / Activity", "activity", 210,
                EditorLine::activityProperty,
                () -> referenceData.activities()));
        lineTable.getColumns().add(readOnlyTextColumn("Bank state", "bankState", 115,
                EditorLine::bankStateProperty));
        var clearedOn = readOnlyTextColumn("Cleared on", "clearedOn", 120, EditorLine::clearedOnProperty);
        var clearingDateHelp = new Label("ⓘ");
        clearingDateHelp.setAccessibleText("Help for clearing date");
        ControlHelp.tip(clearingDateHelp, "The bank clearing date recorded in reconciliation. Use Banking to match and clear this bank line.");
        clearedOn.setGraphic(clearingDateHelp);
        lineTable.getColumns().add(clearedOn);
        lineTable.getColumns().add(optionColumn("Budget", "budget", 170,
                EditorLine::budgetProperty,
                () -> referenceData.budgetCategories()));
        lineTable.getColumns().add(moneyColumn("Debit", "debit", 120,
                EditorLine::debitProperty,
                (row, value) -> {
                    row.setDebit(normalizeExactMoney(value));
                    BigDecimal amount = parseMoney(row.getDebit());
                    if (amount != null && amount.signum() > 0)
                    {
                        row.setCredit("");
                    }
                }));
        lineTable.getColumns().add(moneyColumn("Credit", "credit", 120,
                EditorLine::creditProperty,
                (row, value) -> {
                    row.setCredit(normalizeExactMoney(value));
                    BigDecimal amount = parseMoney(row.getCredit());
                    if (amount != null && amount.signum() > 0)
                    {
                        row.setDebit("");
                    }
                }));
        lineTable.getColumns().add(optionColumn("Merchant", "merchant", 165,
                EditorLine::merchantProperty,
                () -> referenceData.merchants()));

        TableColumn<EditorLine, String> function = new TableColumn<>("Expense function");
        configureColumn(function, "expenseFunction", 185);
        function.setCellValueFactory(cell -> cell.getValue().expenseFunction);
        function.setCellFactory(ignored -> new ExpenseFunctionTableCell());
        function.setOnEditCommit(event -> event.getRowValue().expenseFunction.set(safe(event.getNewValue())));
        lineTable.getColumns().add(function);

        TableColumn<EditorLine, Boolean> nmr = new TableColumn<>("NMR");
        configureColumn(nmr, "nmr", 80);
        nmr.setCellValueFactory(value -> value.getValue().nmrProperty());
        nmr.setCellFactory(CheckBoxTableCell.forTableColumn(nmr));
        lineTable.getColumns().add(nmr);

        TableColumn<EditorLine, String> paymentMethodColumn = new TableColumn<>("Payment method");
        configureColumn(paymentMethodColumn, "paymentMethod", 135);
        paymentMethodColumn.setCellValueFactory(cell -> cell.getValue().paymentMethod);
        paymentMethodColumn.setCellFactory(ignored -> new PaymentMethodTableCell());
        paymentMethodColumn.setOnEditCommit(event -> event.getRowValue().paymentMethod.set(safe(event.getNewValue())));
        lineTable.getColumns().add(paymentMethodColumn);
        lineTable.getColumns().add(textColumn("Check / Reference", "paymentReference", 160,
                row -> row.paymentReference, (row, value) -> row.paymentReference.set(value)));
        lineTable.getColumns().add(textColumn("Issued on", "paymentIssued", 130,
                row -> row.paymentIssued, (row, value) -> row.paymentIssued.set(paymentDateText(value))));
        lineTable.getColumns().add(textColumn("Delivered on", "paymentDelivered", 130,
                row -> row.paymentDelivered, (row, value) -> row.paymentDelivered.set(paymentDateText(value))));
        lineTable.getColumns().add(textColumn("Notes", "notes", 260,
                EditorLine::notesProperty,
                EditorLine::setNotes));

        lineTable.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, newValue) -> updateActionState());
        lineTable.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.INSERT)
            {
                addEditorLine(null);
                event.consume();
            }
        });
    }

    private TableColumn<EditorLine, TransactionLineEditorModel.Option> optionColumn(
            String title,
            String key,
            double width,
            Function<EditorLine, ObjectProperty<TransactionLineEditorModel.Option>> property,
            Supplier<List<TransactionLineEditorModel.Option>> options)
    {
        TableColumn<EditorLine, TransactionLineEditorModel.Option> column = new TableColumn<>(title);
        configureColumn(column, key, width);
        column.setCellValueFactory(value -> property.apply(value.getValue()));
        column.setCellFactory(ignored -> new OptionTableCell<>(options));
        column.setOnEditCommit(event -> {
            property.apply(event.getRowValue()).set(event.getNewValue());
            markDirty();
            recalculateTotals();
        });
        return column;
    }

    private TableColumn<EditorLine, String> moneyColumn(
            String title,
            String key,
            double width,
            Function<EditorLine, StringProperty> property,
            BiConsumer<EditorLine, String> setter)
    {
        return textColumn(title, key, width, property, (row, value) -> {
            setter.accept(row, value);
            recalculateTotals();
            lineTable.refresh();
        });
    }

    private TableColumn<EditorLine, String> readOnlyTextColumn(
            String title,
            String key,
            double width,
            Function<EditorLine, StringProperty> property)
    {
        TableColumn<EditorLine, String> column = new TableColumn<>(title);
        configureColumn(column, key, width);
        column.setEditable(false);
        column.setCellValueFactory(value -> property.apply(value.getValue()));
        return column;
    }

    private TableColumn<EditorLine, String> textColumn(
            String title,
            String key,
            double width,
            Function<EditorLine, StringProperty> property,
            BiConsumer<EditorLine, String> setter)
    {
        TableColumn<EditorLine, String> column = new TableColumn<>(title);
        configureColumn(column, key, width);
        column.setCellValueFactory(value -> property.apply(value.getValue()));
        column.setCellFactory(ignored -> new FocusCommitTextCell<>());
        column.setOnEditCommit(event -> {
            setter.accept(event.getRowValue(), safe(event.getNewValue()));
            markDirty();
        });
        return column;
    }

    private Node buildAdditionalDetailsRegion()
    {
        payeeBox.setId("journalPayee");
        payeeBox.setConverter(new OptionConverter());
        bankAccountBox.setConverter(new OptionConverter());
        payeeBox.setMaxWidth(Double.MAX_VALUE);
        bankAccountBox.setMaxWidth(Double.MAX_VALUE);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(9);
        grid.setPadding(new Insets(8));
        ColumnConstraints labels = new ColumnConstraints(125);
        ColumnConstraints values = new ColumnConstraints();
        values.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().setAll(labels, values);
        addDetailField(grid, 0, "Transaction", transactionIdentity);
        addDetailField(grid, 1, "Status", transactionStatus);
        addDetailField(grid, 2, "Payee", payeeBox);
        addDetailField(grid, 3, "Bank account", bankAccountBox);
        transferOrCheckReference.setId("journalTransferCheckReference");
        informationStatementDate.setId("journalInformationStatementDate");
        informationIncomingDate.setId("journalInformationIncomingDate");
        transferOrCheckReference.setTooltip(new javafx.scene.control.Tooltip("Informational transfer/check reference. Structured payment facts remain on the bank line."));
        informationStatementDate.setTooltip(new javafx.scene.control.Tooltip("Date shown on the source statement; this information does not mark a bank line cleared."));
        informationIncomingDate.setTooltip(new javafx.scene.control.Tooltip("Source date of the incoming check or transfer."));
        DatePicker additionalTransactionDate = new DatePicker();
        additionalTransactionDate.setId("journalAdditionalTransactionDate");
        additionalTransactionDate.valueProperty().bindBidirectional(entryDate.valueProperty());
        addDetailField(grid, 4, "Transaction date", additionalTransactionDate);
        addDetailField(grid, 5, "Transfer ID / Check #", transferOrCheckReference);
        addDetailField(grid, 6, "Statement / cleared date (information)", informationStatementDate);
        addDetailField(grid, 7, "Incoming check / transfer date", informationIncomingDate);

        bankAccountBox.setTooltip(new javafx.scene.control.Tooltip("Header bank context only. Enter payment method and check details on each bank line."));
        VBox content = new VBox(grid);
        content.setPadding(new Insets(4));
        content.setMinSize(0, 0);
        ScrollPane scroll = scrollable(content, true);
        scroll.setId("journalWorkspaceAdditionalDetailsScroll");
        return scroll;
    }

    private Node buildSupplementalRegion()
    {
        FlowPane toggles = new FlowPane(8, 8);
        toggles.setAlignment(Pos.CENTER_LEFT);
        for (SupplementalKind kind : SupplementalKind.values())
        {
            CheckBox checkBox = new CheckBox(kind.toggleLabel());
            checkBox.setId("journalSupplemental" + kind.name());
            checkBox.setOnAction(event -> {
                markDirty();
                updateSupplementalAvailability();
            });
            supplementalSelections.put(kind, checkBox);
            toggles.getChildren().add(checkBox);

            Tab tab = buildSupplementalTab(kind);
            supplementalTabIndex.put(kind, tab);
            supplementalTabs.getTabs().add(tab);
        }
        supplementalTabs.setId("journalSupplementalTabs");
        supplementalTabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        updateSupplementalAvailability();

        supplementalTabs.setMinHeight(260);
        VBox content = new VBox(8, toggles, supplementalTabs);
        content.setPadding(new Insets(4));
        content.setMinWidth(0);
        VBox.setVgrow(supplementalTabs, Priority.ALWAYS);
        return content;
    }

    private Tab buildSupplementalTab(SupplementalKind kind)
    {
        TableView<SupplementalRow> table = new TableView<>();
        table.setId("journalWorkspaceSupplemental" + kind.name() + "Table");
        table.setEditable(true);
        table.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        table.setPlaceholder(new Label("No " + kind.tabTitle().toLowerCase(Locale.ROOT) + " details."));
        table.getColumns().add(supplementalTextColumn("Item ID", "itemId", 220, SupplementalRow::itemIdProperty, SupplementalRow::setItemId));
        table.getColumns().add(supplementalTextColumn("Effect", "itemEffect", 105, SupplementalRow::itemEffectProperty, SupplementalRow::setItemEffect));
        table.getColumns().add(supplementalTextColumn("Ledger Line", "transactionLine", 95, SupplementalRow::transactionLineProperty, SupplementalRow::setTransactionLine));
        if (kind == SupplementalKind.OTHER_LIABILITY)
        {
            TableColumn<SupplementalRow, TransactionLineEditorModel.Option> recipient = new TableColumn<>("NMR recipient");
            configureColumn(recipient, "nmrRecipient", 200);
            recipient.setCellValueFactory(value -> value.getValue().nmrRecipient);
            recipient.setCellFactory(ignored -> new OptionTableCell<>(() -> {
                List<TransactionLineEditorModel.Option> choices = new ArrayList<>();
                choices.add(null);
                choices.addAll(referenceData.counterparties());
                return choices;
            }));
            recipient.setOnEditCommit(event -> {
                event.getRowValue().nmrRecipient.set(event.getNewValue());
                markDirty();
            });
            table.getColumns().add(recipient);
            TableColumn<SupplementalRow, String> movement = new TableColumn<>("NMR movement");
            configureColumn(movement, "nmrMovement", 190);
            movement.setCellValueFactory(value -> value.getValue().nmrMovement);
            movement.setCellFactory(ignored -> new NmrMovementTableCell());
            movement.setOnEditCommit(event -> {
                event.getRowValue().nmrMovement.set(safe(event.getNewValue()));
                markDirty();
            });
            table.getColumns().add(movement);
            table.getColumns().add(supplementalTextColumn("NMR evidence", "nmrEvidence", 240,
                    row -> row.nmrEvidence, (row, value) -> row.nmrEvidence.set(safe(value))));
        }
        if (kind == SupplementalKind.RECEIVABLE)
        {
            TableColumn<SupplementalRow, String> role = new TableColumn<>("Merchant role");
            configureColumn(role, "merchantRole", 180);
            role.setCellValueFactory(value -> value.getValue().merchantRole);
            role.setCellFactory(ignored -> new NmrMovementTableCell(java.util.Arrays.stream(org.nonprofitbookkeeping.model.MerchantReceivableRole.values()).map(Enum::name).toList()));
            role.setOnEditCommit(event -> {
                event.getRowValue().merchantRole.set(safe(event.getNewValue()));
                markDirty();
            });
            table.getColumns().add(role);
            table.getColumns().add(supplementalTextColumn("Observed withholding", "merchantWithheld", 190,
                    row -> row.merchantWithheld, SupplementalRow::setMerchantWithheld));
            table.getColumns().add(supplementalTextColumn("Observation / settlement evidence", "merchantEvidence", 250,
                    row -> row.merchantEvidence, (row, value) -> row.merchantEvidence.set(safe(value))));
            table.getColumns().add(supplementalTextColumn("Payout lines", "merchantPayoutLines", 150,
                    row -> row.merchantPayoutLines, (row, value) -> row.merchantPayoutLines.set(safe(value))));
            table.getColumns().add(supplementalTextColumn("Fee lines", "merchantFeeLines", 150,
                    row -> row.merchantFeeLines, (row, value) -> row.merchantFeeLines.set(safe(value))));
            table.getColumns().add(supplementalTextColumn("NMR discharge lines", "merchantNmrLines", 180,
                    row -> row.merchantNmrLines, (row, value) -> row.merchantNmrLines.set(safe(value))));
        }
        table.getColumns().add(supplementalTextColumn("Entry Ref", "entryRef", 140, SupplementalRow::entryRefProperty, SupplementalRow::setEntryRef));
        table.getColumns().add(supplementalTextColumn("Counterparty", "counterparty", 170, SupplementalRow::counterpartyProperty, SupplementalRow::setCounterparty));
        table.getColumns().add(supplementalTextColumn("Description", "description", 240, SupplementalRow::descriptionProperty, SupplementalRow::setDescription));
        table.getColumns().add(supplementalTextColumn("Reference", "reference", 150, SupplementalRow::referenceProperty, SupplementalRow::setReference));
        table.getColumns().add(supplementalTextColumn("Amount", "amount", 120, SupplementalRow::amountProperty,
                (row, value) -> row.setAmount(normalizeMoney(value))));
        if (kind.dueDate())
        {
            table.getColumns().add(supplementalTextColumn("Due Date", "dueDate", 120, SupplementalRow::dueDateProperty, SupplementalRow::setDueDate));
        }
        if (kind.dateRange())
        {
            table.getColumns().add(supplementalTextColumn("Start Date", "startDate", 120, SupplementalRow::startDateProperty, SupplementalRow::setStartDate));
            table.getColumns().add(supplementalTextColumn("End Date", "endDate", 120, SupplementalRow::endDateProperty, SupplementalRow::setEndDate));
        }
        table.getColumns().add(supplementalTextColumn("Notes", "notes", 240, SupplementalRow::notesProperty, SupplementalRow::setNotes));
        supplementalTables.put(kind, table);

        Button add = new Button("Add Open Item Detail");
        Button apply = new Button("Apply Existing Item");
        Button remove = new Button("Remove Detail");
        add.setOnAction(event -> addSupplementalRow(kind));
        apply.setOnAction(event -> applyExistingSupplementalItem(kind));
        remove.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        remove.setOnAction(event -> {
            SupplementalRow selected = table.getSelectionModel().getSelectedItem();
            if (selected != null)
            {
                table.getItems().remove(selected);
                markDirty();
            }
        });
        add.setTooltip(new Tooltip("Add a draft open item linked to a 1-based entry-line number."));
        apply.setTooltip(new Tooltip("Apply an existing open item; Save Entry saves every supplemental tab."));
        remove.setTooltip(new Tooltip("Remove the selected detail from this entry; Save Entry applies the correction."));
        table.setTooltip(new Tooltip(kind == SupplementalKind.RECEIVABLE
                ? "Link payout and fee lines by number; Merchant, Fund and Event must match."
                : kind == SupplementalKind.OTHER_LIABILITY
                    ? "Choose an NMR recipient explicitly; keep its account, Fund and Event consistent."
                    : "Link each detail to an entry-line number and choose Increase or Decrease."));
        table.setMinSize(0, 0);
        VBox panel = new VBox(6, new javafx.scene.layout.FlowPane(8, 6, add, apply, remove), table);
        panel.setMinSize(0, 0);
        VBox.setVgrow(table, Priority.ALWAYS);
        Tab tab = new Tab(kind.tabTitle(), panel);
        tab.setClosable(false);
        return tab;
    }

    private TableColumn<SupplementalRow, String> supplementalTextColumn(
            String title,
            String key,
            double width,
            Function<SupplementalRow, StringProperty> property,
            BiConsumer<SupplementalRow, String> setter)
    {
        TableColumn<SupplementalRow, String> column = new TableColumn<>(title);
        configureColumn(column, key, width);
        column.setCellValueFactory(value -> property.apply(value.getValue()));
        column.setCellFactory(ignored -> new FocusCommitTextCell<>());
        column.setOnEditCommit(event -> {
            setter.accept(event.getRowValue(), safe(event.getNewValue()));
            markDirty();
            event.getTableView().refresh();
        });
        return column;
    }

    private void configureEditorListeners()
    {
        entryDate.valueProperty().addListener((obs, oldValue, newValue) ->
        {
            entryDate.pseudoClassStateChanged(ErrorAction.INVALID_FIELD, false);
            markDirty();
        });
        transferOrCheckReference.textProperty().addListener((obs, oldValue, newValue) -> markDirty());
        informationStatementDate.valueProperty().addListener((obs, oldValue, newValue) -> markDirty());
        informationStatementDate.getEditor().textProperty().addListener((obs, oldValue, newValue) -> markDirty());
        informationIncomingDate.getEditor().textProperty().addListener((obs, oldValue, newValue) -> markDirty());
        informationIncomingDate.valueProperty().addListener((obs, oldValue, newValue) -> markDirty());
        memoArea.textProperty().addListener((obs, oldValue, newValue) -> markDirty());
        payeeBox.valueProperty().addListener((obs, oldValue, newValue) -> markDirty());
        bankAccountBox.valueProperty().addListener((obs, oldValue, newValue) -> markDirty());
        updateActionState();
    }

    private void loadReferenceData()
    {
        long generation = ++referenceGeneration;
        UiAsync.run("journal-workspace-reference-data",
                () -> UiServiceRegistry.transactionReferenceData().loadActiveReferenceData(),
                data ->
                {
                    if (generation != referenceGeneration)
                    {
                        return;
                    }
                    boolean wasLoading = loading;
                    boolean wasDirty = dirty;
                    loading = true;
                    try
                    {
                        referenceData = data;
                        var payee = payeeBox.getValue();
                        var bank = bankAccountBox.getValue();
                        payeeBox.getItems().setAll(data.counterparties());
                        bankAccountBox.getItems().setAll(data.accounts());
                        payeeBox.setValue(payee);
                        bankAccountBox.setValue(bank);
                        resolveLoadedOptions();
                        filterTagChoices();
                        lineTable.refresh();
                    }
                    finally
                    {
                        loading = wasLoading;
                        dirty = wasDirty;
                    }
                    status.setText("Refreshed choices; current entry and line assignments retained.");
                },
                ex -> status.setText("Reference choices unavailable: " + UiErrors.safeMessage(ex)));
    }

    private void resolveLoadedOptions()
    {
        payeeBox.setValue(resolveOption(payeeBox.getValue(), referenceData.counterparties()));
        bankAccountBox.setValue(resolveOption(bankAccountBox.getValue(), referenceData.accounts()));
        for (var table : supplementalTables.values())
        {
            for (var row : table.getItems())
            {
                row.nmrRecipient.set(resolveOption(row.nmrRecipient.get(), referenceData.counterparties()));
            }
            table.refresh();
        }
        for (EditorLine row : lineTable.getItems())
        {
            row.setAccount(resolveOption(row.getAccount(), referenceData.accounts()));
            row.setFund(resolveOption(row.getFund(), referenceData.funds()));
            row.setBudget(resolveOption(row.getBudget(), referenceData.budgetCategories()));
            row.setActivity(resolveOption(row.getActivity(), referenceData.activities()));
            row.setMerchant(resolveOption(row.getMerchant(), referenceData.retainedMerchants()));
        }
    }

    private TransactionLineEditorModel.Option resolveOption(
            TransactionLineEditorModel.Option current,
            List<TransactionLineEditorModel.Option> options)
    {
        if (current == null || current.id() == null)
        {
            return current;
        }
        return options.stream().filter(option -> Objects.equals(option.id(), current.id())).findFirst().orElse(current);
    }

    private void reloadJournal()
    {
        ErrorAction.mark(registerStatus, false);
        registerStatus.setText("Loading journal transactions...");
        Long centerId = requestedTransactionId != null ? requestedTransactionId : selectedTransactionId();
        long generation = ++journalGeneration;
        LocalDate from = fromDate.getValue(), through = toDate.getValue();
        String text = searchText.getText(), fundText = fundFilter.getText(), eventText = eventFilter.getText(), paymentBankText = paymentBankFilter.getText();
        UiAsync.run("journal-workspace-load",
                () -> UiServiceRegistry.transactionEntry().search(from, through, text, fundText, eventText, paymentBankText, 500),
                views -> {
                    if (generation != journalGeneration)
                    {
                        return;
                    }
                    List<JournalTransactionRow> rows = views.stream().map(JournalTransactionRow::from).toList();
                    journalTable.getItems().setAll(rows);
                    centerJournalSelection(centerId);
                    requestedTransactionId = null;
                    registerStatus.setText("Loaded " + rows.size() + " journal transaction(s).");
                    updateActionState();
                },
                ex -> {
                    if (generation != journalGeneration) return;
                    registerStatus.setText("Failed to load journal transactions: " + UiErrors.safeMessage(ex));
                    ErrorAction.mark(registerStatus, true);
                });
    }

    private void centerJournalSelection(Long transactionId)
    {
        if (transactionId == null)
        {
            return;
        }
        for (int index = 0; index < journalTable.getItems().size(); index++)
        {
            if (Objects.equals(transactionId, journalTable.getItems().get(index).transactionId()))
            {
                journalTable.getSelectionModel().select(index);
                journalTable.scrollTo(index);
                return;
            }
        }
    }

    private void startNew(boolean confirmDiscard)
    {
        if (saveInProgress)
        {
            status.setText(saveUnavailableReason());
            return;
        }
        if (confirmDiscard && !confirmDiscardIfDirty())
        {
            status.setText("New journal entry cancelled; unsaved changes remain.");
            return;
        }
        loading = true;
        try
        {
            editTransactionId = null;
            createRequestId = UUID.randomUUID();
            editorGeneration++;
            entryDate.setValue(ActivePeriodContext.get() == null ? LocalDate.now() : ActivePeriodContext.get());
            memoArea.clear();
            transferOrCheckReference.clear();
            informationStatementDate.setValue(null);
            informationIncomingDate.setValue(null);
            payeeBox.setValue(null);
            bankAccountBox.setValue(null);
            lineTable.getItems().clear();
            addEditorLine(null);
            addEditorLine(null);
            clearSupplementalRows();
            editorMode.setText("New journal entry");
            transactionIdentity.setText("Unsaved");
            transactionStatus.setText("ENTERED after save");
            validationMessage.setText("Enter at least two meaningful, balanced lines.");
            journalTable.getSelectionModel().clearSelection();
        }
        finally
        {
            loading = false;
        }
        dirty = false;
        recalculateTotals();
        updateActionState();
        status.setText("New journal entry ready.");
        if (confirmDiscard)
        {
            workPanes.getSelectionModel().select(ENTRY_PANE);
        }
    }

    private void editSelectedTransaction()
    {
        JournalTransactionRow selected = journalTable.getSelectionModel().getSelectedItem();
        if (selected == null)
        {
            status.setText("Select a journal transaction before editing.");
            return;
        }
        loadTransactionIntoEditor(selected.transactionId(), true);
    }

    private void loadTransactionIntoEditor(long transactionId, boolean confirmDiscard)
    {
        if (saveInProgress)
        {
            status.setText(saveUnavailableReason());
            return;
        }
        if (confirmDiscard && !confirmDiscardIfDirty())
        {
            return;
        }
        closeInspection();
        long generation = ++editorGeneration;
        status.setText("Loading transaction #" + transactionId + "...");
        workPanes.getSelectionModel().select(ENTRY_PANE);
        UiAsync.run("journal-workspace-edit-" + transactionId,
                () -> UiServiceRegistry.transactionEntry().load(transactionId),
                view -> {
                    if (generation != editorGeneration || saveInProgress)
                    {
                        return;
                    }
                    applyTransactionView(view);
                    centerJournalSelection(view.id());
                    status.setText("Loaded transaction #" + view.id() + " for editing.");
                },
                ex -> status.setText("Could not load transaction #" + transactionId + ": " + UiErrors.safeMessage(ex)));
    }

    private void inspect(long transactionId)
    {
        var scope = CoaJsonReviewPane.Scope.current();
        var service = UiServiceRegistry.transactionEntry();
        var format = CompanyUiFormat.activeCompany();
        var inspection = new JournalEntryInspection(transactionId, this::closeInspection,
                () -> loadTransactionIntoEditor(transactionId, true));
        inspectedId = transactionId;
        root.setCenter(inspection);
        capabilitiesChanged.run();
        UiAsync.run("journal-inspection", () -> service.load(transactionId), view -> {
            if (root.getCenter() == inspection && scope.currentScope()) inspection.display(view, format);
        }, failure -> {
            if (root.getCenter() == inspection && scope.currentScope()) inspection.showError(failure);
        });
    }

    private void closeInspection()
    {
        if (inspectedId == null) return;
        inspectedId = null;
        root.setCenter(journal);
        capabilitiesChanged.run();
    }

    private void applyTransactionView(TransactionView view)
    {
        loading = true;
        try
        {
            editTransactionId = view.id();
            createRequestId = null;
            entryDate.setValue(view.date());
            memoArea.setText(safe(view.memo()));
            transferOrCheckReference.setText(safe(view.information().transferOrCheckReference()));
            informationStatementDate.setValue(view.information().statementDate());
            informationIncomingDate.setValue(view.information().incomingDate());
            payeeBox.setValue(option(view.payeeId(), "", view.payeeName()));
            bankAccountBox.setValue(option(view.bankAccountId(), "", view.bankAccountName()));
            lineTable.getItems().setAll(view.lines().stream().map(this::editorLineFromView).toList());
            while (lineTable.getItems().size() < 2)
            {
                addEditorLine(null);
            }
            applySupplementalViews(view.supplementalLines());
            editorMode.setText("Edit journal entry");
            transactionIdentity.setText("Txn #" + view.id());
            transactionStatus.setText(view.status());
            validationMessage.setText("Loaded from H2. Save updates this transaction by stable ID when policy allows.");
            resolveLoadedOptions();
        }
        finally
        {
            loading = false;
        }
        dirty = false;
        recalculateTotals();
        updateActionState();
    }

    private EditorLine editorLineFromView(TransactionView.Line line)
    {
        EditorLine row = new EditorLine();
        row.setAccount(option(line.accountId(), line.accountCode(), line.accountName()));
        row.setFund(option(line.fundId(), line.fundCode(), line.fundName()));
        row.setBudget(option(line.budgetCategoryId(), "", ""));
        row.setActivity(option(line.activityId(), line.activityCode(), line.activityName()));
        row.setMerchant(option(line.merchantId(), "", line.merchantName()));
        row.setDebit(line.debit().signum() == 0 ? "" : line.debit().toPlainString());
        row.setCredit(line.credit().signum() == 0 ? "" : line.credit().toPlainString());
        row.setNmr(line.nmr());
        row.expenseFunction.set(line.expenseFunction() == null ? "" : line.expenseFunction().name());
        row.setNotes(safe(line.notes()));
        if (line.payment() != null)
        {
            row.paymentReview = line.payment();
            row.paymentMethod.set(line.payment().method().name());
            row.paymentReference.set(safe(line.payment().reference()));
            row.paymentIssued.set(paymentDateText(line.payment().issuedOn() == null ? "" : line.payment().issuedOn().toString()));
            row.paymentDelivered.set(paymentDateText(line.payment().deliveredOn() == null ? "" : line.payment().deliveredOn().toString()));
        }
        row.setBankState(line.clearedDisplay());
        row.setClearedOn(line.bankClearedOn() == null ? "" : line.bankClearedOn().toString());
        row.setReconciliationSessionId(line.reconciliationSessionId());
        attachLineListeners(row);
        return row;
    }

    private void openSelectedLineReconciliation()
    {
        EditorLine selected = lineTable.getSelectionModel().getSelectedItem();
        if (selected == null || selected.getReconciliationSessionId() == null)
        {
            status.setText("Select a persisted bank line with a durable reconciliation match.");
            return;
        }
        long sessionId = selected.getReconciliationSessionId();
        DrillThroughCoordinator.openPanelWithContext(
                AppPanelId.RECONCILIATION_RUNS,
                BankImportNavigationContext.forReconciliationSession(sessionId));
        status.setText("Opening reconciliation session #" + sessionId + ".");
    }

    private void saveCurrentEntry()
    {
        if (saveInProgress)
        {
            status.setText(saveUnavailableReason());
            return;
        }
        TransactionCommand command;
        try
        {
            command = buildCommand();
        }
        catch (IllegalArgumentException ex)
        {
            showEntryError(ex);
            publishSaveResult(false, "Save blocked: " + ex.getMessage());
            return;
        }

        TransactionValidationResult result = commandValidator.validate(command);
        if (!result.valid())
        {
            String message = String.join(" ", result.errors());
            validationMessage.setText(message);
            showBalanceRemedy(command);
            workPanes.getSelectionModel().select(ENTRY_PANE);
            publishSaveResult(false, "Save blocked: " + message);
            return;
        }

        var operationScope = CoaJsonReviewPane.Scope.current();
        TransactionEntryService service = UiServiceRegistry.transactionEntry();
        Long targetId = editTransactionId;
        UUID requestId = createRequestId;
        ++editorGeneration;
        setSaveInProgress(true);
        publishSaveResult(true, targetId == null ? "Saving new journal entry..." : "Updating transaction #" + targetId + "...");
        UiAsync.run("journal-workspace-save",
                () -> targetId == null ? service.enterJournalDraft(command, requestId) : service.update(targetId, command),
                view -> {
                    try
                    {
                        applyTransactionView(view);
                        requestedTransactionId = view.id();
                        reloadJournal();
                        publishSaveResult(true, (targetId == null ? "Saved new transaction #" : "Updated transaction #")
                                + view.id() + " with " + view.lines().size() + " accounting line(s) and "
                                + view.supplementalLines().size() + " supplemental detail row(s).");
                    }
                    catch (RuntimeException ex)
                    {
                        String message = "Saved transaction #" + view.id() + ", but the editor could not refresh: "
                                + UiErrors.safeMessage(ex) + ". Reload the saved transaction from Journal.";
                        validationMessage.setText(message);
                        publishSaveResult(true, message);
                    }
                    finally
                    {
                        setSaveInProgress(false);
                    }
                },
                ex -> {
                    try
                    {
                        String message = "Save failed: " + UiErrors.safeMessage(ex);
                        validationMessage.setText(message);
                        publishSaveResult(false, message);
                        PeriodCloseNavigation.showFailure(closedRangeLink, ex, operationScope.database());
                        BankImportNavigationContext.offerProtection(entryReconciliationRepair, ex, operationScope);
                        if (entryReconciliationRepair.isVisible()) workPanes.getSelectionModel().select(ENTRY_PANE);
                        ErrorAction.mark(status, true);
                        ErrorAction.mark(validationMessage, true);
                    }
                    finally
                    {
                        setSaveInProgress(false);
                    }
                });
    }

    private void publishSaveResult(boolean handled, String message)
    {
        status.setText(message);
        commandResults.accept(new RunCommandResult(handled, message));
    }

    @Override
    public void setCommandResultListener(java.util.function.Consumer<RunCommandResult> listener)
    {
        commandResults = Objects.requireNonNull(listener, "listener");
    }

    private void setSaveInProgress(boolean saving)
    {
        saveInProgress = saving;
        updateActionState();
        capabilitiesChanged.run();
    }

    private static final class EntryLineException extends IllegalArgumentException
    {
        private final int row;
        private final String column;

        private EntryLineException(int row, String column, String message)
        {
            super(message);
            this.row = row;
            this.column = column;
        }
    }

    private void showEntryError(IllegalArgumentException failure)
    {
        validationMessage.setText(failure.getMessage());
        ErrorAction.mark(validationMessage, true);
        workPanes.getSelectionModel().select(ENTRY_PANE);
        if (failure instanceof EntryLineException line)
        {
            invalidLine = lineTable.getItems().get(line.row);
            invalidColumn = line.column;
            Wizard.show(goToInvalidLine, true);
        }
    }

    private void showBalanceRemedy(TransactionCommand command)
    {
        BigDecimal difference = command.lines().stream().map(line -> line.debit().subtract(line.credit()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (difference.signum() == 0 || lineTable.getItems().isEmpty()) return;
        invalidLine = lineTable.getItems().stream().filter(EditorLine::hasAnyInput).findFirst().orElse(null);
        invalidColumn = "debit";
        Wizard.show(goToInvalidLine, true);
    }

    private TransactionCommand buildCommand()
    {
        if (entryDate.getValue() == null)
        {
            entryDate.pseudoClassStateChanged(ErrorAction.INVALID_FIELD, true);
            throw new IllegalArgumentException("Transaction date is required.");
        }
        List<TransactionLineCommand> lineCommands = new ArrayList<>();
        int rowNumber = 0;
        for (EditorLine row : lineTable.getItems())
        {
            rowNumber++;
            if (!row.hasAnyInput())
            {
                continue;
            }
            if (row.getAccount() == null || row.getAccount().id() == null)
            {
                throw new EntryLineException(rowNumber - 1, "account", "Entry line " + rowNumber + " requires an account.");
            }
            if (row.getFund() == null || row.getFund().id() == null)
            {
                throw new EntryLineException(rowNumber - 1, "fund", "Entry line " + rowNumber + " requires a fund.");
            }
            BigDecimal debit = parseMoney(row.getDebit());
            BigDecimal credit = parseMoney(row.getCredit());
            if (debit == null || credit == null)
            {
                throw new EntryLineException(rowNumber - 1, "debit", "Entry line " + rowNumber + " contains an invalid amount.");
            }
            if (debit.stripTrailingZeros().scale() > 2 || credit.stripTrailingZeros().scale() > 2
                    || (long) debit.precision() - debit.scale() > 15 || (long) credit.precision() - credit.scale() > 15)
            {
                String key = debit.stripTrailingZeros().scale() > 2 || (long) debit.precision() - debit.scale() > 15
                        ? "debit" : "credit";
                throw new EntryLineException(rowNumber - 1, key,
                        "Entry line " + rowNumber + " amounts must have at most 15 integer digits and two decimal places.");
            }
            if (debit.signum() < 0 || credit.signum() < 0 || (debit.signum() > 0 && credit.signum() > 0))
            {
                throw new EntryLineException(rowNumber - 1, "debit", "Entry line " + rowNumber + " must contain one non-negative debit or credit amount, not both.");
            }
            if (debit.signum() == 0 && credit.signum() == 0)
            {
                throw new EntryLineException(rowNumber - 1, "debit", "Entry line " + rowNumber + " has no accounting amount.");
            }
            lineCommands.add(new TransactionLineCommand(
                    row.getAccount().id(),
                    row.getFund().id(),
                    id(row.getBudget()),
                    id(row.getActivity()),
                    id(row.getMerchant()),
                    debit,
                    credit,
                    row.isNmr(),
                    blankToNull(row.getNotes()), row.payment(),
                    org.nonprofitbookkeeping.model.ExpenseFunction.fromCode(row.expenseFunction.get())));
        }
        List<TransactionSupplementalLineCommand> supplemental = supplementalCommands();
        return new TransactionCommand(
                entryDate.getValue(),
                id(payeeBox.getValue()),
                blankToNull(memoArea.getText()),
                id(bankAccountBox.getValue()),
                lineCommands,
                supplemental,
                new org.nonprofitbookkeeping.model.TransactionInformation(transferOrCheckReference.getText(),
                        informationDate(informationStatementDate), informationDate(informationIncomingDate)));
    }

    private static LocalDate informationDate(DatePicker picker)
    {
        try
        {
            return picker.getConverter().fromString(picker.getEditor().getText());
        }
        catch (RuntimeException ex)
        {
            throw new IllegalArgumentException("Enter a valid informational date or leave it blank.", ex);
        }
    }

    private List<TransactionSupplementalLineCommand> supplementalCommands()
    {
        List<TransactionSupplementalLineCommand> commands = new ArrayList<>();
        for (SupplementalKind kind : SupplementalKind.values())
        {
            CheckBox enabled = supplementalSelections.get(kind);
            if (enabled == null || !enabled.isSelected())
            {
                continue;
            }
            TableView<SupplementalRow> table = supplementalTables.get(kind);
            int rowNumber = 0;
            for (SupplementalRow row : table.getItems())
            {
                rowNumber++;
                if (!row.hasAnyInput())
                {
                    continue;
                }
                if (row.getDescription().isBlank())
                {
                    throw new IllegalArgumentException(kind.tabTitle() + " detail row " + rowNumber + " requires a description.");
                }
                BigDecimal amount = parseMoney(row.getAmount());
                if (amount == null || amount.signum() < 0)
                {
                    throw new IllegalArgumentException(kind.tabTitle() + " detail row " + rowNumber + " requires a non-negative amount.");
                }
                LocalDate dueDate = parseDate(row.getDueDate(), kind.tabTitle(), rowNumber, "due date");
                LocalDate startDate = parseDate(row.getStartDate(), kind.tabTitle(), rowNumber, "start date");
                LocalDate endDate = parseDate(row.getEndDate(), kind.tabTitle(), rowNumber, "end date");
                if ((startDate == null) != (endDate == null))
                {
                    throw new IllegalArgumentException(kind.tabTitle() + " detail row " + rowNumber + " requires both start and end dates or neither.");
                }
                if (startDate != null && startDate.isAfter(endDate))
                {
                    throw new IllegalArgumentException(kind.tabTitle() + " detail row " + rowNumber + " start date must be on or before end date.");
                }
                UUID itemId = null;
                String itemEffect = blankToNull(row.getItemEffect());
                Integer transactionLineIndex = null;
                boolean lifecycleInput = !row.getItemId().isBlank() || itemEffect != null
                        || !row.getTransactionLine().isBlank();
                if (lifecycleInput)
                {
                    if (row.getItemId().isBlank() || itemEffect == null || row.getTransactionLine().isBlank())
                    {
                        throw new IllegalArgumentException(kind.tabTitle() + " detail row " + rowNumber
                                + " requires Item ID, Effect, and Ledger Line together.");
                    }
                    try
                    {
                        itemId = UUID.fromString(row.getItemId().trim());
                    }
                    catch (IllegalArgumentException ex)
                    {
                        throw new IllegalArgumentException(kind.tabTitle() + " detail row " + rowNumber
                                + " has an invalid Item ID UUID.");
                    }
                    itemEffect = itemEffect.trim().toUpperCase(Locale.ROOT);
                    if (!itemEffect.equals("INCREASE") && !itemEffect.equals("DECREASE"))
                    {
                        throw new IllegalArgumentException(kind.tabTitle() + " detail row " + rowNumber
                                + " Effect must be INCREASE or DECREASE.");
                    }
                    try
                    {
                        int lineNumber = Integer.parseInt(row.getTransactionLine().trim());
                        if (lineNumber < 1)
                        {
                            throw new NumberFormatException();
                        }
                        transactionLineIndex = lineNumber - 1;
                    }
                    catch (NumberFormatException ex)
                    {
                        throw new IllegalArgumentException(kind.tabTitle() + " detail row " + rowNumber
                                + " Ledger Line must be a positive 1-based line number.");
                    }
                }
                commands.add(new TransactionSupplementalLineCommand(
                        kind.name(),
                        blankToNull(row.getEntryRef()),
                        blankToNull(row.getCounterparty()),
                        row.getDescription().trim(),
                        blankToNull(row.getReference()),
                        amount,
                        dueDate,
                        startDate,
                        endDate,
                        blankToNull(row.getNotes()),
                        null, itemId, itemEffect, transactionLineIndex, id(row.nmrRecipient.get()), blankToNull(row.nmrMovement.get()), blankToNull(row.nmrEvidence.get()), merchantSettlement(row)));
            }
        }
        return commands;
    }

    private static org.nonprofitbookkeeping.service.MerchantSettlementCommand merchantSettlement(SupplementalRow row)
    {
        if (!row.hasMerchantInput())
        {
            return null;
        }
        List<org.nonprofitbookkeeping.service.MerchantSettlementCommand.Component> components = new ArrayList<>();
        merchantComponents(components, "PAYOUT", row.merchantPayoutLines.get());
        merchantComponents(components, "FEE", row.merchantFeeLines.get());
        merchantComponents(components, "NMR_DISCHARGE", row.merchantNmrLines.get());
        BigDecimal observed = row.merchantWithheld.get().isBlank() ? null : parseMoney(row.merchantWithheld.get());
        if (!row.merchantWithheld.get().isBlank() && observed == null)
        {
            throw new IllegalArgumentException("Observed withholding requires a valid amount or blank for unknown.");
        }
        return new org.nonprofitbookkeeping.service.MerchantSettlementCommand(blankToNull(row.merchantRole.get()), observed,
                blankToNull(row.merchantEvidence.get()), components);
    }

    private static void merchantComponents(List<org.nonprofitbookkeeping.service.MerchantSettlementCommand.Component> components, String kind, String text)
    {
        if (text.isBlank())
        {
            return;
        }
        for (String token : text.split(",", -1))
        {
            try
            {
                int number = Integer.parseInt(token.trim());
                if (number < 1)
                {
                    throw new NumberFormatException();
                }
                components.add(new org.nonprofitbookkeeping.service.MerchantSettlementCommand.Component(kind, number - 1));
            }
            catch (NumberFormatException ex)
            {
                throw new IllegalArgumentException("Merchant component lines must be comma-separated positive 1-based line numbers.");
            }
        }
    }

    private static String paymentDateText(String value)
    {
        if (value == null || value.isBlank())
        {
            return "";
        }
        CompanyUiFormat format = CompanyUiFormat.activeCompany();
        return format.formatDate(format.parseDate(value));
    }

    private LocalDate parseDate(String value, String kind, int row, String field)
    {
        if (value == null || value.isBlank())
        {
            return null;
        }
        try
        {
            return LocalDate.parse(value.trim());
        }
        catch (RuntimeException ex)
        {
            throw new IllegalArgumentException(kind + " detail row " + row + " has an invalid " + field + "; use YYYY-MM-DD.");
        }
    }

    private void deleteOrReverseCurrentTransaction()
    {
        if (saveInProgress)
        {
            status.setText(saveUnavailableReason());
            return;
        }
        Long targetId = editTransactionId != null ? editTransactionId : selectedTransactionId();
        if (targetId == null)
        {
            status.setText("Select or load a saved transaction before deleting or reversing.");
            return;
        }
        var operationScope = CoaJsonReviewPane.Scope.current();
        CorrectionMethod method = MainWindow.sharedSessionState().preferences().correctionMethod();
        if (method == CorrectionMethod.DIRECT_EDIT)
        {
            boolean confirmationRequired = MainWindow.sharedSessionState()
                    .preferences()
                    .confirmEnteredTransactionDeletion();
            if (confirmationRequired && !confirm("Delete transaction #" + targetId + "?",
                    "This removes the entered transaction after period and reconciliation checks and writes an audit snapshot."))
            {
                status.setText("Delete cancelled for transaction #" + targetId + ".");
                return;
            }
            UiAsync.run("journal-workspace-delete-" + targetId,
                    () -> {
                        UiServiceRegistry.transactionCorrection().delete(
                                targetId,
                                DesktopActorIdentity.current(),
                                "Deleted from unified Journal workspace");
                        return targetId;
                    },
                    deletedId -> {
                        startNew(false);
                        reloadJournal();
                        status.setText("Deleted transaction #" + deletedId + ".");
                    },
                    ex -> { status.setText("Delete failed for transaction #" + targetId + ": " + UiErrors.safeMessage(ex));
                        PeriodCloseNavigation.showFailure(closedRangeLink, ex, operationScope.database());
                        BankImportNavigationContext.offerProtection(reconciliationRepair, ex, operationScope);
                        ErrorAction.mark(status, true); });
        }
        else
        {
            if (!confirm("Reverse transaction #" + targetId + " instead of deleting?",
                    "Current correction settings require a reversing entry. The reversal date will use the active period date."))
            {
                status.setText("Reversal cancelled for transaction #" + targetId + ".");
                return;
            }
            UiAsync.run("journal-workspace-reverse-" + targetId,
                    () -> UiServiceRegistry.transactionCorrection().reverse(
                            targetId,
                            ActivePeriodContext.get(),
                            DesktopActorIdentity.current(),
                            "Reversed from unified Journal workspace",
                            false),
                    result -> {
                        startNew(false);
                        requestedTransactionId = result.reversalTransactionId();
                        reloadJournal();
                        status.setText("Created reversing transaction #" + result.reversalTransactionId()
                                + " for original transaction #" + targetId + ".");
                    },
                    ex -> { status.setText("Reversal failed for transaction #" + targetId + ": " + UiErrors.safeMessage(ex));
                        PeriodCloseNavigation.showFailure(closedRangeLink, ex, operationScope.database());
                        BankImportNavigationContext.offerProtection(reconciliationRepair, ex, operationScope);
                        ErrorAction.mark(status, true); });
        }
    }

    private boolean confirm(String header, String content)
    {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, content, ButtonType.OK, ButtonType.CANCEL);
        alert.setTitle("Confirm Journal action");
        alert.setHeaderText(header);
        return alert.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }

    private boolean confirmDiscardIfDirty()
    {
        if (!dirty)
        {
            return true;
        }
        return confirm("Discard unsaved journal-entry changes?",
                "The current editor contains unsaved changes. Continue only if those changes should be discarded.");
    }

    private void addEditorLine(EditorLine source)
    {
        EditorLine row = source == null ? new EditorLine() : source.copy();
        attachLineListeners(row);
        lineTable.getItems().add(row);
        lineTable.getSelectionModel().select(row);
        lineTable.scrollTo(row);
        if (!loading)
        {
            markDirty();
        }
        recalculateTotals();
        updateActionState();
    }

    private void attachLineListeners(EditorLine row)
    {
        row.fundProperty().addListener((obs, oldValue, newValue) -> markDirty());
        row.activityProperty().addListener((obs, oldValue, newValue) -> markDirty());
        row.merchantProperty().addListener((obs, oldValue, newValue) -> markDirty());
        row.paymentMethod.addListener((obs, oldValue, newValue) -> markDirty());
        row.paymentReference.addListener((obs, oldValue, newValue) -> markDirty());
        row.paymentIssued.addListener((obs, oldValue, newValue) -> markDirty());
        row.paymentDelivered.addListener((obs, oldValue, newValue) -> markDirty());
        row.expenseFunction.addListener((obs, oldValue, newValue) -> markDirty());
        row.nmrProperty().addListener((obs, oldValue, newValue) -> markDirty());
    }

    private void duplicateSelectedLine()
    {
        EditorLine selected = lineTable.getSelectionModel().getSelectedItem();
        if (selected == null)
        {
            status.setText("Select an entry line before duplicating it.");
            return;
        }
        int index = lineTable.getSelectionModel().getSelectedIndex() + 1;
        EditorLine copy = selected.copy();
        attachLineListeners(copy);
        lineTable.getItems().add(index, copy);
        lineTable.getSelectionModel().select(copy);
        markDirty();
        recalculateTotals();
    }

    private void removeSelectedLine()
    {
        EditorLine selected = lineTable.getSelectionModel().getSelectedItem();
        if (selected == null)
        {
            return;
        }
        if (lineTable.getItems().size() <= 2)
        {
            status.setText("At least two entry-line rows must remain available.");
            return;
        }
        lineTable.getItems().remove(selected);
        markDirty();
        recalculateTotals();
        updateActionState();
    }

    private void applyExistingSupplementalItem(SupplementalKind kind)
    {
        LocalDate asOf = entryDate.getValue() == null ? LocalDate.now() : entryDate.getValue();
        SupplementalOpenItemQueryService.Kind queryKind =
                SupplementalOpenItemQueryService.Kind.valueOf(kind.name());
        status.setText("Loading open " + kind.tabTitle().toLowerCase(Locale.ROOT) + " items...");
        UiAsync.run("journal-workspace-open-items-" + queryKind.name().toLowerCase(Locale.ROOT),
                () -> UiServiceRegistry.supplementalOpenItems().query(queryKind, asOf),
                projection -> showExistingSupplementalItemChoice(kind, asOf, projection),
                ex -> status.setText("Open items unavailable: " + UiErrors.safeMessage(ex)));
    }

    private void showExistingSupplementalItemChoice(
            SupplementalKind kind,
            LocalDate asOf,
            SupplementalOpenItemQueryService.Result projection)
    {
        List<OpenItemChoice> choices = projection.authoritativeRows().stream()
                .filter(row -> row.openBalance().signum() > 0)
                .map(row -> new OpenItemChoice(
                        row.itemId(),
                        (row.entryRef() == null || row.entryRef().isBlank() ? row.itemId().toString() : row.entryRef())
                                + " — " + row.description() + " — open " + companyMoney(row.openBalance()),
                        row))
                .toList();
        if (choices.isEmpty())
        {
            status.setText("No open " + kind.tabTitle().toLowerCase(Locale.ROOT) + " items are available as of " + asOf + ".");
            return;
        }
        ChoiceDialog<OpenItemChoice> dialog = new ChoiceDialog<>(choices.get(0), choices);
        dialog.setTitle("Apply Existing " + kind.tabTitle());
        dialog.setHeaderText("Select the open item this transaction reduces or recognizes.");
        dialog.setContentText("Open item:");
        dialog.showAndWait().ifPresent(choice -> {
            SupplementalRow row = new SupplementalRow();
            row.setItemId(choice.itemId().toString());
            row.setItemEffect("DECREASE");
            row.setEntryRef(choice.row().entryRef());
            row.setCounterparty(choice.row().counterparty());
            if (choice.row().nmr() != null)
            {
                row.nmrRecipient.set(option(choice.row().nmr().recipientId(), "", choice.row().nmr().recipientName()));
            }
            row.setDescription(choice.row().description());
            row.setReference(choice.row().reference());
            row.setAmount(normalizeMoney(choice.row().openBalance().toPlainString()));
            if (lineTable.getItems().size() == 1)
            {
                row.setTransactionLine("1");
            }
            supplementalTables.get(kind).getItems().add(row);
            supplementalSelections.get(kind).setSelected(true);
            supplementalTabs.getSelectionModel().select(supplementalTabIndex.get(kind));
            markDirty();
            status.setText("Applied open item " + choice.itemId() + "; select the reducing ledger line before saving.");
        });
    }

    private String companyMoney(BigDecimal amount)
    {
        return CompanyUiFormat.activeCompany().formatMoney(amount);
    }

    private record OpenItemChoice(
            UUID itemId,
            String label,
            SupplementalOpenItemQueryService.Row row)
    {
        @Override
        public String toString()
        {
            return label;
        }
    }

    private void addSupplementalRow(SupplementalKind kind)
    {
        CheckBox selection = supplementalSelections.get(kind);
        if (selection != null)
        {
            selection.setSelected(true);
        }
        updateSupplementalAvailability();
        TableView<SupplementalRow> table = supplementalTables.get(kind);
        SupplementalRow row = new SupplementalRow();
        row.setItemId(UUID.randomUUID().toString());
        row.setItemEffect("INCREASE");
        if (lineTable.getItems().size() == 1)
        {
            row.setTransactionLine("1");
        }
        table.getItems().add(row);
        table.getSelectionModel().select(row);
        table.scrollTo(row);
        markDirty();
    }

    private void clearSupplementalRows()
    {
        for (TableView<SupplementalRow> table : supplementalTables.values())
        {
            table.getItems().clear();
        }
        for (CheckBox checkBox : supplementalSelections.values())
        {
            checkBox.setSelected(false);
        }
        updateSupplementalAvailability();
    }

    private void applySupplementalViews(List<TransactionSupplementalLineView> views)
    {
        clearSupplementalRows();
        for (TransactionSupplementalLineView view : views)
        {
            SupplementalKind kind = SupplementalKind.from(view.kind());
            if (kind == null)
            {
                continue;
            }
            supplementalSelections.get(kind).setSelected(true);
            supplementalTables.get(kind).getItems().add(SupplementalRow.from(view));
        }
        updateSupplementalAvailability();
    }

    private void updateSupplementalAvailability()
    {
        for (SupplementalKind kind : SupplementalKind.values())
        {
            CheckBox selection = supplementalSelections.get(kind);
            Tab tab = supplementalTabIndex.get(kind);
            if (selection != null && tab != null)
            {
                tab.setDisable(!selection.isSelected());
            }
        }
    }

    private void recalculateTotals()
    {
        BigDecimal debit = BigDecimal.ZERO;
        BigDecimal credit = BigDecimal.ZERO;
        for (EditorLine row : lineTable.getItems())
        {
            BigDecimal rowDebit = parseMoney(row.getDebit());
            BigDecimal rowCredit = parseMoney(row.getCredit());
            if (rowDebit != null)
            {
                debit = debit.add(rowDebit);
            }
            if (rowCredit != null)
            {
                credit = credit.add(rowCredit);
            }
        }
        BigDecimal difference = debit.subtract(credit);
        debitTotal.setText(money(debit));
        creditTotal.setText(money(credit));
        differenceTotal.setText(money(difference.abs()));
        if (debit.signum() > 0 && difference.compareTo(BigDecimal.ZERO) == 0)
        {
            balanceStatus.setText("Balanced");
            validationMessage.setText("Transaction is balanced and ready for validation.");
        }
        else
        {
            balanceStatus.setText("Needs attention");
            validationMessage.setText("Transaction is not balanced.");
        }
    }

    private void markDirty()
    {
        if (!loading)
        {
            dirty = true;
        }
    }

    private void updateActionState()
    {
        saveButton.setDisable(saveInProgress);
        newButton.setDisable(saveInProgress);
        workPanes.getTabs().subList(ENTRY_PANE, workPanes.getTabs().size())
                .forEach(tab -> tab.getContent().setDisable(saveInProgress));
        editButton.setDisable(saveInProgress || journalTable.getSelectionModel().getSelectedItem() == null);
        deleteButton.setDisable(saveInProgress || (editTransactionId == null && journalTable.getSelectionModel().getSelectedItem() == null));
        removeLineButton.setDisable(lineTable.getSelectionModel().getSelectedItem() == null || lineTable.getItems().size() <= 2);
        EditorLine selectedLine = lineTable.getSelectionModel().getSelectedItem();
        drillReconciliationButton.setDisable(
                selectedLine == null || selectedLine.getReconciliationSessionId() == null);
        deleteButton.setText(deleteActionLabel());
    }

    private String deleteActionLabel()
    {
        return MainWindow.sharedSessionState().preferences().correctionMethod() == CorrectionMethod.DIRECT_EDIT
                ? "Delete"
                : "Reverse";
    }

    private Long selectedTransactionId()
    {
        JournalTransactionRow selected = journalTable.getSelectionModel().getSelectedItem();
        return selected == null ? null : selected.transactionId();
    }

    private void validateCurrentEntry()
    {
        try
        {
            TransactionCommand command = buildCommand();
            TransactionValidationResult result = commandValidator.validate(command);
            if (result.valid())
            {
                validationMessage.setText("Validation accepted: transaction is balanced and ready to save.");
                status.setText("Validation accepted.");
            }
            else
            {
                String message = String.join(" ", result.errors());
                validationMessage.setText(message);
                showBalanceRemedy(command);
                status.setText("Validation blocked: " + message);
            }
        }
        catch (IllegalArgumentException ex)
        {
            showEntryError(ex);
            status.setText("Validation blocked: " + ex.getMessage());
        }
    }

    @Override
    public String title()
    {
        return "Journal";
    }

    @Override
    public Node root()
    {
        return root;
    }

    @Override
    public java.util.Optional<ApplicationPermission> requiredPermission(AppCommand command)
    {
        return switch (command)
        {
            case NEW_ACTIVE, SAVE_ACTIVE -> java.util.Optional.of(ApplicationPermission.BOOKKEEPING_WRITE);
            default -> java.util.Optional.empty();
        };
    }

    @Override
    public java.util.Set<AppCommand> commandCapabilities()
    {
        if (inspectedId != null) return java.util.Set.of();
        if (saveInProgress)
        {
            return AppPanel.capabilities(AppCommand.POST_VALIDATE);
        }
        return AppPanel.capabilities(
                AppCommand.NEW_ACTIVE,
                AppCommand.SAVE_ACTIVE,
                AppCommand.POST_VALIDATE);
    }

    @Override
    public void setCommandCapabilitiesChangedListener(Runnable listener)
    {
        capabilitiesChanged = listener == null ? () -> {} : listener;
    }

    @Override
    public String saveUnavailableReason()
    {
        return saveInProgress ? "Save Entry is already in progress; wait for it to finish." : AppPanel.super.saveUnavailableReason();
    }

    @Override
    public void onNew()
    {
        startNew(true);
    }

    @Override
    public void onSave()
    {
        saveCurrentEntry();
    }

    @Override
    public String commandResultMessage(AppCommand command)
    {
        return status.getText();
    }

    @Override
    public boolean hasUnsavedChanges()
    {
        return dirty;
    }

    @Override
    public void onPanelShown()
    {
        String context = DrillThroughCoordinator.consumeContext(AppPanelId.JOURNAL_PANE);
        Long transactionId = transactionIdFromContext(context);
        if (transactionId != null && context.startsWith(DrillThroughCoordinator.JOURNAL_VIEW_PREFIX))
        {
            inspect(transactionId);
            return;
        }
        if (saveInProgress)
        {
            status.setText(saveUnavailableReason());
            return;
        }
        loadReferenceData();
        if (transactionId != null)
        {
            requestedTransactionId = transactionId;
            loadTransactionIntoEditor(transactionId, true);
        }
        else if (context != null && context.toLowerCase(Locale.ROOT).contains("new"))
        {
            startNew(true);
        }
        reloadJournal();
    }

    @Override
    public RunCommandResult onRunCommand(AppCommand command)
    {
        if (command == AppCommand.POST_VALIDATE)
        {
            validateCurrentEntry();
            return new RunCommandResult(true, validationMessage.getText());
        }
        return new RunCommandResult(false, "Unsupported Journal command: " + command);
    }

    @Override
    public Optional<JournalSelection> activeJournalSelection()
    {
        if (inspectedId != null) return Optional.of(new JournalSelection(inspectedId, "Journal"));
        Long transactionId = selectedTransactionId();
        if (transactionId == null)
        {
            transactionId = editTransactionId;
        }
        return transactionId == null
                ? Optional.empty()
                : Optional.of(new JournalSelection(transactionId, "Journal"));
    }

    static Long transactionIdFromContext(String context)
    {
        if (context == null || context.isBlank())
        {
            return null;
        }
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("Txn #(\\d+)").matcher(context);
        return matcher.find() ? Long.parseLong(matcher.group(1)) : null;
    }

    private static TransactionLineEditorModel.ReferenceData emptyReferenceData()
    {
        return new TransactionLineEditorModel.ReferenceData(List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
    }

    private static TransactionLineEditorModel.Option option(Long id, String code, String name)
    {
        return id == null ? null : TransactionLineEditorModel.option(id, safe(code), safe(name));
    }

    private static Long id(TransactionLineEditorModel.Option option)
    {
        return option == null ? null : option.id();
    }

    private static String safe(String value)
    {
        return value == null ? "" : value;
    }

    private static String blankToNull(String value)
    {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static BigDecimal parseMoney(String value)
    {
        if (value == null || value.isBlank())
        {
            return BigDecimal.ZERO;
        }
        try
        {
            return new BigDecimal(value.trim().replace("$", "").replace(",", ""));
        }
        catch (NumberFormatException ex)
        {
            return null;
        }
    }

    private static String normalizeExactMoney(String value)
    {
        BigDecimal amount = parseMoney(value);
        return amount == null ? safe(value).trim() : amount.toPlainString();
    }

    private static String normalizeMoney(String value)
    {
        BigDecimal amount = parseMoney(value);
        return amount == null
                ? safe(value).trim()
                : amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String money(BigDecimal value)
    {
        BigDecimal amount = value == null ? BigDecimal.ZERO : value;
        return "$" + amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static Label sectionHeading(String text)
    {
        Label label = new Label(text);
        label.getStyleClass().add("section-title");
        return label;
    }

    private static Node labelledValue(String label, Label value)
    {
        return new HBox(5, new Label(label + ":"), value);
    }

    private static void addDetailField(GridPane grid, int row, String label, Node value)
    {
        grid.add(new Label(label), 0, row);
        grid.add(value, 1, row);
        GridPane.setHgrow(value, Priority.ALWAYS);
        if (value instanceof Region region)
        {
            region.setMaxWidth(Double.MAX_VALUE);
        }
    }

    private static ScrollPane scrollable(Node content, boolean fitToWidth)
    {
        ScrollPane pane = new ScrollPane(content);
        pane.setFitToWidth(fitToWidth);
        pane.setFitToHeight(false);
        pane.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        pane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        pane.setPannable(true);
        pane.setMinSize(0, 0);
        return pane;
    }

    private <S> TableColumn<S, String> configuredColumn(String title, String key, double width)
    {
        TableColumn<S, String> column = new TableColumn<>(title);
        configureColumn(column, key, width);
        return column;
    }

    private static void configureColumn(TableColumn<?, ?> column, String key, double width)
    {
        column.setId(key);
        column.setUserData(key);
        column.setPrefWidth(width);
        column.setMinWidth(70);
        column.setSortable(true);
        column.setResizable(true);
        column.setReorderable(true);
    }

    private final class OptionTableCell<T> extends TableCell<T, TransactionLineEditorModel.Option>
    {
        private final Supplier<List<TransactionLineEditorModel.Option>> options;
        private boolean updatingEditor;
        private final ComboBox<TransactionLineEditorModel.Option> editor = new ComboBox<>();

        private OptionTableCell(Supplier<List<TransactionLineEditorModel.Option>> options)
        {
            this.options = options;
            editor.setConverter(new OptionConverter());
            editor.setMaxWidth(Double.MAX_VALUE);
            editor.valueProperty().addListener((obs, oldValue, newValue) -> {
                if (isEditing() && !updatingEditor)
                {
                    commitEdit(newValue);
                }
            });
            editor.focusedProperty().addListener((obs, oldValue, focused) -> {
                if (!focused && isEditing())
                {
                    commitEdit(editor.getValue());
                }
            });
        }

        @Override
        public void startEdit()
        {
            if (!isEditable() || !getTableView().isEditable() || !getTableColumn().isEditable())
            {
                return;
            }
            super.startEdit();
            updatingEditor = true;
            try
            {
                editor.getItems().setAll(options.get());
                if (getItem() != null && !editor.getItems().contains(getItem()))
                {
                    editor.getItems().add(getItem());
                }
                editor.setValue(getItem());
            }
            finally
            {
                updatingEditor = false;
            }
            setText(null);
            setGraphic(editor);
            editor.show();
        }

        @Override
        protected void updateItem(TransactionLineEditorModel.Option item, boolean empty)
        {
            super.updateItem(item, empty);
            if (empty)
            {
                setText(null);
                setGraphic(null);
            }
            else if (isEditing())
            {
                updatingEditor = true;
                editor.setValue(item);
                updatingEditor = false;
                setText(null);
                setGraphic(editor);
            }
            else
            {
                setText(item == null ? "" : item.label());
                setGraphic(null);
            }
        }
    }

    private static String functionLabel(String code)
    {
        var function = org.nonprofitbookkeeping.model.ExpenseFunction.fromCode(code);
        return function == null ? "Unclassified" : function.label();
    }

    private final class ExpenseFunctionTableCell extends TableCell<EditorLine, String>
    {
        private boolean updatingEditor;
        private final ComboBox<String> editor = new ComboBox<>();

        private ExpenseFunctionTableCell()
        {
            setTooltip(new Tooltip("Expense accounts only: choose Events (AR), Administration (OA), Fundraising (FR), or Unclassified."));
            editor.setTooltip(getTooltip());
            editor.setMaxWidth(Double.MAX_VALUE);
            editor.setConverter(new javafx.util.StringConverter<>()
            {
                @Override public String toString(String code)
                {
                    return functionLabel(code);
                }
                @Override public String fromString(String label)
                {
                    throw new UnsupportedOperationException("Select an expense function from the list.");
                }
            });
            editor.valueProperty().addListener((obs, oldValue, newValue) -> {
                if (isEditing() && !updatingEditor)
                {
                    commitEdit(newValue);
                }
            });
            editor.focusedProperty().addListener((obs, oldValue, focused) -> {
                if (!focused && isEditing())
                {
                    commitEdit(editor.getValue());
                }
            });
        }

        @Override
        public void startEdit()
        {
            if (!isEditable() || !getTableView().isEditable() || !getTableColumn().isEditable())
            {
                return;
            }
            super.startEdit();
            updatingEditor = true;
            try
            {
                editor.getItems().setAll("", "AR", "OA", "FR");
                if (getItem() != null && !editor.getItems().contains(getItem()))
                {
                    editor.getItems().add(getItem());
                }
                editor.setValue(getItem());
            }
            finally
            {
                updatingEditor = false;
            }
            setText(null);
            setGraphic(editor);
            editor.show();
        }

        @Override
        protected void updateItem(String item, boolean empty)
        {
            super.updateItem(item, empty);
            if (empty)
            {
                setText(null);
                setGraphic(null);
            }
            else if (isEditing())
            {
                updatingEditor = true;
                editor.setValue(item);
                updatingEditor = false;
                setText(null);
                setGraphic(editor);
            }
            else
            {
                setText(functionLabel(item));
                setGraphic(null);
            }
        }
    }

    private final class PaymentMethodTableCell extends TableCell<EditorLine, String>
    {
        private boolean updatingEditor;
        private final ComboBox<String> editor = new ComboBox<>();

        private PaymentMethodTableCell()
        {
            editor.setMaxWidth(Double.MAX_VALUE);
            editor.valueProperty().addListener((obs, oldValue, newValue) -> {
                if (isEditing() && !updatingEditor)
                {
                    commitEdit(newValue);
                }
            });
            editor.focusedProperty().addListener((obs, oldValue, focused) -> {
                if (!focused && isEditing())
                {
                    commitEdit(editor.getValue());
                }
            });
        }

        @Override
        public void startEdit()
        {
            if (!isEditable() || !getTableView().isEditable() || !getTableColumn().isEditable())
            {
                return;
            }
            super.startEdit();
            updatingEditor = true;
            try
            {
                editor.getItems().setAll("", "CHECK", "EFT", "CARD", "CASH", "OTHER");
                if (getItem() != null && !editor.getItems().contains(getItem()))
                {
                    editor.getItems().add(getItem());
                }
                editor.setValue(getItem());
            }
            finally
            {
                updatingEditor = false;
            }
            setText(null);
            setGraphic(editor);
            editor.show();
        }

        @Override
        protected void updateItem(String item, boolean empty)
        {
            super.updateItem(item, empty);
            if (empty)
            {
                setText(null);
                setGraphic(null);
            }
            else if (isEditing())
            {
                updatingEditor = true;
                editor.setValue(item);
                updatingEditor = false;
                setText(null);
                setGraphic(editor);
            }
            else
            {
                setText(item == null ? "" : item);
                setGraphic(null);
            }
        }
    }

    private final class NmrMovementTableCell extends TableCell<SupplementalRow, String>
    {
        private boolean updatingEditor;
        private final List<String> choices;
        private final ComboBox<String> editor = new ComboBox<>();

        private NmrMovementTableCell()
        {
            this(java.util.Arrays.stream(org.nonprofitbookkeeping.model.NmrMovementKind.values()).map(Enum::name).toList());
        }

        private NmrMovementTableCell(List<String> choices)
        {
            this.choices = List.copyOf(choices);
            editor.setMaxWidth(Double.MAX_VALUE);
            editor.valueProperty().addListener((obs, oldValue, newValue) -> {
                if (isEditing() && !updatingEditor)
                {
                    commitEdit(newValue);
                }
            });
            editor.focusedProperty().addListener((obs, oldValue, focused) -> {
                if (!focused && isEditing())
                {
                    commitEdit(editor.getValue());
                }
            });
        }

        @Override
        public void startEdit()
        {
            if (!isEditable() || !getTableView().isEditable() || !getTableColumn().isEditable())
            {
                return;
            }
            super.startEdit();
            updatingEditor = true;
            try
            {
                editor.getItems().setAll("");
                editor.getItems().addAll(choices);
                if (getItem() != null && !editor.getItems().contains(getItem()))
                {
                    editor.getItems().add(getItem());
                }
                editor.setValue(getItem());
            }
            finally
            {
                updatingEditor = false;
            }
            setText(null);
            setGraphic(editor);
            editor.show();
        }

        @Override
        protected void updateItem(String item, boolean empty)
        {
            super.updateItem(item, empty);
            if (empty)
            {
                setText(null);
                setGraphic(null);
            }
            else if (isEditing())
            {
                updatingEditor = true;
                editor.setValue(item);
                updatingEditor = false;
                setText(null);
                setGraphic(editor);
            }
            else
            {
                setText(item == null ? "" : item);
                setGraphic(null);
            }
        }
    }

    private static final class OptionConverter extends StringConverter<TransactionLineEditorModel.Option>
    {
        @Override
        public String toString(TransactionLineEditorModel.Option option)
        {
            return option == null ? "" : option.label();
        }

        @Override
        public TransactionLineEditorModel.Option fromString(String value)
        {
            return null;
        }
    }

    private static final class FocusCommitTextCell<S> extends TableCell<S, String>
    {
        private TextField editor;

        @Override
        public void startEdit()
        {
            if (!isEditable() || !getTableView().isEditable() || !getTableColumn().isEditable())
            {
                return;
            }
            super.startEdit();
            if (editor == null)
            {
                editor = new TextField();
                editor.setOnAction(event -> commitEditorValue());
                editor.focusedProperty().addListener((obs, oldValue, focused) -> {
                    if (!focused)
                    {
                        commitEditorValue();
                    }
                });
            }
            editor.setText(getItem() == null ? "" : getItem());
            setText(null);
            setGraphic(editor);
            editor.selectAll();
            editor.requestFocus();
        }

        @Override
        protected void updateItem(String item, boolean empty)
        {
            super.updateItem(item, empty);
            if (empty)
            {
                setText(null);
                setGraphic(null);
            }
            else if (isEditing() && editor != null)
            {
                editor.setText(item == null ? "" : item);
                setText(null);
                setGraphic(editor);
            }
            else
            {
                setText(item == null ? "" : item);
                setGraphic(null);
            }
        }

        private void commitEditorValue()
        {
            if (editor == null)
            {
                return;
            }
            String value = editor.getText();
            if (isEditing())
            {
                commitEdit(value);
            }
            else
            {
                TableView<S> table = getTableView();
                TableColumn<S, String> column = getTableColumn();
                if (table == null || column == null || getIndex() < 0 || getIndex() >= table.getItems().size())
                {
                    return;
                }
                CellEditEvent<S, String> event = new CellEditEvent<>(
                        table,
                        new TablePosition<>(table, getIndex(), column),
                        TableColumn.editCommitEvent(),
                        value);
                Event.fireEvent(column, event);
                updateItem(value, false);
            }
        }
    }

    private enum SupplementalKind
    {
        RECEIVABLE("Receivable", "Receivables", true, false),
        PAYABLE("Payable", "Payables", true, false),
        PREPAID_EXPENSE("Prepaid Expense", "Prepaid Expenses", false, true),
        DEFERRED_REVENUE("Deferred Revenue", "Deferred Revenue", false, true),
        OTHER_ASSET("Other Asset", "Other Assets", false, false),
        OTHER_LIABILITY("Other Liability", "Other Liabilities", true, false);

        private final String toggleLabel;
        private final String tabTitle;
        private final boolean dueDate;
        private final boolean dateRange;

        SupplementalKind(String toggleLabel, String tabTitle, boolean dueDate, boolean dateRange)
        {
            this.toggleLabel = toggleLabel;
            this.tabTitle = tabTitle;
            this.dueDate = dueDate;
            this.dateRange = dateRange;
        }

        String toggleLabel()
        {
            return toggleLabel;
        }

        String tabTitle()
        {
            return tabTitle;
        }

        boolean dueDate()
        {
            return dueDate;
        }

        boolean dateRange()
        {
            return dateRange;
        }

        static SupplementalKind from(String value)
        {
            if (value == null)
            {
                return null;
            }
            try
            {
                return valueOf(value);
            }
            catch (IllegalArgumentException ex)
            {
                return null;
            }
        }
    }

    static final class JournalTransactionRow
    {
        private final TransactionView view;
        private final String accounts;
        private final String funds;
        private final String events;
        private final String debits;
        private final String credits;
        private final String details;

        private JournalTransactionRow(TransactionView view)
        {
            this.view = view;
            StringBuilder accountBuilder = new StringBuilder();
            StringBuilder fundBuilder = new StringBuilder();
            StringBuilder eventBuilder = new StringBuilder();
            StringBuilder debitBuilder = new StringBuilder();
            StringBuilder creditBuilder = new StringBuilder();
            StringBuilder detailBuilder = new StringBuilder();
            int lineNumber = 0;
            for (TransactionView.Line line : view.lines())
            {
                lineNumber++;
                append(accountBuilder, (line.credit().signum() > 0 ? "    " : "") + safe(line.accountCode()) + " " + safe(line.accountName()));
                append(fundBuilder, safe(line.fundCode()) + " " + safe(line.fundName()));
                append(eventBuilder, line.activityId() == null ? "No event"
                        : safe(line.activityCode()) + " — " + safe(line.activityName()));
                append(debitBuilder, line.debit().signum() == 0 ? "" : money(line.debit()));
                append(creditBuilder, line.credit().signum() == 0 ? "" : money(line.credit()));
                if (line.payment() != null)
                {
                    append(detailBuilder, "Line " + lineNumber + " bank " + line.accountCode() + ": "
                            + line.payment().method() + " " + safe(line.payment().reference())
                            + " issued " + paymentDateText(line.payment().issuedOn() == null ? "" : line.payment().issuedOn().toString())
                            + " delivered " + paymentDateText(line.payment().deliveredOn() == null ? "" : line.payment().deliveredOn().toString()));
                }
                if (line.notes() != null && !line.notes().isBlank())
                {
                    append(detailBuilder, "Line " + lineNumber + ": " + line.notes());
                }
            }
            if (view.memo() != null && !view.memo().isBlank())
            {
                append(detailBuilder, "Memo: " + view.memo());
            }
            if (view.payeeName() != null && !view.payeeName().isBlank())
            {
                append(detailBuilder, "Payee: " + view.payeeName());
            }
            if (view.bankAccountName() != null && !view.bankAccountName().isBlank())
            {
                append(detailBuilder, "Bank: " + view.bankAccountName());
            }
            accounts = accountBuilder.toString();
            funds = fundBuilder.toString();
            events = eventBuilder.toString();
            debits = debitBuilder.toString();
            credits = creditBuilder.toString();
            details = detailBuilder.length() == 0 ? "" : detailBuilder.toString();
        }

        static JournalTransactionRow from(TransactionView view)
        {
            return new JournalTransactionRow(view);
        }

        Long transactionId()
        {
            return view.id();
        }

        String date()
        {
            return view.date() == null ? "" : view.date().toString();
        }

        String accounts()
        {
            return accounts;
        }

        String funds()
        {
            return funds;
        }

        String events()
        {
            return events;
        }

        String cleared()
        {
            return view.clearedState().displayText();
        }

        String debits()
        {
            return debits;
        }

        String credits()
        {
            return credits;
        }

        String supplemental()
        {
            int count = view.supplementalLines().size();
            return count == 0 ? "" : "Details (" + count + ")";
        }

        String details()
        {
            return details;
        }

        private static void append(StringBuilder builder, String value)
        {
            if (builder.length() > 0)
            {
                builder.append('\n');
            }
            builder.append(value == null ? "" : value.trim());
        }
    }

    static final class EditorLine
    {
        private final ObjectProperty<TransactionLineEditorModel.Option> account = new SimpleObjectProperty<>();
        private final ObjectProperty<TransactionLineEditorModel.Option> fund = new SimpleObjectProperty<>();
        private final ObjectProperty<TransactionLineEditorModel.Option> budget = new SimpleObjectProperty<>();
        private final ObjectProperty<TransactionLineEditorModel.Option> activity = new SimpleObjectProperty<>();
        private final ObjectProperty<TransactionLineEditorModel.Option> merchant = new SimpleObjectProperty<>();
        private final StringProperty debit = new SimpleStringProperty("");
        private final StringProperty credit = new SimpleStringProperty("");
        private final BooleanProperty nmr = new SimpleBooleanProperty(false);
        final StringProperty expenseFunction = new SimpleStringProperty("");
        private final StringProperty notes = new SimpleStringProperty("");
        private org.nonprofitbookkeeping.service.PaymentReference paymentReview;
        final StringProperty paymentMethod = new SimpleStringProperty("");
        final StringProperty paymentReference = new SimpleStringProperty("");
        final StringProperty paymentIssued = new SimpleStringProperty("");
        final StringProperty paymentDelivered = new SimpleStringProperty("");

        org.nonprofitbookkeeping.service.PaymentReference payment()
        {
            if (paymentMethod.get().isBlank() && paymentReference.get().isBlank()
                    && paymentIssued.get().isBlank() && paymentDelivered.get().isBlank())
            {
                return null;
            }
            if (paymentMethod.get().isBlank())
            {
                throw new IllegalArgumentException("Select a payment method for reference/date facts.");
            }
            return new org.nonprofitbookkeeping.service.PaymentReference(
                    org.nonprofitbookkeeping.service.PaymentReference.Method.valueOf(paymentMethod.get()),
                    paymentReference.get(), CompanyUiFormat.activeCompany().parseDate(paymentIssued.get()),
                    CompanyUiFormat.activeCompany().parseDate(paymentDelivered.get()),
                    paymentReview == null ? null : paymentReview.evidenceReference(),
                    paymentReview == null ? null : paymentReview.reviewedOn(),
                    paymentReview == null ? null : paymentReview.reviewNote());
        }

        private final StringProperty bankState = new SimpleStringProperty("");
        private final StringProperty clearedOn = new SimpleStringProperty("");
        private Long reconciliationSessionId;

        ObjectProperty<TransactionLineEditorModel.Option> accountProperty() { return account; }
        ObjectProperty<TransactionLineEditorModel.Option> fundProperty() { return fund; }
        ObjectProperty<TransactionLineEditorModel.Option> budgetProperty() { return budget; }
        ObjectProperty<TransactionLineEditorModel.Option> activityProperty() { return activity; }
        ObjectProperty<TransactionLineEditorModel.Option> merchantProperty() { return merchant; }
        StringProperty debitProperty() { return debit; }
        StringProperty creditProperty() { return credit; }
        BooleanProperty nmrProperty() { return nmr; }
        StringProperty notesProperty() { return notes; }
        StringProperty bankStateProperty() { return bankState; }
        StringProperty clearedOnProperty() { return clearedOn; }

        TransactionLineEditorModel.Option getAccount() { return account.get(); }
        void setAccount(TransactionLineEditorModel.Option value) { account.set(value); }
        TransactionLineEditorModel.Option getFund() { return fund.get(); }
        void setFund(TransactionLineEditorModel.Option value) { fund.set(value); }
        TransactionLineEditorModel.Option getBudget() { return budget.get(); }
        void setBudget(TransactionLineEditorModel.Option value) { budget.set(value); }
        TransactionLineEditorModel.Option getActivity() { return activity.get(); }
        void setActivity(TransactionLineEditorModel.Option value) { activity.set(value); }
        TransactionLineEditorModel.Option getMerchant() { return merchant.get(); }
        void setMerchant(TransactionLineEditorModel.Option value) { merchant.set(value); }
        String getDebit() { return debit.get(); }
        void setDebit(String value) { debit.set(safe(value)); }
        String getCredit() { return credit.get(); }
        void setCredit(String value) { credit.set(safe(value)); }
        boolean isNmr() { return nmr.get(); }
        void setNmr(boolean value) { nmr.set(value); }
        String getNotes() { return notes.get(); }
        void setNotes(String value) { notes.set(safe(value)); }
        void setBankState(String value) { bankState.set(safe(value)); }
        void setClearedOn(String value) { clearedOn.set(safe(value)); }
        Long getReconciliationSessionId() { return reconciliationSessionId; }
        void setReconciliationSessionId(Long value) { reconciliationSessionId = value; }

        boolean hasAnyInput()
        {
            return getAccount() != null || getFund() != null || getBudget() != null || getActivity() != null
                    || getMerchant() != null || parseMoney(getDebit()) != null && parseMoney(getDebit()).signum() != 0
                    || parseMoney(getCredit()) != null && parseMoney(getCredit()).signum() != 0
                    || isNmr() || !expenseFunction.get().isBlank() || !getNotes().isBlank() || !paymentMethod.get().isBlank()
                    || !paymentReference.get().isBlank() || !paymentIssued.get().isBlank() || !paymentDelivered.get().isBlank();
        }

        EditorLine copy()
        {
            EditorLine copy = new EditorLine();
            copy.setAccount(getAccount());
            copy.setFund(getFund());
            copy.setBudget(getBudget());
            copy.setActivity(getActivity());
            copy.setMerchant(getMerchant());
            copy.setDebit(getDebit());
            copy.setCredit(getCredit());
            copy.setNmr(isNmr());
            copy.expenseFunction.set(expenseFunction.get());
            copy.setNotes(getNotes());
            copy.paymentReview = paymentReview;
            copy.paymentMethod.set(paymentMethod.get());
            copy.paymentReference.set(paymentReference.get());
            copy.paymentIssued.set(paymentIssued.get());
            copy.paymentDelivered.set(paymentDelivered.get());
            return copy;
        }
    }

    static final class SupplementalRow
    {
        final ObjectProperty<TransactionLineEditorModel.Option> nmrRecipient = new SimpleObjectProperty<>();
        final StringProperty nmrMovement = new SimpleStringProperty("");
        final StringProperty nmrEvidence = new SimpleStringProperty("");
        final StringProperty merchantRole = new SimpleStringProperty("");
        final StringProperty merchantWithheld = new SimpleStringProperty("");
        final StringProperty merchantEvidence = new SimpleStringProperty("");
        final StringProperty merchantPayoutLines = new SimpleStringProperty("");
        final StringProperty merchantFeeLines = new SimpleStringProperty("");
        final StringProperty merchantNmrLines = new SimpleStringProperty("");
        private final StringProperty itemId = new SimpleStringProperty("");
        private final StringProperty itemEffect = new SimpleStringProperty("");
        private final StringProperty transactionLine = new SimpleStringProperty("");
        private final StringProperty entryRef = new SimpleStringProperty("");
        private final StringProperty counterparty = new SimpleStringProperty("");
        private final StringProperty description = new SimpleStringProperty("");
        private final StringProperty reference = new SimpleStringProperty("");
        private final StringProperty amount = new SimpleStringProperty("0.00");
        private final StringProperty dueDate = new SimpleStringProperty("");
        private final StringProperty startDate = new SimpleStringProperty("");
        private final StringProperty endDate = new SimpleStringProperty("");
        private final StringProperty notes = new SimpleStringProperty("");

        static SupplementalRow from(TransactionSupplementalLineView view)
        {
            SupplementalRow row = new SupplementalRow();
            if (view.merchantSettlement() != null)
            {
                var facts = view.merchantSettlement();
                row.merchantRole.set(facts.role());
                row.setMerchantWithheld(facts.withheldUnconfirmed() == null ? "" : facts.withheldUnconfirmed().toPlainString());
                row.merchantEvidence.set(safe(facts.evidenceReference()));
                for (String kind : List.of("PAYOUT", "FEE", "NMR_DISCHARGE"))
                {
                    String text = facts.components().stream().filter(c -> c.kind().equals(kind))
                            .map(c -> Integer.toString(c.transactionLineIndex() + 1)).collect(java.util.stream.Collectors.joining(", "));
                    (kind.equals("PAYOUT") ? row.merchantPayoutLines : kind.equals("FEE") ? row.merchantFeeLines : row.merchantNmrLines).set(text);
                }
            }
            row.nmrMovement.set(safe(view.nmrMovement()));
            row.nmrEvidence.set(safe(view.nmrEvidenceReference()));
            row.nmrRecipient.set(view.nmrRecipientId() == null ? null : option(view.nmrRecipientId(), "", view.nmrRecipientName()));
            row.setItemId(view.itemId() == null ? "" : view.itemId().toString());
            row.setItemEffect(view.itemEffect());
            row.setTransactionLine(view.transactionLineIndex() == null ? "" : Integer.toString(view.transactionLineIndex() + 1));
            row.setEntryRef(view.entryRef());
            row.setCounterparty(view.counterparty());
            row.setDescription(view.description());
            row.setReference(view.reference());
            row.setAmount(normalizeMoney(view.amount().toPlainString()));
            row.setDueDate(view.dueDate() == null ? "" : view.dueDate().toString());
            row.setStartDate(view.startDate() == null ? "" : view.startDate().toString());
            row.setEndDate(view.endDate() == null ? "" : view.endDate().toString());
            row.setNotes(view.notes());
            return row;
        }

        StringProperty itemIdProperty() { return itemId; }
        StringProperty itemEffectProperty() { return itemEffect; }
        StringProperty transactionLineProperty() { return transactionLine; }
        StringProperty entryRefProperty() { return entryRef; }
        StringProperty counterpartyProperty() { return counterparty; }
        StringProperty descriptionProperty() { return description; }
        StringProperty referenceProperty() { return reference; }
        StringProperty amountProperty() { return amount; }
        StringProperty dueDateProperty() { return dueDate; }
        StringProperty startDateProperty() { return startDate; }
        StringProperty endDateProperty() { return endDate; }
        StringProperty notesProperty() { return notes; }

        String getItemId() { return itemId.get(); }
        void setItemId(String value) { itemId.set(safe(value)); }
        String getItemEffect() { return itemEffect.get(); }
        void setItemEffect(String value) { itemEffect.set(safe(value)); }
        String getTransactionLine() { return transactionLine.get(); }
        void setTransactionLine(String value) { transactionLine.set(safe(value)); }
        String getEntryRef() { return entryRef.get(); }
        void setEntryRef(String value) { entryRef.set(safe(value)); }
        String getCounterparty() { return counterparty.get(); }
        void setCounterparty(String value) { counterparty.set(safe(value)); }
        String getDescription() { return description.get(); }
        void setDescription(String value) { description.set(safe(value)); }
        String getReference() { return reference.get(); }
        void setReference(String value) { reference.set(safe(value)); }
        String getAmount() { return amount.get(); }
        void setAmount(String value) { amount.set(safe(value)); }
        String getDueDate() { return dueDate.get(); }
        void setDueDate(String value) { dueDate.set(safe(value)); }
        String getStartDate() { return startDate.get(); }
        void setStartDate(String value) { startDate.set(safe(value)); }
        String getEndDate() { return endDate.get(); }
        void setEndDate(String value) { endDate.set(safe(value)); }
        String getNotes() { return notes.get(); }
        void setNotes(String value) { notes.set(safe(value)); }

        void setMerchantWithheld(String text)
        {
            BigDecimal value = text == null || text.isBlank() ? null : parseMoney(text);
            merchantWithheld.set(text == null || text.isBlank() ? "" : value == null ? text.trim() : value.toPlainString());
        }

        boolean hasMerchantInput()
        {
            return !merchantRole.get().isBlank() || !merchantWithheld.get().isBlank() || !merchantEvidence.get().isBlank()
                    || !merchantPayoutLines.get().isBlank() || !merchantFeeLines.get().isBlank() || !merchantNmrLines.get().isBlank();
        }

        boolean hasAnyInput()
        {
            BigDecimal parsedAmount = parseMoney(getAmount());
            return hasMerchantInput() || nmrRecipient.get() != null || !nmrMovement.get().isBlank() || !nmrEvidence.get().isBlank() || !getItemId().isBlank() || !getItemEffect().isBlank() || !getTransactionLine().isBlank()
                    || !getEntryRef().isBlank() || !getCounterparty().isBlank() || !getDescription().isBlank()
                    || !getReference().isBlank() || parsedAmount == null || parsedAmount.signum() != 0
                    || !getDueDate().isBlank() || !getStartDate().isBlank() || !getEndDate().isBlank()
                    || !getNotes().isBlank();
        }
    }
}
