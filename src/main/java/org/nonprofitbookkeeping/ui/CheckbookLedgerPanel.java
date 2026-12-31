package org.nonprofitbookkeeping.ui;

import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;
import org.nonprofitbookkeeping.service.ApplicationPermission;
import org.nonprofitbookkeeping.service.BankingWorkspaceQuery;
import org.nonprofitbookkeeping.service.BankingWorkspaceQuery.AccountView;
import org.nonprofitbookkeeping.service.BankingWorkspaceQuery.Checkbook;
import org.nonprofitbookkeeping.service.BankingWorkspaceQuery.CheckbookRow;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

/** A read-only register of one configured bank account's general ledger activity. */
final class CheckbookLedgerPanel implements AppPanel
{
    private record Snapshot(String companyName, List<AccountView> accounts, AccountView account, Checkbook checkbook) { }

    private final BorderPane root = new BorderPane();
    private final ComboBox<AccountView> account = new ComboBox<>();
    private final DatePicker from = new DatePicker(ActivePeriodContext.get());
    private final DatePicker to = new DatePicker(ActivePeriodContext.get().plusMonths(1).minusDays(1));
    private final TextField search = new TextField();
    private final Label opening = new Label();
    private final Label ending = new Label();
    private final Label company = new Label();
    private final Label status = new Label();
    private final ErrorAction configure = new ErrorAction("checkbookConfigureBanking");
    private final Button refresh = new Button("Refresh");
    private final TableView<CheckbookRow> table = new TableView<>();
    private final ObservableList<CheckbookRow> rows = FXCollections.observableArrayList();
    private final FilteredList<CheckbookRow> filtered = new FilteredList<>(rows);
    private final CompanyUiFormat format = CompanyUiFormat.activeCompany();
    private final Supplier<BankingWorkspaceQuery> queries;
    private boolean settingAccount;
    private long generation;

    CheckbookLedgerPanel(Supplier<BankingWorkspaceQuery> queries)
    {
        this.queries = Objects.requireNonNull(queries);
        root.setId("checkbookLedger");
        root.setPadding(new Insets(8));
        account.setId("checkbookBankAccount");
        account.setAccessibleText("Bank account");
        account.setConverter(new javafx.util.StringConverter<>()
        {
            @Override public String toString(AccountView value)
            {
                return value == null ? "" : value.name() + " · " + value.bank()
                        + (value.active() ? "" : " (inactive)");
            }
            @Override public AccountView fromString(String text) { return null; }
        });
        from.setId("checkbookFrom");
        from.setAccessibleText("From date");
        to.setId("checkbookTo");
        to.setAccessibleText("To date");
        format.install(from);
        format.install(to);
        search.setId("checkbookSearch");
        search.setPromptText("Search payee, memo or check #");
        search.setAccessibleText(search.getPromptText());
        opening.setId("checkbookOpeningBalance");
        ending.setId("checkbookEndingBalance");
        status.setWrapText(true);
        status.setId("checkbookStatus");
        refresh.setId("checkbookRefresh");
        refresh.setOnAction(event -> load());
        account.valueProperty().addListener((observable, previous, next) -> { if (!settingAccount) load(); });
        from.valueProperty().addListener((observable, previous, next) -> load());
        to.valueProperty().addListener((observable, previous, next) -> load());
        search.textProperty().addListener((observable, previous, next) -> filter());

        configureTable();
        var rowActions = RowActions.install(table, this::rowActions);
        var filters = new FlowPane(8, 6, company, new Label("Bank account"), account, new Label("From"), from,
                new Label("To"), to, search, refresh, rowActions);
        filters.setAlignment(Pos.CENTER_LEFT);
        var balances = new FlowPane(14, 6, opening, ending);
        root.setTop(new VBox(8, filters, balances));
        root.setCenter(table);
        var hint = new Label("Double-click a row to view · Right-click for Edit Journal Entry");
        hint.setWrapText(true);
        root.setBottom(new VBox(4, status, configure, hint));
        BorderPane.setMargin(table, new Insets(8, 0, 6, 0));
    }

    private void configureTable()
    {
        table.setId("checkbookLedgerTable");
        table.setPlaceholder(new Label("No transactions in this view."));
        var sorted = new SortedList<>(filtered);
        sorted.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(sorted);
        var balances = group("Balance", "balanceGroup",
                column("Running balance", "balance", 155, CheckbookRow::balance, format::formatMoney, Pos.CENTER_RIGHT),
                column("Net amount", "net", 128, CheckbookRow::net, this::signedMoney, Pos.CENTER_RIGHT));
        balances.textProperty().bind(Bindings.createStringBinding(() ->
                account.getValue() == null ? "Balance" : account.getValue().ledgerName(), account.valueProperty()));
        var dates = group("Transaction", "transaction",
                dateColumn("Date", "date", CheckbookRow::date), dateColumn("Statement date", "statementDate", CheckbookRow::statementDate),
                textColumn("Check / transfer #", "reference", 153, CheckbookRow::reference),
                textColumn("Payee", "payee", 178, CheckbookRow::payee),
                textColumn("Details / notes", "notes", 224, CheckbookRow::notes));
        var allocations = group("Allocation", "allocation",
                textColumn("Budget category", "budget", 154, CheckbookRow::budget),
                textColumn("Fund", "fund", 134, CheckbookRow::fund));
        var reconciliation = group("Reconciliation", "reconciliation", dateColumn("Cleared", "cleared", CheckbookRow::clearedOn));
        table.getColumns().setAll(List.of(balances, dates, allocations, reconciliation));
        table.setRowFactory(ignored -> {
            var row = new TableRow<CheckbookRow>();
            row.setOnMouseClicked(event -> {
                if (event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2 && !row.isEmpty()) view(row.getItem());
            });
            return row;
        });
        table.setOnKeyPressed(event -> {
            var row = table.getSelectionModel().getSelectedItem();
            if (event.getCode() == KeyCode.ENTER && row != null)
            {
                view(row);
                event.consume();
            }
        });
    }

    private void filter()
    {
        String needle = search.getText().strip().toLowerCase(Locale.ROOT);
        filtered.setPredicate(row -> needle.isEmpty() || contains(row.reference(), needle)
                || contains(row.payee(), needle) || contains(row.notes(), needle));
    }

    private static boolean contains(String text, String needle)
    {
        return text != null && text.toLowerCase(Locale.ROOT).contains(needle);
    }

    private void load()
    {
        long request = ++generation;
        var scope = CoaJsonReviewPane.Scope.current();
        var start = from.getValue();
        var end = to.getValue();
        var selected = account.getValue();
        long selectedId = selected == null ? 0 : selected.id();
        rows.clear();
        opening.setText("");
        ending.setText("");
        configure.clear();
        if (start == null || end == null || end.isBefore(start))
        {
            notice("Enter From and To dates with From on or before To.", true);
            return;
        }
        var query = queries.get();
        var companies = UiServiceRegistry.companyAdmin();
        notice("Loading checkbook ledger…", false);
        UiAsync.run("checkbook-ledger", () -> {
            var name = companies.requireActiveCompany(scope.company()).displayName();
            var accounts = query.accounts(scope.company(), end);
            var current = accounts.stream().filter(value -> value.id() == selectedId).findFirst()
                    .orElseGet(() -> accounts.stream().filter(AccountView::active).findFirst()
                            .orElse(accounts.isEmpty() ? null : accounts.get(0)));
            return new Snapshot(name, accounts, current,
                    current == null ? null : query.checkbook(scope.company(), current.id(), start, end));
        }, result -> {
            if (request == generation && scope.currentScope()) display(result);
        }, failure -> {
            if (request == generation && scope.currentScope())
                notice("Could not load checkbook ledger. " + UiErrors.safeMessage(failure), true);
        });
    }

    private void display(Snapshot snapshot)
    {
        company.setText(snapshot.companyName());
        settingAccount = true;
        try
        {
            account.getItems().setAll(snapshot.accounts());
            account.setValue(snapshot.account());
        }
        finally { settingAccount = false; }
        var ledger = snapshot.checkbook();
        if (ledger == null)
        {
            notice("Set up a bank account linked to a ledger account to use the checkbook.", false);
            configure.offer("Open Banking Accounts", () -> DrillThroughCoordinator.openPanelWithContext(AppPanelId.BANKING, "banking:accounts"));
            return;
        }
        opening.setText("Opening balance " + format.formatMoney(ledger.opening()));
        ending.setText("Ending balance " + format.formatMoney(ledger.ending()));
        rows.setAll(ledger.rows());
        notice("", false);
    }

    private void notice(String message, boolean error)
    {
        status.setText(message);
        status.setVisible(!message.isEmpty());
        status.setManaged(status.isVisible());
        ErrorAction.mark(status, error);
    }

    private List<RowActions.Action> rowActions(CheckbookRow row)
    {
        var view = new RowActions.Action("View Journal Entry", () -> view(row));
        if (!UiPermissionGate.allows(ApplicationPermission.BOOKKEEPING_WRITE)) return List.of(view);
        return List.of(view, new RowActions.Action("Edit Journal Entry", () ->
                DrillThroughCoordinator.openTransactionEditorWithContext("Edit transaction Txn #" + row.transactionId())));
    }

    private static void view(CheckbookRow row)
    {
        DrillThroughCoordinator.viewJournalEntry(row.transactionId());
    }

    private String signedMoney(BigDecimal value)
    {
        String sign = value.signum() < 0 ? "−" : value.signum() > 0 ? "+" : "";
        return sign + format.formatMoney(value.abs());
    }

    @SafeVarargs
    private static TableColumn<CheckbookRow, ?> group(String title, String id, TableColumn<CheckbookRow, ?>... columns)
    {
        var group = new TableColumn<CheckbookRow, Object>(title);
        group.setId(id);
        group.getColumns().setAll(List.of(columns));
        return group;
    }

    private TableColumn<CheckbookRow, LocalDate> dateColumn(String title, String id, Function<CheckbookRow, LocalDate> getter)
    {
        return column(title, id, 126, getter, format::formatDate, Pos.CENTER_LEFT);
    }

    private static TableColumn<CheckbookRow, String> textColumn(String title, String id, double width, Function<CheckbookRow, String> getter)
    {
        return column(title, id, width, getter, Function.identity(), Pos.CENTER_LEFT);
    }

    private static <T> TableColumn<CheckbookRow, T> column(String title, String id, double width,
            Function<CheckbookRow, T> getter, Function<T, String> display, Pos alignment)
    {
        var column = new TableColumn<CheckbookRow, T>(title);
        column.setId(id);
        column.setPrefWidth(width);
        column.setCellValueFactory(value -> new ReadOnlyObjectWrapper<>(getter.apply(value.getValue())));
        column.setCellFactory(ignored -> new TableCell<>()
        {
            @Override protected void updateItem(T value, boolean empty)
            {
                super.updateItem(value, empty);
                setAlignment(alignment);
                setText(empty || value == null ? null : display.apply(value));
            }
        });
        return column;
    }

    @Override public String title() { return "Checkbook Ledger"; }
    @Override public Node root() { return root; }
    @Override public void onPanelShown() { load(); }
    @Override public void onPanelClosed() { generation++; }
}
