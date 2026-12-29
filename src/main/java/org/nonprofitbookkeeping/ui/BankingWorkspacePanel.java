package org.nonprofitbookkeeping.ui;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.layout.GridPane;
import javafx.util.StringConverter;
import org.nonprofitbookkeeping.service.*;
import org.nonprofitbookkeeping.service.BankingWorkspaceQuery.AccountView;
import org.nonprofitbookkeeping.service.BankingWorkspaceQuery.BankItem;
import org.nonprofitbookkeeping.service.BankReconciliationWorkspaceService.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.function.*;

/** Approved account-scoped Banking workflow over canonical journal and reconciliation services. */
public final class BankingWorkspacePanel implements AppPanel
{
    @Override public DetachedMaintenanceWindow detachedWorkspace() { return workspaceWindow; }

    private static final double MATCH_PANE_MIN_WIDTH = 144;
    private static final double MATCH_PANE_MIN_HEIGHT = 128;

    @Override public void openRepairRecord(long id)
    {
        pages.getSelectionModel().select(0);
        workspaceWindow.showWhenMounted();
        reload(id, null);
    }

    private final BorderPane root = new BorderPane();
    private final BorderPane workspaceView = new BorderPane();
    private final DetachedMaintenanceWindow workspaceWindow;
    private final WorkPaneTabs pages = new WorkPaneTabs("bankingWorkspacePages");
    private final ErrorAction completionRemedy = new ErrorAction("bankingCompletionRemedy");
    private final WorkPaneTabs reconciliationPages = new WorkPaneTabs("bankingWorkspaceReconciliationPages");
    private final ComboBox<AccountView> account = new ComboBox<>();
    private final TableView<AccountView> accounts = table("bankingWorkspaceAccounts");
    private final TableView<BankItem> journal = table("bankingWorkspaceJournal");
    private final TableView<BankItem> candidates = table("bankingWorkspaceCandidates");
    private final TableView<StatementEntryView> statements = table("bankingWorkspaceStatements");
    private final ComboBox<SessionSummary> history = new ComboBox<>();
    private final PanelStatus status = new PanelStatus("Select a configured bank account.");
    private final Label contextLabel = label("");
    private final Label openingAmount = label("Not established");
    private final Label openingSource = label("First statement opening required");
    private final Label openingBook = label("");
    private final Label balanceSummary = label("");
    private final Label importedHeader = label("No imported statement header available.");
    private BankingWorkspaceQuery.StatementHeader suggestedHeader;
    private final Label result = label("No statement selected");
    private final Label bankName = label("");
    private final Label ledgerName = label("");
    private final TextField nickname = field("bankingWorkspaceNickname");
    private final TextField masked = field("bankingWorkspaceMaskedAccount");
    private final CheckBox active = new CheckBox("Account active");
    private final Label entryBank = label("");
    private final Label entryTitle = label("Banking details");
    private final Label entryDate = label("");
    private final TextField reference = field("bankingWorkspaceReference");
    private final CheckBox cleared = new CheckBox("Cleared for this bank account");
    private final Label clearedDate = label("");
    private final DatePicker statementEnd = new DatePicker(LocalDate.now());
    private final TextField statementEnding = field("bankingWorkspaceStatementEnding");
    private final DatePicker firstDate = new DatePicker();
    private final TextField firstAmount = field("bankingWorkspaceFirstOpening");
    private final CheckBox reviewed = new CheckBox("Opening journal position and outstanding items reviewed");
    private final VBox firstOpening = new VBox(7);
    private final TextField manualDescription = field("bankingWorkspaceManualDescription");
    private final TextField manualReference = field("bankingWorkspaceManualReference");
    private final TextField manualAmount = field("bankingWorkspaceManualAmount");
    private final DatePicker manualDate = new DatePicker();
    private final VBox manualEditor = new VBox(8);
    private final Label pairDifference = label("Select one statement entry and one bank item.");
    private final CompanyUiFormat format = CompanyUiFormat.activeCompany();
    private final Supplier<BankingWorkspaceQuery> query;
    private final Supplier<BankReconciliationWorkspaceService> reconciliation;
    private final Supplier<BankConfigurationService> configuration;
    private final Supplier<TransactionEntryService> entries;
    private final Supplier<String> company;
    private final Supplier<String> database;
    private final Supplier<AppPanel> maintenance;
    private final Supplier<AppPanel> statementTools;
    private final Map<String, Draft> drafts = new HashMap<>();
    private final List<Button> writeButtons = new ArrayList<>();
    private final Button match;
    private final Button unmatch;
    private final Button complete;
    private final Button saveReference;
    private final Button saveAccount;
    private final Button confirmOpening;
    private final Button importStatement;
    private final Button manualStatement;
    private final Button openStatementSetup;
    private final Button saveProgress;
    private final Button saveManual;
    private final Button cancelManual;
    private final Button useImported;
    private final Button removeManual;
    private final Button newStatementButton;
    private final Button correctOpeningButton;
    private final Button openJournalButton;
    private Button reviewUnmatchedStatement;
    private Button reviewCandidate;
    private AccountView selected;
    private Snapshot snapshot;
    private OpeningView opening;
    private List<BankItem> bankItems = List.of();
    private String loadedScope;
    private boolean showStatementTools;
    private boolean loading;
    private boolean busy;
    private long generation;
    private Runnable capabilitiesChanged = () -> { };
    private Consumer<RunCommandResult> commandFeedback = ignored -> { };

    public BankingWorkspacePanel()
    {
        this(UiServiceRegistry::bankingWorkspaceQuery, UiServiceRegistry::bankReconciliationWorkspace,
             UiServiceRegistry::bankConfiguration, UiServiceRegistry::transactionEntry,
             () -> MainWindow.sharedSessionState().multiCompany().activeCompanyCode(),
             () -> MainWindow.sharedSessionState().databaseSelection().activeDatabasePath(),
             BankingPanel::new, BankTransactionsPanel::new);
    }

    BankingWorkspacePanel(Supplier<BankingWorkspaceQuery> query,
                          Supplier<BankReconciliationWorkspaceService> reconciliation,
                          Supplier<BankConfigurationService> configuration,
                          Supplier<TransactionEntryService> entries,
                          Supplier<String> company, Supplier<String> database,
                          Supplier<AppPanel> maintenance, Supplier<AppPanel> statementTools)
    {
        this.query = query;
        this.reconciliation = reconciliation;
        this.configuration = configuration;
        this.entries = entries;
        this.company = company;
        this.database = database;
        this.maintenance = maintenance;
        this.statementTools = statementTools;
        root.setPadding(new Insets(8));
        root.setId("bankingWorkspace");
        account.setId("bankingWorkspaceAccount");
        account.setMaxWidth(Double.MAX_VALUE);
        account.setConverter(new StringConverter<>()
        {
            @Override public String toString(AccountView value)
            {
                return value == null ? "" : value.label();
            }
            @Override public AccountView fromString(String text)
            {
                return null;
            }
        });
        history.setId("bankingWorkspaceHistory");
        history.setMaxWidth(Double.MAX_VALUE);
        history.setConverter(new StringConverter<>()
        {
            @Override public String toString(SessionSummary value)
            {
                return value == null ? "New statement" : format.formatDate(value.statementStartDate()) + " – "
                       + format.formatDate(value.statementEndDate()) + " · " + value.status();
            }
            @Override public SessionSummary fromString(String text)
            {
                return null;
            }
        });
        cleared.setDisable(true);
        statementEnd.setId("bankingWorkspaceStatementEnd");
        firstDate.setId("bankingWorkspaceFirstDate");
        manualDate.setId("bankingWorkspaceManualDate");
        reviewed.setId("bankingWorkspaceOpeningReviewed");
        result.setId("bankingWorkspaceResult");
        openingAmount.setId("bankingWorkspaceOpeningAmount");
        firstOpening.setId("bankingWorkspaceFirstOpeningPane");
        status.setId("bankingWorkspaceStatus");
        entryBank.setId("bankingWorkspaceEntryBank");
        entryDate.setId("bankingWorkspaceEntryDate");
        match = action("Match and clear", "bankingWorkspaceMatch", this::match, ApplicationPermission.BOOKKEEPING_WRITE);
        unmatch = action("Unmatch", "bankingWorkspaceUnmatch", this::unmatch, ApplicationPermission.BOOKKEEPING_WRITE);
        complete = action("Complete reconciliation", "bankingWorkspaceComplete", this::complete,
                          ApplicationPermission.BOOKKEEPING_WRITE);
        complete.getStyleClass().add("primary-action");
        saveReference = action("Save banking reference", "bankingWorkspaceSaveReference", this::saveReference,
                               ApplicationPermission.BOOKKEEPING_WRITE);
        saveAccount = action("Save account details", "bankingWorkspaceSaveAccount", this::saveAccount,
                             ApplicationPermission.COMPANY_ADMIN);
        confirmOpening = action("Confirm starting balance", "bankingWorkspaceConfirmOpening", this::confirmOpening,
                                ApplicationPermission.BOOKKEEPING_WRITE);
        importStatement = action("Import bank statement…", "bankingWorkspaceImport", this::importStatement,
                                 ApplicationPermission.BOOKKEEPING_WRITE);
        manualStatement = action("Enter statement manually", "bankingWorkspaceManual", this::manualStatement,
                                 ApplicationPermission.BOOKKEEPING_WRITE);
        saveManual = action("Save statement entry", "bankingWorkspaceSaveManual", this::saveManualEntry,
                            ApplicationPermission.BOOKKEEPING_WRITE);
        saveManual.getStyleClass().add("primary-action");
        cancelManual = action("Cancel entry", "bankingWorkspaceCancelManual", this::cancelManualEntry, null);
        openStatementSetup = action("Open Statement setup", "bankingWorkspaceOpenStatementSetup",
                                    () -> reconciliationPages.getSelectionModel().select(0), null);
        saveProgress = action(saveProgressLabel(), "bankingWorkspaceSaveProgress", this::saveProgress,
                              ApplicationPermission.BOOKKEEPING_WRITE);
        useImported = action("Use imported statement dates / balance", "bankingWorkspaceUseImported", this::useImportedHeader,
                             ApplicationPermission.BOOKKEEPING_WRITE);
        removeManual = action("Remove manual statement entry", "bankingWorkspaceRemoveManual", this::removeManual,
                              ApplicationPermission.BOOKKEEPING_WRITE);
        newStatementButton=action("New statement", "bankingWorkspaceNewStatement", this::newStatement, ApplicationPermission.BOOKKEEPING_WRITE);
        correctOpeningButton=action("Correct first opening…", "bankingWorkspaceCorrectOpening", this::correctOpening, ApplicationPermission.BOOKKEEPING_WRITE);
        openJournalButton=action("Open complete journal entry", "bankingWorkspaceOpenJournal", this::openJournal, null);
        for (Control input : List.of(nickname,masked,active))
        {
            UiPermissionGate.gate(input,ApplicationPermission.COMPANY_ADMIN,"Edit configured bank account");
        }
        ControlHelp.tip(statementEnding, "Enter the ending balance printed on the chosen bank statement.");
        for (Control input : List.of(reference,statementEnd,statementEnding,firstDate,firstAmount,reviewed,manualDate,manualDescription,manualReference,manualAmount))
        {
            UiPermissionGate.gate(input,ApplicationPermission.BOOKKEEPING_WRITE,"Edit banking or statement details");
        }
        configureTables();
        pages.addPane("Accounts", accountsPane()).addPane("Bank Journal", journalPane()).addPane("Reconcile",
                reconciliationPane());
        account.setMinWidth(0);
        contextLabel.setMinWidth(0);
        HBox selector = new HBox(8, label("Bank / account"), account);
        HBox.setHgrow(account, Priority.ALWAYS);
        VBox chrome = new VBox(4, selector, contextLabel);
        workspaceView.setId("bankingWorkspaceWindow");
        workspaceView.setPadding(new Insets(8));
        workspaceView.setTop(PanelViewport.section(chrome));
        ResizablePanelHeader.keepCompact(workspaceView);
        workspaceView.setCenter(pages);
        workspaceView.setBottom(status);
        workspaceWindow = new DetachedMaintenanceWindow(root, workspaceView, "Banking", AppPanelId.BANKING,
                Map.of(AppCommand.NEW_ACTIVE, () -> executeWindowCommand(AppCommand.NEW_ACTIVE),
                       AppCommand.SAVE_ACTIVE, () -> executeWindowCommand(AppCommand.SAVE_ACTIVE)));
        Label heading = label("Banking");
        heading.getStyleClass().add("panel-title");
        root.setTop(new VBox(8, heading, workspaceWindow.launcherButton("Open Banking", "bankingOpenWindow")));
        account.valueProperty().addListener((obs, old, value) ->
        {
            if (!loading && value != null)
            {
                capture();
                selected = value;
                loadSelected(null);
            }
        });
        accounts.getSelectionModel().selectedItemProperty().addListener((obs, old, value) ->
        {
            if (!loading && value != null && (selected == null || value.id() != selected.id())) account.setValue(value);
        });
        journal.getSelectionModel().selectedItemProperty().addListener((obs, old, value) ->
        {
            if (!loading)
            {
                applyBankItem(value);
            }
        });
        statements.getSelectionModel().selectedItemProperty().addListener((obs, old, value) ->
        {
            if (!loading && selected != null) draft().statement = value == null ? null : value.statementLineId();
            updateActions();
        });
        candidates.getSelectionModel().selectedItemProperty().addListener((obs, old, value) ->
        {
            if (!loading && selected != null) draft().candidate = value == null ? null : value.anchorSplitId();
            updateActions();
        });
        history.valueProperty().addListener((obs, old, value) ->
        {
            if (!loading && value != null)
            {
                if (draft().headerDirty || draft().openingDirty)
                {
                    if (new Alert(Alert.AlertType.CONFIRMATION,
                                  "Discard unfinished statement header/opening edits before changing periods?", ButtonType.OK,
                                  ButtonType.CANCEL).showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK)
                    {
                        loading = true;
                        history.setValue(old);
                        loading = false;
                        return;
                    }
                }
                resetStatementDraft();
                draft().session = value.id();
                loadSelected(value.id());
            }
        });
        pages.getSelectionModel().selectedIndexProperty().addListener((obs, old, value) -> capabilitiesChanged.run());
        reconciliationPages.getSelectionModel().selectedIndexProperty().addListener((obs, old, value) -> capabilitiesChanged.run());
        manualDate.valueProperty().addListener((obs, old, value) -> captureManualEntry());
        for (TextField input : List.of(manualDescription, manualReference, manualAmount))
        {
            input.textProperty().addListener((obs, old, value) -> captureManualEntry());
        }
        nickname.textProperty().addListener((o, a, b)->markAccount());
        masked.textProperty().addListener((o, a, b)->markAccount());
        active.selectedProperty().addListener((o, a, b)->markAccount());
        reference.textProperty().addListener((o, a, b)-> { if (!loading && selected != null && draft().entry != null) draft().references.put(draft().entry, b); });
        statementEnding.textProperty().addListener((o, a, b)-> { if (!loading && selected != null) draft().headerDirty = true; capture(); });
        statementEnd.valueProperty().addListener((o, a, b)-> { if (!loading && selected != null) draft().headerDirty = true; capture(); });
        firstAmount.textProperty().addListener((o, a, b)-> {if (!loading && selected != null)draft().openingDirty = true; capture();});
        firstDate.valueProperty().addListener((o, a, b)-> {if (!loading && selected != null)draft().openingDirty = true; capture();});
        reviewed.selectedProperty().addListener((o, a, b)-> {if (!loading && selected != null)draft().openingDirty = true; capture();});
        for (DatePicker date : List.of(statementEnd, firstDate, manualDate))
        {
            format.install(date);
        }
        for (TextField money : List.of(statementEnding, firstAmount, manualAmount))
        {
            format.installMoney(money);
        }
        updateActions();
    }

    private Node accountsPane()
    {
        var details = new GridPane();
        details.setHgap(12);
        details.setVgap(8);
        add(details, 0, "Bank", bankName);
        add(details, 1, "Account nickname", nickname);
        add(details, 2, "Linked ledger account / chart", ledgerName);
        add(details, 3, "Masked account number", masked);
        details.add(active, 1, 4);
        var editor = new VBox(8, label("Selected account details"), details,
                              flow(saveAccount, action("Bank / account settings…", "bankingWorkspaceSettings",
                                      () -> secondary("Bank and account settings", maintenance.get()), null)),
                              label("Deactivate accounts to retain banking history; historical records are not deleted."));
        return vertical(accounts, editor, "banking-workspace-accounts", .58);
    }

    private Node journalPane()
    {
        var details = new GridPane();
        details.setHgap(12);
        details.setVgap(8);
        add(details, 0, "Bank account portion", entryBank);
        add(details, 1, "Transaction / check / deposit #", reference);
        add(details, 2, "Journal transaction date", entryDate);
        details.add(cleared, 1, 3);
        add(details, 4, "Cleared date", clearedDate);
        var rowActions = RowActions.install(journal, this::bankJournalActions);
        var editor = new VBox(8, entryTitle, details, flow(saveReference,
                              openJournalButton,
                              action("Reconcile selected account", "bankingWorkspaceGoReconcile", ()->pages.getSelectionModel().select(2), null),
                              rowActions),
                              label("Banking is derived from this configured ledger account. Transfers clear separately per bank. Use Open complete journal entry for ledger corrections or deletion."));
        return vertical(journal, editor, "banking-workspace-journal", .62);
    }

    private Node reconciliationPane()
    {
        var fields = new GridPane();
        fields.setHgap(12);
        fields.setVgap(7);
        add(fields, 0, "Beginning cleared balance", openingAmount);
        add(fields, 1, "Opening source / date", openingSource);
        add(fields, 2, "Beginning book balance", openingBook);
        add(fields, 3, "Statement ending date", statementEnd);
        add(fields, 4, "Statement ending balance", statementEnding);
        add(fields, 5, "Saved reconciliation for this account", history);
        fields.add(ControlHelp.button(saveProgress, "starting or saving reconciliation"), 2, 4);
        ControlHelp.tip(openingAmount, "Uses your confirmed first opening or the preceding completed reconciliation for this account.");
        ControlHelp.tip(openingBook, "Uses Journal activity before the statement period.");
        var first = new GridPane();
        first.setHgap(12);
        first.setVgap(7);
        add(first, 0, "First beginning date", firstDate);
        add(first, 1, "First statement opening balance", firstAmount);
        firstOpening.getChildren().setAll(label("First reconciliation opening — review before confirming"), first, reviewed,
                                          confirmOpening);
        var header = new VBox(8, firstOpening, fields, importedHeader, flow(useImported, correctOpeningButton),
                              flow(importStatement, manualStatement,
                                   newStatementButton,
                                   action("Statements / export…", "bankingWorkspaceStatementTools", ()->secondary("Statement review and export",
                                           statementTools.get()), null),
                                   action("Checks / exceptions…", "bankingWorkspaceChecks", ()->secondary("Checks / exceptions",
                                           new CheckExceptionsPane()), null)), manualEntryEditor());
        var statementActions = RowActions.install(statements, this::statementRowActions);
        var journalActions = RowActions.install(candidates, this::bankJournalActions);
        statementActions.setText("Statement row actions");
        journalActions.setText("Journal row actions");
        statementActions.setAccessibleText("Actions for the selected bank statement entry");
        journalActions.setAccessibleText("Actions for the selected bank journal entry");
        statementActions.visibleProperty().bind(javafx.beans.binding.Bindings.isNotEmpty(statements.getItems()));
        journalActions.visibleProperty().bind(javafx.beans.binding.Bindings.isNotEmpty(candidates.getItems()));
        statementActions.managedProperty().bind(statementActions.visibleProperty());
        journalActions.managedProperty().bind(journalActions.visibleProperty());
        var split = new SplitPane(matchingTablePane("Bank statement entries", statements),
                                  matchingTablePane("Banking journal entries — selected account only", candidates));
        split.setId("bankingWorkspaceMatchingSplit");
        CompanySplitPaneStateBinder.bind(split, "banking-workspace-match", .5);
        var body = new BorderPane(split);
        reviewUnmatchedStatement = action("Review unmatched statement entry", "bankingReviewUnmatchedStatement", () ->
        {
            var statement = statements.getSelectionModel().getSelectedItem();
            reviewStatement(statement);
        }, ApplicationPermission.BOOKKEEPING_WRITE);
        reviewCandidate = action("Open selected journal entry", "bankingReviewCandidate", () ->
        {
            var item = candidates.getSelectionModel().getSelectedItem();
            if (item != null) openJournalItem(item);
        }, null);
        body.setBottom(new VBox(7, pairDifference, flow(openStatementSetup, match, unmatch, removeManual),
                                label("Reconciliation history and imported sources cannot be deleted. Remove an unlinked manual entry after unmatching; correct ledger entries in Journal."),
                                flow(reviewUnmatchedStatement, reviewCandidate, statementActions, journalActions)));
        reconciliationPages.addPane("Statement setup", header).addPane("Match entries", body);
        VBox pane = new VBox(6, result, completionRemedy, balanceSummary, flow(saveProgress, complete), reconciliationPages);
        pane.setMinSize(0, 0);
        VBox.setVgrow(reconciliationPages, Priority.ALWAYS);
        return pane;
    }

    private List<RowActions.Action> bankJournalActions(BankItem row)
    {
        var actions = new ArrayList<>(RowActions.journal(row.transactionId()));
        if (RowActions.hasText(row.reference())) actions.add(RowActions.copy("Copy Check / Deposit Reference", row.reference()));
        return actions;
    }

    private List<RowActions.Action> statementRowActions(StatementEntryView row)
    {
        var actions = new ArrayList<RowActions.Action>();
        if (canReviewStatement(row)) actions.add(new RowActions.Action("Review Statement Entry", () -> reviewStatement(row)));
        if (RowActions.hasText(row.reference())) actions.add(RowActions.copy("Copy Statement Reference", row.reference()));
        return actions;
    }

    private boolean canReviewStatement(StatementEntryView row)
    {
        return row != null && !busy && !row.manual() && row.statementLineId() != null && row.matchedLedgerSplitId() == null
                && UiPermissionGate.allows(ApplicationPermission.BOOKKEEPING_WRITE);
    }

    private void reviewStatement(StatementEntryView row)
    {
        if (!canReviewStatement(row)) return;
        AppPanel tools = statementTools.get();
        if (tools instanceof BankTransactionsPanel transactions) transactions.selectStatementLine(row.statementLineId());
        secondary("Reviewed statement acceptance", tools);
    }

    private void configureTables()
    {
        column(accounts, "Bank", "bank", AccountView::bank);
        column(accounts, "Account", "account", AccountView::label);
        column(accounts, "Ledger / chart", "ledger", AccountView::ledgerLabel);
        column(accounts, "Active", "active", a->a.active() ? "Yes" : "No");
        column(accounts, "Statement through", "through", AccountView::statementEnd);
        column(accounts, "Beginning cleared", "opening", AccountView::clearedOpening);
        column(accounts, "Book ending", "book", AccountView::bookBalance);
        column(accounts, "Status", "status", AccountView::status);
        column(accounts, "Difference", "difference", AccountView::difference);
        for (TableView<BankItem> table : List.of(journal, candidates))
        {
            column(table, "Journal entry", "entry", BankItem::transactionId);
            column(table, "Transaction date", "date", BankItem::date);
            column(table, "Description", "memo", BankItem::description);
            column(table, "Check / deposit / transfer #", "reference", BankItem::reference);
            column(table, "Signed amount", "amount", BankItem::amount);
            column(table, "Cleared", "cleared", item->item.mixedClearing() ? "Mixed — review" : item.cleared() ? "Yes" : "No");
            column(table, "Cleared date", "cleared-date", BankItem::clearedOn);
            column(table, "Fund allocations", "allocations", item->item.splitIds().size());
        }
        column(statements, "Bank date", "date", StatementEntryView::date);
        column(statements, "Reference", "reference", StatementEntryView::reference);
        column(statements, "Description", "description", StatementEntryView::description);
        column(statements, "Amount", "amount", StatementEntryView::amount);
        column(statements, "Source status", "source-status", StatementEntryView::clearedState);
        column(statements, "Match", "match", item->item.matchedLedgerSplitId() == null ? "Unmatched" : "Matched");
    }

    void showLegacyDestination(AppPanelId requested)
    {
        if (requested == AppPanelId.RECONCILIATION_RUNS)
        {
            pages.getSelectionModel().select(2);
            workspaceWindow.showWhenMounted();
        }
        if (requested == AppPanelId.BANK_TRANSACTIONS)
        {
            pages.getSelectionModel().select(1);
            workspaceWindow.showWhenMounted();
        }
    }

    @Override public String title()
    {
        return "Banking";
    }
    @Override public Node root()
    {
        return root;
    }

    BorderPane workspaceView()
    {
        return workspaceView;
    }

    @Override public void onPanelClosed()
    {
        workspaceWindow.close();
    }

    private void executeWindowCommand(AppCommand command)
    {
        if (requiredPermission(command).map(UiPermissionGate::allows).orElse(true)) executeCommand(command);
    }
    @Override public void onPanelShown()
    {
        if (Objects.equals(loadedScope, scope()))
        {
            capture();
        }
        if (!Objects.equals(loadedScope, scope()))
        {
            generation++;
            busy = false;
            root.setDisable(false);
            selected = null;
            snapshot = null;
            loadedScope = scope();
            account.getItems().clear();
        }
        String context = DrillThroughCoordinator.consumeContext(AppPanelId.BANKING);
        if (context != null && !context.isBlank()) workspaceWindow.showWhenMounted();
        showStatementTools = "banking:statements".equals(context);
        String legacyPrefix = "banking:legacy-protection=";
        if (context != null && context.startsWith(legacyPrefix))
        {
            String[] identity = context.substring(legacyPrefix.length()).split("/", 2);
            pages.getSelectionModel().select(2);
            run("Load legacy reconciliation evidence", () -> UiServiceRegistry.transactionCorrection().legacyEvidence(
                    Long.parseLong(identity[0]), UUID.fromString(identity[1])), evidence ->
                    status.setText("Completed reconciliation " + evidence.id() + " (" + evidence.format()
                            + ", statement ending " + evidence.statementEnd() + ") protects Journal entry #"
                            + evidence.transactionId() + ". A separate correcting entry must use an open accounting date."));
            return;
        }
        var reviewAccount = BankImportNavigationContext.recordId(context, "banking:review-account=");
        if (reviewAccount.isPresent())
        {
            pages.getSelectionModel().select(0);
            reload(reviewAccount.getAsLong(), null);
            return;
        }
        var request = BankImportNavigationContext.parseReconciliationSession(context);
        if (request.isEmpty())
        {
            request = BankImportNavigationContext.parseReconciliationReturn(context);
        }
        if (request.isPresent())
        {
            long id = request.getAsLong();
            var service = reconciliation.get();
            String owner = company.get();
            run("Load bank reconciliation", ()->
            {
                if (service.listSessions(owner).stream().noneMatch(row->row.id() == id))
                    throw new IllegalArgumentException("Reconciliation belongs to another company or no longer exists.");
                return service.load(id);
            }, value-> { selected = null; pages.getSelectionModel().select(2); reconciliationPages.getSelectionModel().select(1); reload(value.bankAccountId(), id); });
        }
        else
        {
            var returned = BankImportNavigationContext.parseAccountReturn(context);
            if (returned.isPresent())
            {
                pages.getSelectionModel().select(2);
                reconciliationPages.getSelectionModel().select(0);
                reload(returned.getAsLong(), null);
            }
            else
            {
                if ("banking:accounts".equals(context)) pages.getSelectionModel().select(0);
                if ("banking:reconcile".equals(context))
                {
                    pages.getSelectionModel().select(2);
                }
                if ("banking:journal".equals(context))
                {
                    pages.getSelectionModel().select(1);
                }
                reload(selected == null ? null : selected.id(), null);
            }
        }
    }

    private void reload(Long preferred, Long sessionId)
    {
        var service = query.get();
        String owner = company.get();
        run("Load bank accounts", ()->service.accounts(owner, LocalDate.now()), rows->
        {
            loading = true;
            try
            {
                if (preferred != null && rows.stream().noneMatch(row -> row.id() == preferred))
                {
                    throw new IllegalArgumentException("The requested configured bank account is unavailable for this company; select an account explicitly.");
                }
                account.getItems().setAll(rows);
                accounts.getItems().setAll(rows);
                selected = rows.stream().filter(row->Objects.equals(row.id(), preferred)).findFirst()
                .orElseGet(()->rows.stream().filter(AccountView::active).findFirst().orElse(rows.isEmpty() ? null : rows.get(0)));
                account.setValue(selected);
                if (selected != null)
                {
                    accounts.getSelectionModel().select(selected);
                }
            }
            finally
            {
                loading = false;
            }
            if (selected == null)
            {
                status.setText("Configure a bank account in Bank / account settings.");
                updateActions();
            }
            else
            {
                loadSelected(sessionId);
            }
        });
    }

    private void loadSelected(Long requested)
    {
        if (selected == null)
        {
            return;
        }
        long accountId = selected.id();
        String owner = company.get();
        var queries = query.get();
        var service = reconciliation.get();
        Draft draft = draft();
        Long id = requested != null ? requested : draft.session != null ? draft.session : selected.latestSessionId();
        run("Load selected bank account", ()->
        {
            Snapshot current = id == null || id < 0 ? null : service.load(id);
            if (current != null && (!owner.equals(current.companyCode()) || current.bankAccountId() != accountId))
                throw new IllegalArgumentException("Reconciliation does not belong to the selected bank account.");
            OpeningView start = current == null ? null : service.opening(current.sessionId());
            LocalDate end = current == null ? (draft.end == null ? LocalDate.now() : draft.end) : current.statementEndDate();
            return new Loaded(current, start, queries.journal(owner, accountId, LocalDate.of(9999, 12, 31)), service.listSessionsForAccount(owner, accountId), queries.latestStatement(owner, accountId));
        }, this::apply);
    }

    private void apply(Loaded data)
    {
        snapshot = data.snapshot();
        opening = data.opening();
        bankItems = data.journal();
        Draft d = draft();
        suggestedHeader = data.header();
        importedHeader.setText(suggestedHeader == null ?
                               "No imported statement header available; enter dates and ending balance manually."
                               : "Imported statement: " + suggestedHeader.source() + " · through " + format.formatDate(
                                   suggestedHeader.end()) + " · ending " + format.formatMoney(suggestedHeader.ending()));
        if (opening != null && opening.confirmed() && !d.editOpening)
        {
            d.openingDirty=false; d.firstAmount=null; d.firstDate=null; d.reviewed=false;
        }
        loading = true;
        try
        {
            contextLabel.setText(selected.ledgerLabel());
            bankName.setText(selected.bank());
            ledgerName.setText(selected.ledgerLabel());
            nickname.setText(d.accountDirty ? d.nickname : selected.configuration().nickname() == null ? selected.name() :
                             selected.configuration().nickname());
            masked.setText(d.accountDirty ? d.masked : selected.maskedNumber());
            active.setSelected(d.accountDirty ? d.active : selected.active());
            journal.getItems().setAll(bankItems);
            BankItem remembered = bankItems.stream().filter(item->Objects.equals(item.anchorSplitId(),
                                  d.entry)).findFirst().orElse(bankItems.isEmpty() ? null : bankItems.get(0));
            if (remembered != null)
            {
                journal.getSelectionModel().select(remembered);
            }
            applyBankItem(remembered);
            history.getItems().setAll(data.history());
            if (snapshot == null)
            {
                history.setValue(null);
                statements.getItems().clear();
                candidates.getItems().clear();
                candidates.setPlaceholder(label("Start or select a reconciliation in Statement setup to show eligible journal entries."));
                statements.setPlaceholder(label("Start or select a reconciliation in Statement setup, then import or enter bank transactions."));
                statementEnd.setValue(d.end == null ? LocalDate.now() : d.end);
                statementEnding.setText(d.ending == null ? "" : d.ending);
                firstDate.setValue(d.firstDate == null ? selected.configuration().openingDate() : d.firstDate);
                firstAmount.setText(d.firstAmount == null ? "" : d.firstAmount);
                reviewed.setSelected(d.reviewed);
                openingAmount.setText("Not established");
                openingSource.setText("Start a statement for this account to confirm its opening.");
                openingBook.setText("Calculated from the journal when the period is selected.");
                balanceSummary.setText("");
            }
            else
            {
                d.session = snapshot.sessionId();
                history.getSelectionModel().select(data.history().stream().filter(row->row.id() ==
                                                   snapshot.sessionId()).findFirst().orElse(null));
                statementEnd.setValue(snapshot.statementEndDate());
                statementEnding.setText(d.headerDirty &&
                                        d.ending != null ? d.ending : format.formatMoney(snapshot.balances().statementEndingBalance()));
                candidates.setPlaceholder(label("No eligible journal entries for this account and statement period."));
                statements.setPlaceholder(label("No bank transactions in this reconciliation. Import or enter them from Statement setup."));
                statements.getItems().setAll(snapshot.statementEntries());
                Set<Long> scopeIds = new HashSet<>();
                snapshot.ledgerLines().forEach(line->scopeIds.add(line.splitId()));
                candidates.getItems().setAll(bankItems.stream().filter(item->item.splitIds().stream().anyMatch(
                                                 scopeIds::contains)).toList());
                statements.getSelectionModel().select(statements.getItems().stream().filter(row -> Objects.equals(row.statementLineId(), d.statement)).findFirst().orElse(null));
                candidates.getSelectionModel().select(candidates.getItems().stream().filter(row -> Objects.equals(row.anchorSplitId(), d.candidate)).findFirst().orElse(null));
                openingAmount.setText(opening.confirmed() ? format.formatMoney(opening.clearedOpening()) : "Not established");
                openingSource.setText(opening.source() + " · beginning " + format.formatDate(opening.startDate()));
                openingBook.setText(format.formatMoney(opening.bookOpening()) + " · journal before " + format.formatDate(
                                        opening.startDate()));
                firstDate.setValue(d.firstDate == null ? opening.startDate() : d.firstDate);
                firstAmount.setText(d.firstAmount == null ? "" : d.firstAmount);
                reviewed.setSelected(d.reviewed);
                balanceSummary.setText("Book ending: " + format.formatMoney(snapshot.balances().bookBalanceAllTransactions())
                                       + "     Cleared ending: " + (opening.confirmed() ? format.formatMoney(snapshot.balances().bookBalanceClearedOnly()) :
                                               "Opening required")
                                       + "     Difference: " + (opening.confirmed() ? format.formatMoney(snapshot.balances().difference()) :
                                               "Opening required"));
            }
            applyManualEntry();
            firstOpening.setVisible(snapshot != null && opening != null && (!opening.confirmed() || d.editOpening)
                    && snapshot.status() != SessionStatus.FINALIZED);
            firstOpening.setManaged(firstOpening.isVisible());
        }
        finally
        {
            loading = false;
        }
        status.setText(selected.active()
                ? selected.name() + " loaded. Matching affects clearing only; outstanding journal items carry forward."
                : selected.name() + " is inactive. Banking journal and reconciliation are read-only; reactivate it in Accounts to continue.");
        updateActions();
        if (showStatementTools)
        {
            showStatementTools = false;
            javafx.application.Platform.runLater(() -> secondary("Statement review and export", statementTools.get()));
        }
    }

    private void applyBankItem(BankItem item)
    {
        boolean wasLoading = loading;
        loading = true;
        try
        {
            if (item == null)
            {
                entryTitle.setText("Select a bank journal entry");
                entryBank.setText(selected == null ? "" : selected.label()+"\n"+selected.ledgerLabel());
                entryDate.setText("");
                reference.setDisable(true);
                reference.clear();
                cleared.setSelected(false);
                clearedDate.setText("");
                return;
            }
            Draft d = draft();
            entryTitle.setText("Journal #" + item.transactionId() + " · Banking: Yes");
            entryBank.setText(selected.label() + "\n" + selected.ledgerLabel());
            reference.setText(d.references.getOrDefault(item.anchorSplitId(), item.reference()));
            d.entry = item.anchorSplitId();
            entryDate.setText(format.formatDate(item.date()));
            cleared.setSelected(item.cleared());
            clearedDate.setText(item.mixedClearing() ? "Mixed — review Fund allocations" : item.clearedOn() == null ?
                                "Not cleared" : format.formatDate(item.clearedOn()));
            reference.setDisable(!selected.active() || item.cleared() || item.mixedClearing());
        }
        finally
        {
            loading = wasLoading;
            updateActions();
        }
    }

    private void resetStatementDraft()
    {
        Draft d = draft();
        d.statement=null; d.candidate=null; d.editOpening=false;
        d.headerDirty = false;
        d.openingDirty = false;
        d.firstDate = null;
        d.firstAmount = null;
        d.reviewed = false;
        d.ending = null;
        d.end = null;
    }

    private void newStatement()
    {
        if (selected == null)
        {
            return;
        }
        if ((draft().headerDirty || draft().openingDirty) && new Alert(Alert.AlertType.CONFIRMATION,
                "Discard unfinished statement header/opening edits and start another statement?", ButtonType.OK,
                ButtonType.CANCEL).showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK)
        {
            return;
        }
        reconciliationPages.getSelectionModel().select(0);
        capture();
        resetStatementDraft();
        Draft d = draft();
        d.session = -1L;
        d.ending = "";
        d.end = LocalDate.now();
        loadSelected(-1L);
        pages.getSelectionModel().select(2);
    }

    private void useImportedHeader()
    {
        if (suggestedHeader == null || snapshot != null)
        {
            return;
        }
        statementEnd.setValue(suggestedHeader.end());
        statementEnding.setText(format.formatMoney(suggestedHeader.ending()));
        firstDate.setValue(suggestedHeader.start());
        capture();
        status.setText("Imported dates and ending balance selected. Click Start reconciliation, then confirm the opening for the first period.");
    }

    private void saveAccount()
    {
        if (selected == null)
        {
            return;
        }
        capture();
        AccountView view = selected;
        var old = view.configuration();
        var service = configuration.get();
        String owner = company.get();
        var command = new BankAccountCommand(owner, old.bankId(), old.accountId(), masked.getText(), nickname.getText(),
                                             old.openingDate(), old.openingBalance(), old.statementImportFormat(), old.ofxBankId(), old.ofxAccountId(), old.notes(),
                                             active.isSelected());
        run("Save bank account", ()->service.updateBankAccount(view.id(), command), saved-> {draft().accountDirty = false; reload(view.id(), snapshot == null ? null : snapshot.sessionId());});
    }

    private void saveReference()
    {
        BankItem item = journal.getSelectionModel().getSelectedItem();
        if (item == null)
        {
            return;
        }
        long bank = selected.id();
        String expected = item.reference(), value = reference.getText();
        var service = entries.get();
        run("Save banking reference", ()->service.updateBankingReference(bank, item.anchorSplitId(), expected, value), saved-> {draft().references.remove(item.anchorSplitId()); loadSelected(null);});
    }

    private void saveProgress()
    {
        if (selected == null)
        {
            return;
        }
        capture();
        var service = reconciliation.get();
        String owner = company.get();
        long bank = selected.id();
        BigDecimal ending = money(statementEnding.getText());
        LocalDate end = statementEnd.getValue();
        if (snapshot == null)
        {
            run("Start reconciliation", ()->service.start(new StartCommand(owner, bank, end, ending,
                    ClearedStatePolicy.OVERWRITE_LEDGER_CLEARED_STATE, null)), saved-> {draft().headerDirty = false; draft().session = saved.sessionId(); reload(bank, saved.sessionId());});
        }
        else
        {
            long id = snapshot.sessionId();
            run("Save reconciliation progress", ()->service.saveStatement(id, ending, false), saved-> {draft().headerDirty = false; reload(selected.id(), id);});
        }
    }

    private void correctOpening()
    {
        if (opening == null || !opening.confirmed() || opening.sourceSessionId() != null) return;
        Draft d=draft(); d.editOpening=true;
        firstDate.setValue(opening.startDate());
        firstAmount.setText(format.formatMoney(opening.clearedOpening()));
        reviewed.setSelected(false);
        firstOpening.setVisible(true); firstOpening.setManaged(true);
        status.setText("Review and confirm the corrected first opening. Unmatch statement items first; inherited openings remain read-only.");
        updateActions();
    }

    private void confirmOpening()
    {
        if (snapshot == null)
        {
            return;
        }
        capture();
        var service = reconciliation.get();
        long id = snapshot.sessionId();
        LocalDate start = firstDate.getValue();
        BigDecimal amount = money(firstAmount.getText());
        boolean checked = reviewed.isSelected();
        run("Confirm statement opening", ()->service.confirmOpening(id, start, amount, checked), saved-> {draft().openingDirty = false; draft().editOpening=false; reload(selected.id(), id);});
    }

    private void match()
    {
        var statement = statements.getSelectionModel().getSelectedItem();
        var item = candidates.getSelectionModel().getSelectedItem();
        if (snapshot == null || statement == null || item == null)
        {
            return;
        }
        long id = snapshot.sessionId();
        var service = reconciliation.get();
        run("Match and clear", ()->service.matchBankItem(id, statement.statementLineId(), item.anchorSplitId()),
            saved->reload(selected.id(),id));
    }

    private void unmatch()
    {
        var statement = statements.getSelectionModel().getSelectedItem();
        var item = candidates.getSelectionModel().getSelectedItem();
        if (snapshot == null || statement == null || item == null)
        {
            return;
        }
        long id = snapshot.sessionId();
        var service = reconciliation.get();
        run("Unmatch bank item", ()->service.unmatchBankItem(id, statement.statementLineId(), item.anchorSplitId()),
            saved->reload(selected.id(),id));
    }

    private void complete()
    {
        if (snapshot == null)
        {
            return;
        }
        if (new Alert(Alert.AlertType.CONFIRMATION,
                      "Complete this account's reconciliation through " + format.formatDate(snapshot.statementEndDate()) +
                      "? The completed period becomes read-only.", ButtonType.OK,
                      ButtonType.CANCEL).showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK)
        {
            return;
        }
        long id = snapshot.sessionId();
        BigDecimal ending = money(statementEnding.getText());
        var service = reconciliation.get();
        run("Complete reconciliation", ()->service.saveStatement(id, ending, true), saved-> {draft().headerDirty = false; reload(selected.id(), id);});
    }

    private Node manualEntryEditor()
    {
        manualEditor.setId("bankingWorkspaceManualEditor");
        var grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(8);
        add(grid, 0, "Bank date", manualDate);
        add(grid, 1, "Reference / check / deposit #", manualReference);
        add(grid, 2, "Description", manualDescription);
        add(grid, 3, "Amount (+ deposit, − withdrawal)", manualAmount);
        manualEditor.getChildren().setAll(label("Manual bank statement entry"), grid, flow(saveManual, cancelManual));
        manualEditor.setVisible(false);
        manualEditor.setManaged(false);
        return manualEditor;
    }

    private void manualStatement()
    {
        if (snapshot == null)
        {
            status.setText("Enter the statement ending date and balance, then click Start reconciliation.");
            return;
        }
        ManualDraft pending = draft().manual.computeIfAbsent(snapshot.sessionId(), ignored ->
        {
            var value = new ManualDraft();
            value.date = snapshot.statementEndDate();
            return value;
        });
        pending.editing = true;
        applyManualEntry();
        updateActions();
        Platform.runLater(() ->
        {
            if (selected == null || snapshot == null || !manualEditor.isVisible()
                    || draft().manual.get(snapshot.sessionId()) != pending)
            {
                return;
            }
            workspaceView.applyCss();
            workspaceView.layout();
            manualDate.requestFocus();
            Node parent = manualEditor.getParent();
            while (parent != null && !(parent instanceof ScrollPane))
            {
                parent = parent.getParent();
            }
            if (parent instanceof ScrollPane scroll)
            {
                scroll.setVvalue(scroll.getVmax());
            }
        });
    }

    private void applyManualEntry()
    {
        ManualDraft pending = selected == null || snapshot == null ? null : draft().manual.get(snapshot.sessionId());
        boolean show = pending != null && pending.editing;
        manualEditor.setVisible(show);
        manualEditor.setManaged(show);
        boolean wasLoading = loading;
        loading = true;
        try
        {
            manualDate.setValue(show ? pending.date : null);
            manualDescription.setText(show ? Objects.requireNonNullElse(pending.description, "") : "");
            manualReference.setText(show ? Objects.requireNonNullElse(pending.reference, "") : "");
            manualAmount.setText(show ? Objects.requireNonNullElse(pending.amount, "") : "");
        }
        finally
        {
            loading = wasLoading;
        }
    }

    private void captureManualEntry()
    {
        if (loading || selected == null || snapshot == null || !manualEditor.isVisible())
        {
            return;
        }
        ManualDraft pending = draft().manual.get(snapshot.sessionId());
        if (pending == null)
        {
            return;
        }
        pending.date = manualDate.getValue();
        pending.description = manualDescription.getText();
        pending.reference = manualReference.getText();
        pending.amount = manualAmount.getText();
        pending.dirty = true;
        updateActions();
    }

    private void saveManualEntry()
    {
        if (snapshot == null || selected == null || !manualEditor.isVisible())
        {
            return;
        }
        captureManualEntry();
        long id = snapshot.sessionId();
        long bank = selected.id();
        Map<Long, ManualDraft> pending = draft().manual;
        var command = new ManualStatementLineCommand(id, manualDate.getValue(), money(manualAmount.getText()),
                manualDescription.getText(), manualReference.getText());
        var service = reconciliation.get();
        run("Save manual bank statement entry", () -> service.addManualLine(command), saved ->
        {
            pending.remove(id);
            reload(bank, id);
        });
    }

    private void cancelManualEntry()
    {
        if (selected != null && snapshot != null)
        {
            draft().manual.remove(snapshot.sessionId());
        }
        applyManualEntry();
        updateActions();
    }

    private boolean manualEntryActive()
    {
        return manualEditor.isVisible() && reconciliationPages.getSelectionModel().getSelectedIndex() == 0;
    }

    private void removeManual()
    {
        var statement = statements.getSelectionModel().getSelectedItem();
        if (snapshot == null || statement == null)
        {
            return;
        }
        if (new Alert(Alert.AlertType.CONFIRMATION,
                      "Remove this manual statement entry from the reconciliation? Its source and audit history will be retained.",
                      ButtonType.OK, ButtonType.CANCEL).showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK)
        {
            return;
        }
        long id = snapshot.sessionId();
        var service = reconciliation.get();
        run("Remove manual statement entry", ()->service.removeManualLine(id, statement.statementLineId()),
            saved->reload(selected.id(),id));
    }

    private void importStatement()
    {
        if (selected == null)
        {
            return;
        }
        capture();
        workspaceWindow.close();
        DrillThroughCoordinator.openPanelWithContext(AppPanelId.IMPORT_PREVIEW, snapshot == null
                ? BankImportNavigationContext.forAccount(selected.id())
                : BankImportNavigationContext.forReconciliation(selected.id(), snapshot.sessionId()));
    }

    private void openJournal()
    {
        var item = journal.getSelectionModel().getSelectedItem();
        if (item != null)
        {
            openJournalItem(item);
        }
    }

    private void openJournalItem(BankItem item)
    {
        workspaceWindow.close();
        DrillThroughCoordinator.openTransactionEditorWithContext("Edit transaction Txn #" + item.transactionId());
    }

    private void secondary(String title, AppPanel panel)
    {
        capture();
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setResizable(true);
        var scene = workspaceView.getScene() == null ? root.getScene() : workspaceView.getScene();
        if (scene != null) dialog.initOwner(scene.getWindow());
        PanelViewport.prepare(panel.root(), "banking-secondary-" + title);
        dialog.setTitle(title + (selected == null ? "" : " — " + selected.label()));
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        if (selected != null)
        {
            if (panel instanceof BankingPanel settings && !title.equals("New bank account"))
            {
                settings.selectConfiguredAccount(selected.id(), false);
            }
            if (panel instanceof BankTransactionsPanel tools)
            {
                tools.pinConfiguredAccount(selected.id());
                tools.showStatementReview();
            }
            if (panel instanceof CheckExceptionsPane checks)
            {
                checks.pinConfiguredAccount(selected.id());
            }
        }
        if (panel instanceof BankTransactionsPanel tools)
        {
            tools.showStatementReview();
        }
        dialog.getDialogPane().setContent(panel.root());
        dialog.getDialogPane().setPrefSize(1000, 730);
        FullTextTooltipInstaller.install(dialog.getDialogPane());
        dialog.setOnCloseRequest(event ->
        {
            if (panel.hasUnsavedChanges() && new Alert(Alert.AlertType.CONFIRMATION, "Discard unsaved changes in " + title + "?", ButtonType.OK, ButtonType.CANCEL).showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) event.consume();
        });
        panel.onPanelShown();
        dialog.showAndWait();
        reload(selected == null ? null : selected.id(), snapshot == null ? null : snapshot.sessionId());
    }

    private void updateActions()
    {
        boolean mutable = selected != null && selected.active() && snapshot != null &&
                          snapshot.status() != SessionStatus.FINALIZED;
        boolean known = opening != null && opening.confirmed();
        var st = statements.getSelectionModel().getSelectedItem();
        var item = candidates.getSelectionModel().getSelectedItem();
        boolean pair = st != null && item != null;
        BigDecimal difference = pair ? st.amount().subtract(item.amount()) : null;
        boolean needsSetup = selected != null && selected.active()
                && (snapshot == null || mutable && statements.getItems().isEmpty());
        openStatementSetup.setVisible(needsSetup);
        openStatementSetup.setManaged(needsSetup);
        pairDifference.setText(needsSetup ? "" : pair ? "Selected difference: " + format.formatMoney(difference) :
                               "Select one statement entry and one bank item.");
        pairDifference.setManaged(!needsSetup);
        pairDifference.setVisible(!needsSetup);
        match.setDisable(busy || !mutable || !known || !pair || difference.signum() != 0 || st.matchedLedgerSplitId() != null ||
                         item.statementLineId() != null || draft().references.containsKey(item.anchorSplitId()));
        unmatch.setDisable(busy || !mutable || !pair || item.statementLineId() == null ||
                           !Objects.equals(item.statementLineId(), st.statementLineId()));
        boolean pendingManual = snapshot != null && selected != null
                && draft().manual.containsKey(snapshot.sessionId()) && draft().manual.get(snapshot.sessionId()).dirty;
        boolean editingOpening = selected != null && draft().editOpening;
        String blocker = completionBlocker(editingOpening, pendingManual);
        complete.setDisable(busy || blocker != null);
        boolean canWrite = UiPermissionGate.allows(ApplicationPermission.BOOKKEEPING_WRITE);
        result.setText(blocker != null ? blocker : canWrite
                       ? "Balanced · Ready to complete"
                       : UiPermissionGate.deniedExplanation(ApplicationPermission.BOOKKEEPING_WRITE, "Complete reconciliation"));
        completionRemedy.clear();
        boolean completed = snapshot != null && snapshot.status() == SessionStatus.FINALIZED;
        ErrorAction.mark(result, blocker != null && !completed && !busy);
        if (!busy && blocker != null && !completed)
        {
            if (selected == null || !selected.active())
            {
                completionRemedy.offer("Review bank account", () -> pages.getSelectionModel().select(0));
            }
            else if (snapshot == null || pendingManual || editingOpening || !known
                    || snapshot.balances().statementEndingBalance() == null)
            {
                Node field = snapshot == null ? statementEnd : pendingManual ? manualAmount
                        : editingOpening || !known ? firstAmount : statementEnding;
                completionRemedy.offer("Open Statement setup", () -> {
                    reconciliationPages.getSelectionModel().select(0);
                    ErrorAction.focus(field);
                });
            }
            else
            {
                var unmatched = snapshot.statementEntries().stream()
                        .filter(line -> line.matchedLedgerSplitId() == null).findFirst().orElse(null);
                if (unmatched != null)
                {
                    completionRemedy.offer("Show next unmatched entry", () -> {
                        reconciliationPages.getSelectionModel().select(1);
                        statements.getSelectionModel().select(unmatched);
                        statements.scrollTo(unmatched);
                        ErrorAction.focus(statements);
                    });
                }
                else if (snapshot.balances().difference().signum() != 0)
                {
                    completionRemedy.offer("Review statement ending balance", () -> {
                        reconciliationPages.getSelectionModel().select(0);
                        ErrorAction.focus(statementEnding);
                    });
                }
            }
        }
        if (canWrite)
        {
            complete.setTooltip(new Tooltip(blocker != null ? blocker : "Complete this balanced reconciliation."));
        }
        removeManual.setDisable(busy || !mutable || st == null || !st.manual() || st.matchedLedgerSplitId() != null);
        confirmOpening.setDisable(busy || !mutable || known && !editingOpening);
        firstDate.setDisable(busy || !mutable || known && !editingOpening);
        firstAmount.setDisable(busy || !mutable || known && !editingOpening);
        reviewed.setDisable(busy || !mutable || known && !editingOpening);
        correctOpeningButton.setDisable(busy || !mutable || !known || opening.sourceSessionId()!=null
                || snapshot.statementEntries().stream().anyMatch(row->row.matchedLedgerSplitId()!=null));
        statementEnd.setDisable(busy || snapshot != null);
        statementEnding.setDisable(busy || snapshot != null && !mutable);
        useImported.setDisable(busy || snapshot != null || suggestedHeader == null || selected == null || !selected.active());
        importStatement.setDisable(busy || selected == null || !selected.active() || snapshot != null && !mutable);
        manualStatement.setDisable(busy || !mutable);
        saveManual.setDisable(busy || !mutable);
        cancelManual.setDisable(busy);
        for (Control input : List.of(manualDate, manualDescription, manualReference, manualAmount))
        {
            input.setDisable(busy || !mutable);
        }
        saveProgress.setText(saveProgressLabel());
        saveProgress.setDisable(busy || selected == null || !selected.active() || snapshot != null && !mutable);
        var selectedItem = journal.getSelectionModel().getSelectedItem();
        openJournalButton.setDisable(busy || selectedItem == null);
        if (reviewUnmatchedStatement != null)
        {
            reviewUnmatchedStatement.setDisable(busy || st == null || st.manual()
                    || st.statementLineId() == null || st.matchedLedgerSplitId() != null);
            reviewCandidate.setDisable(busy || candidates.getSelectionModel().getSelectedItem() == null);
        }
        saveReference.setDisable(busy || selected == null || !selected.active() || selectedItem == null || selectedItem.cleared() || selectedItem.mixedClearing());
        saveAccount.setDisable(busy || selected == null);
        newStatementButton.setDisable(busy || selected == null || !selected.active());
        account.setDisable(busy);
        history.setDisable(busy);
        capabilitiesChanged.run();
    }

    private String completionBlocker(boolean editingOpening, boolean pendingManual)
    {
        if (selected == null) return "Configure or select a bank account to start a reconciliation.";
        if (snapshot != null && snapshot.status() == SessionStatus.FINALIZED) return "Balanced · Completed · Read-only";
        if (!selected.active()) return "Reactivate this bank account in Accounts to continue reconciliation.";
        if (snapshot == null) return "To start, enter the statement ending date and balance in Statement setup.";
        if (pendingManual) return "Save or cancel the manual statement entry before completing reconciliation.";
        if (editingOpening || opening == null || !opening.confirmed())
            return "Confirm the starting balance in Statement setup.";
        if (snapshot.balances().statementEndingBalance() == null)
            return "Enter the statement ending balance in Statement setup and click Save progress.";
        long unmatched = snapshot.statementEntries().stream().filter(line -> line.matchedLedgerSplitId() == null).count();
        if (unmatched == 1) return "Match the remaining statement entry in Match entries.";
        if (unmatched > 1) return "Match the remaining " + unmatched + " statement entries in Match entries.";
        if (snapshot.balances().difference().signum() != 0)
            return "The statement ending balance and cleared ending balance differ by "
                   + format.formatMoney(snapshot.balances().difference().abs()) + ". Review the ending balance and matches.";
        if (!snapshot.differences().isEmpty()) return snapshot.differences().get(0).description();
        if (busy) return "Wait for the current reconciliation operation to finish.";
        return null;
    }

    private String saveProgressLabel()
    {
        return snapshot == null ? "Start reconciliation" : "Save progress";
    }

    private <T> void run(String operation, Supplier<T> work, Consumer<T> success)
    {
        if (busy)
        {
            return;
        }
        busy = true;
        root.setDisable(true);
        long token = ++generation;
        String scope = scope();
        status.setText(operation + "…");
        updateActions();
        UiAsync.run("banking-workspace", work, value->
        {
            if (token != generation || !scope.equals(scope()))return;
            busy = false;
            root.setDisable(false);
            try
            {
                success.accept(value);
                commandFeedback.accept(new RunCommandResult(true, operation + " completed."));
            }
            catch (RuntimeException ex)
            {
                status.error(UiErrors.safeMessage(ex));
            }
            updateActions();
        }, error->
        {
            if (token != generation || !scope.equals(scope()))return;
            busy = false;
            root.setDisable(false);
            status.error(operation + " failed; draft retained: " + UiErrors.safeMessage(error));
            updateActions();
            commandFeedback.accept(new RunCommandResult(false, status.getText()));
        });
    }

    private String scope()
    {
        return database.get() + "|" + company.get();
    }
    private Draft draft()
    {
        return drafts.computeIfAbsent(scope() + "|" + selected.id(), ignored->new Draft());
    }
    private void markAccount()
    {
        if (!loading && selected != null)
        {
            draft().accountDirty = true;
            capture();
        }
    }
    private void capture()
    {
        if (loading || selected == null)
        {
            return;
        }
        Draft d = draft();
        d.nickname = nickname.getText();
        d.masked = masked.getText();
        d.active = active.isSelected();
        d.end = statementEnd.getValue();
        d.ending = statementEnding.getText();
        d.firstDate = firstDate.getValue();
        d.firstAmount = firstAmount.getText();
        d.reviewed = reviewed.isSelected();
        capabilitiesChanged.run();
    }

    @Override
    public boolean hasUnsavedChanges()
    {
        return drafts.values().stream().anyMatch(d -> d.accountDirty || !d.references.isEmpty()
                || d.headerDirty || d.openingDirty || d.manual.values().stream().anyMatch(manual -> manual.dirty));
    }

    @Override
    public Set<AppCommand> commandCapabilities()
    {
        if (busy) return Set.of();
        int page = pages.getSelectionModel().getSelectedIndex();
        if (page == 0)
        {
            return selected == null ? Set.of(AppCommand.NEW_ACTIVE)
                    : AppPanel.capabilities(AppCommand.NEW_ACTIVE, AppCommand.SAVE_ACTIVE);
        }
        if (selected == null || !selected.active()) return Set.of();
        if (page == 1) return saveReference.isDisable() ? Set.of() : Set.of(AppCommand.SAVE_ACTIVE);
        return saveProgress.isDisable() ? Set.of(AppCommand.NEW_ACTIVE)
                : AppPanel.capabilities(AppCommand.NEW_ACTIVE, AppCommand.SAVE_ACTIVE);
    }

    @Override
    public Optional<ApplicationPermission> requiredPermission(AppCommand command)
    {
        return Optional.of(pages.getSelectionModel().getSelectedIndex() == 0
                ? ApplicationPermission.COMPANY_ADMIN : ApplicationPermission.BOOKKEEPING_WRITE);
    }

    @Override
    public String commandLabel(AppCommand command)
    {
        if (command != AppCommand.SAVE_ACTIVE) return AppPanel.super.commandLabel(command);
        int page = pages.getSelectionModel().getSelectedIndex();
        if (page == 0) return "Save account details";
        if (page == 1) return "Save banking reference";
        if (manualEntryActive()) return "Save statement entry";
        return selected != null && draft().openingDirty && opening != null && (!opening.confirmed() || draft().editOpening)
                ? "Confirm starting balance" : saveProgressLabel();
    }

    @Override
    public String saveUnavailableReason()
    {
        if (selected == null) return "Configure or select a bank account first.";
        if (!selected.active()) return "This account is inactive; reactivate it in Accounts to edit banking or reconciliation.";
        if (pages.getSelectionModel().getSelectedIndex() == 1)
            return "Select an editable, uncleared bank journal item; use Journal for protected-entry corrections.";
        return "Completed reconciliation history is read-only; use New statement to continue.";
    }

    @Override
    public void onSave()
    {
        switch (pages.getSelectionModel().getSelectedIndex())
        {
            case 0:
                saveAccount();
                break;
            case 1:
                saveReference();
                break;
            default:
                if (manualEntryActive())
                {
                    saveManualEntry();
                }
                else if (draft().openingDirty && snapshot != null && opening != null && (!opening.confirmed() || draft().editOpening))
                {
                    confirmOpening();
                }
                else
                {
                    saveProgress();
                }
        }
    }

    @Override
    public void onNew()
    {
        workspaceWindow.showWhenMounted();
        if (pages.getSelectionModel().getSelectedIndex() == 0)
        {
            AppPanel panel = maintenance.get();
            if (panel instanceof BankingPanel settings)
            {
                settings.selectConfiguredAccount(selected == null ? -1 : selected.id(), true);
            }
            secondary("New bank account", panel);
        }
        else
        {
            newStatement();
        }
    }

    @Override
    public String commandResultMessage(AppCommand command)
    {
        return status.getText();
    }

    @Override
    public void setCommandCapabilitiesChangedListener(Runnable listener)
    {
        capabilitiesChanged = Objects.requireNonNull(listener);
    }

    @Override
    public void setCommandResultListener(Consumer<RunCommandResult> listener)
    {
        commandFeedback = Objects.requireNonNull(listener);
    }

    private Button action(String text, String id, Runnable command, ApplicationPermission permission)
    {
        Button button = new Button(text);
        button.setId(id);
        button.setWrapText(true);
        button.setOnAction(event-> {try
        {
            command.run();
        }
        catch (RuntimeException ex)
        {
            status.setText(UiErrors.safeMessage(ex));
        }
                                   });
        switch (id)
        {
            case "bankingWorkspaceMatch" -> ControlHelp.tip(button, "Link equal-amount entries and record clearing for this bank account.");
            case "bankingWorkspaceUnmatch" -> ControlHelp.tip(button, "Remove the link and restore the prior clearing details.");
            case "bankingWorkspaceSaveProgress" ->
            {
                ControlHelp.tip(button, "Open a reconciliation using the statement end date and ending balance.");
                button.getTooltip().textProperty().bind(javafx.beans.binding.Bindings.when(
                        button.textProperty().isEqualTo("Start reconciliation"))
                        .then("Open a reconciliation using the statement end date and ending balance.")
                        .otherwise("Save the current statement header and keep this reconciliation open."));
            }
            default -> { }
        }
        if (permission != null)
        {
            writeButtons.add(button);
            UiPermissionGate.gate(button, permission, text);
        }
        return button;
    }
    private BigDecimal money(String text)
    {
        if (text == null || text.isBlank())
        {
            throw new IllegalArgumentException("Enter the amount explicitly; enter 0.00 to confirm zero.");
        }
        BigDecimal value = format.parseMoney(text);
        if (value == null || value.stripTrailingZeros().scale() > 2)
        {
            throw new IllegalArgumentException("Enter a whole-cent amount; fractional cents are not rounded.");
        }
        return value;
    }
    private static Label label(String text)
    {
        Label label = new Label(text);
        label.setWrapText(true);
        return label;
    }
    private static TextField field(String id)
    {
        TextField value = new TextField();
        value.setId(id);
        return value;
    }
    private static FlowPane flow(Node... nodes)
    {
        return new FlowPane(8, 7, nodes);
    }
    private static void add(GridPane grid, int row, String name, Node value)
    {
        grid.add(label(name), 0, row);
        grid.add(value, 1, row);
        GridPane.setHgrow(value, Priority.ALWAYS);
    }
    private static Node matchingTablePane(String title, TableView<?> table)
    {
        VBox box = new VBox(6, label(title), table);
        box.setMinSize(MATCH_PANE_MIN_WIDTH, MATCH_PANE_MIN_HEIGHT);
        VBox.setVgrow(table, Priority.ALWAYS);
        return box;
    }
    private static <T> TableView<T> table(String id)
    {
        TableView<T> table = new TableView<>();
        table.setId(id);
        table.setMinSize(0, 0);
        table.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        return table;
    }
    private Node vertical(Node first, Node second, String key, double position)
    {
        Node bottom = second instanceof Control ? second : PanelViewport.section(second);
        SplitPane split;
        if (first instanceof TableView<?>)
        {
            split = new SplitPane(first, bottom);
            split.setOrientation(Orientation.VERTICAL);
            split.setMinSize(0, 0);
            CompanySplitPaneStateBinder.bind(split, key, position);
        }
        else
        {
            split = ResizablePanelHeader.split(first, bottom, key, position);
        }
        split.setId(key);
        return split;
    }
    private <T, V> void column(TableView<T> table, String title, String id, Function<T, V> value)
    {
        TableColumn<T, V> column = new TableColumn<>(title);
        column.setId(id);
        column.setPrefWidth(title.length() > 15 ? 190 : 135);
        column.setMinWidth(45);
        column.setCellValueFactory(data->new ReadOnlyObjectWrapper<>(value.apply(data.getValue())));
        column.setCellFactory(ignored->new TableCell<>()
        {
            @Override protected void updateItem(V item, boolean empty)
            {
                super.updateItem(item, empty);
                setText(empty ||
                        item == null ? "" : item instanceof BigDecimal amount ? format.formatMoney(amount) : item instanceof LocalDate date ?
                        format.formatDate(date) : item.toString());
            }
        });
        table.getColumns().add(column);
    }
    private record Loaded(Snapshot snapshot, OpeningView opening, List<BankItem> journal, List<SessionSummary> history,
                          BankingWorkspaceQuery.StatementHeader header) { }
    private static final class Draft
    {
        Long statement;
        Long candidate;
        Long session;
        Long entry;
        LocalDate end;
        LocalDate firstDate;
        String ending;
        String firstAmount;
        boolean reviewed;
        String nickname;
        String masked;
        boolean active;
        boolean accountDirty;
        boolean headerDirty;
        boolean openingDirty;
        boolean editOpening;
        final Map<Long, String> references = new HashMap<>();
        final Map<Long, ManualDraft> manual = new HashMap<>();
    }
    private static final class ManualDraft
    {
        LocalDate date;
        String description;
        String reference;
        String amount;
        boolean editing;
        boolean dirty;
    }

}
