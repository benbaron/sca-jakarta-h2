package org.nonprofitbookkeeping.ui;

import org.nonprofitbookkeeping.service.ApplicationPermission;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.PieChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.nonprofitbookkeeping.service.dashboard.DashboardQueryService;
import org.nonprofitbookkeeping.service.dashboard.DashboardSnapshot;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

/** Database-backed dashboard home rebuilt from the supplied visual reference. */
public final class DashboardHomePanel implements AppPanel
{
    private final Hyperlink periodCloseLink = new Hyperlink();
    private final Label periodState = new Label("Period state unavailable");
    private long loadGeneration;

    private static final int RECENT_TRANSACTION_LIMIT = 25;
    private static final BigDecimal ON_TRACK_TOLERANCE = new BigDecimal("0.05");
    private final DashboardQueryService dashboardQueryService;
    private final Supplier<LocalDate> asOfDateSupplier;
    private final Supplier<String> groupCodeSupplier;
    private final CompanyUiFormat companyFormat;
    private final BorderPane root = new BorderPane();
    private final Label loadMessage = new Label();
    private final Label bookCash = moneyLabel();
    private final Label clearedCash = new Label("Cleared balance not available");
    private final Label cashAsOf = new Label();
    private final Label yearToDateSurplus = moneyLabel();
    private final Label surplusBudget = new Label("Budget not configured");
    private final Label surplusComparison = new Label();
    private final Label receivables = valueLabel();
    private final Label payables = valueLabel();
    private final Label prepaidExpenses = valueLabel();
    private final Label deferredRevenue = valueLabel();
    private final Label otherAssets = valueLabel();
    private final Label otherLiabilities = valueLabel();
    private final Label totalOpenItems = linkValueLabel();
    private final LineChart<Number, Number> cashTrend = createCashTrend();
    private final BarChart<String, Number> surplusBars = createSurplusBars();
    private final PieChart budgetPerformance = new PieChart();
    private final Label budgetPerformanceEmpty = new Label("No authoritative budget targets are configured.");
    private final TableView<DashboardSnapshot.RecentTransaction> recentTransactions = new TableView<>();
    private final TableView<DashboardSnapshot.ReconciliationStatus> reconciliations = new TableView<>();
    private final TableView<DashboardSnapshot.BudgetActual> budgetActuals = new TableView<>();
    private final Hyperlink firstMonthShortcut = new Hyperlink();
    private final Label firstMonthProgress = muted("");
    private final GridPane firstMonthSteps = new GridPane();
    private final Hyperlink firstMonthReports = link("Run first reports", AppPanelId.REPORT_LIBRARY);

    public DashboardHomePanel()
    {
        this(
                UiServiceRegistry.dashboardQuery(),
                ActivePeriodContext::get,
                () -> MainWindow.sharedSessionState().multiCompany().activeCompanyCode(),
                CompanyUiFormat.activeCompany());
        ActivePeriodContext.activeDateProperty().addListener(
                (observable, oldDate, newDate) -> reload());
    }

    DashboardHomePanel(
            DashboardQueryService dashboardQueryService,
            WorkspaceContext workspaceContext)
    {
        this(
                dashboardQueryService,
                workspaceContext::activePeriodDate,
                workspaceContext::activeCompanyCode,
                CompanyUiFormat.activeCompany());
        workspaceContext.activePeriodDateProperty().addListener(
                (observable, oldDate, newDate) -> reload());
        workspaceContext.activeCompanyCodeProperty().addListener(
                (observable, oldCode, newCode) -> reload());
    }

    DashboardHomePanel(
            DashboardQueryService dashboardQueryService,
            Supplier<LocalDate> asOfDateSupplier,
            Supplier<String> groupCodeSupplier)
    {
        this(dashboardQueryService, asOfDateSupplier, groupCodeSupplier,
                new CompanyUiFormat(org.nonprofitbookkeeping.model.CompanyUiPreferences.defaults()));
    }

    DashboardHomePanel(
            DashboardQueryService dashboardQueryService,
            Supplier<LocalDate> asOfDateSupplier,
            Supplier<String> groupCodeSupplier,
            CompanyUiFormat companyFormat)
    {
        this.dashboardQueryService = dashboardQueryService;
        this.asOfDateSupplier = asOfDateSupplier;
        this.groupCodeSupplier = groupCodeSupplier;
        this.companyFormat = companyFormat;
        buildView();
        reload();
    }

    @Override
    public String title()
    {
        return "Dashboard";
    }

    @Override
    public Node root()
    {
        return root;
    }

    @Override
    public java.util.Optional<ApplicationPermission> requiredPermission(AppCommand command)
    {
        return command == AppCommand.NEW_ACTIVE
                ? java.util.Optional.of(ApplicationPermission.BOOKKEEPING_WRITE)
                : java.util.Optional.empty();
    }

    @Override
    public java.util.Set<AppCommand> commandCapabilities()
    {
        return AppPanel.capabilities(AppCommand.NEW_ACTIVE);
    }

    @Override
    public void onNew()
    {
        UiDebug.log("dashboard", "New action requested; opening Journal entry workflow.");
        open(AppPanelId.TXN_EDITOR, "Dashboard: new transaction");
    }

    @Override
    public void onPanelShown()
    {
        reload();
    }

    void reload()
    {
        showLoadMessage("Loading dashboard data…", false);
        periodCloseLink.setDisable(true);
        showFirstMonth(Optional.empty(), "Loading saved milestones…");
        long generation = ++loadGeneration;
        String database = PeriodCloseNavigation.database();
        LocalDate asOfDate = asOfDateSupplier.get();
        String groupCode = groupCodeSupplier.get();
        UiDebug.log("dashboard", "Reload requested for group '" + groupCode
                + "' as of " + asOfDate + " with limit " + RECENT_TRANSACTION_LIMIT + ".");
        UiAsync.run(
                "dashboard-home-load",
                () -> dashboardQueryService.load(groupCode, asOfDate, RECENT_TRANSACTION_LIMIT),
                snapshot ->
                {
                    if (generation != loadGeneration || !database.equals(PeriodCloseNavigation.database())
                            || !java.util.Objects.equals(groupCode, groupCodeSupplier.get())
                            || !java.util.Objects.equals(asOfDate, asOfDateSupplier.get())) return;
                    UiDebug.log("dashboard", "Reload succeeded for group '"
                            + snapshot.organization().code() + "' as of " + snapshot.asOfDate() + ".");
                    applySnapshot(snapshot);
                    showLoadMessage("", false);
                },
                ex -> {
                    if (generation != loadGeneration || !database.equals(PeriodCloseNavigation.database())
                            || !java.util.Objects.equals(groupCode, groupCodeSupplier.get())
                            || !java.util.Objects.equals(asOfDate, asOfDateSupplier.get())) return;
                    UiDebug.log("dashboard", "Reload failed: " + UiErrors.safeMessage(ex));
                    showFirstMonth(Optional.empty(), "Saved milestones could not be loaded.");
                    showLoadMessage(
                            "Dashboard data could not be loaded: " + UiErrors.safeMessage(ex),
                            true);
                });
    }

    void applySnapshot(DashboardSnapshot snapshot)
    {
        UiDebug.log("dashboard", "Applying snapshot with "
                + snapshot.recentTransactions().size() + " recent transaction(s), "
                + snapshot.reconciliations().size() + " reconciliation row(s), "
                + snapshot.budgetActuals().size() + " budget row(s), and open-item authority "
                + (snapshot.openItems().available() ? "available" : "unavailable") + ".");
        var period = snapshot.period();
        boolean available = period.startDate().isPresent() && period.endDate().isPresent();
        periodCloseLink.setDisable(!available);
        if (available)
        {
            LocalDate start = period.startDate().orElseThrow(), end = period.endDate().orElseThrow();
            periodState.setText(companyFormat.formatDate(start) + " through " + companyFormat.formatDate(end)
                    + " · " + displayStatus(period.status()));
            periodCloseLink.setText(periodState.getText() + " · View Close Ranges");
            String context = PeriodCloseNavigation.context(snapshot.organization().code(), null, start, end);
            periodCloseLink.setOnAction(event -> open(AppPanelId.PERIOD_CLOSE_RUNS, context));
        }
        else
        {
            periodState.setText("Period state unavailable");
            periodCloseLink.setText(periodState.getText());
        }
        bookCash.setText(companyFormat.formatMoney(snapshot.bookCash()));
        clearedCash.setText(snapshot.reconciledCash()
                .map(value -> "Reconciled " + companyFormat.formatMoney(value))
                .orElse("Reconciled balance not available"));
        cashAsOf.setText("as of " + companyFormat.formatDate(snapshot.asOfDate()));
        yearToDateSurplus.setText(companyFormat.formatMoney(snapshot.yearToDateSurplus()));

        if (snapshot.openItems().available())
        {
            Map<String, Long> counts = snapshot.openItems().countsByKind();
            receivables.setText(Long.toString(counts.getOrDefault("RECEIVABLE", 0L)));
            payables.setText(Long.toString(counts.getOrDefault("PAYABLE", 0L)));
            prepaidExpenses.setText(Long.toString(counts.getOrDefault("PREPAID_EXPENSE", 0L)));
            deferredRevenue.setText(Long.toString(counts.getOrDefault("DEFERRED_REVENUE", 0L)));
            otherAssets.setText(Long.toString(counts.getOrDefault("OTHER_ASSET", 0L)));
            otherLiabilities.setText(Long.toString(counts.getOrDefault("OTHER_LIABILITY", 0L)));
            totalOpenItems.setText(Long.toString(snapshot.openItems().totalOpenItems()));
        }
        else
        {
            receivables.setText("Not available");
            payables.setText("Not available");
            prepaidExpenses.setText("Not available");
            deferredRevenue.setText("Not available");
            otherAssets.setText("Not available");
            otherLiabilities.setText("Not available");
            totalOpenItems.setText("Not available");
        }

        applyCashTrend(snapshot.recentTransactions());
        applySurplusBars(snapshot.budgetActuals());
        applyBudgetPerformance(snapshot.budgetActuals());
        applyBudgetComparison(snapshot.budgetActuals(), snapshot.yearToDateSurplus());
        recentTransactions.getItems().setAll(snapshot.recentTransactions());
        reconciliations.getItems().setAll(snapshot.reconciliations());
        budgetActuals.getItems().setAll(snapshot.budgetActuals());
        showFirstMonth(snapshot.firstMonth(), "Select a company to see its checklist.");
    }

    private void buildView()
    {
        root.setId("dashboardHomeRoot");
        budgetPerformance.setId("dashboardBudgetPerformanceChart");
        budgetPerformanceEmpty.setId("dashboardBudgetPerformanceEmptyLabel");
        budgetActuals.setId("dashboardBudgetActualsTable");
        surplusBudget.setId("dashboardSurplusBudgetLabel");
        surplusComparison.setId("dashboardSurplusComparisonLabel");
        root.getStyleClass().add("dashboard-home");
        loadMessage.getStyleClass().add("dashboard-message");
        loadMessage.setWrapText(true);
        loadMessage.setManaged(false);
        loadMessage.setVisible(false);
        root.setTop(loadMessage);
        root.setCenter(buildDashboardWorkPanes());
    }

    private Node buildDashboardWorkPanes()
    {
        var workPanes = new WorkPaneTabs("dashboardWorkPanes")
                .addPane("Overview", dashboardPair(cashCard(), surplusCard(), "overview"))
                .addPane("Budget", dashboardPair(budgetPerformanceCard(), budgetActualCard(), "budget"))
                .addPane("Open items / Reconciliation", dashboardPair(openItemsCard(), reconciliationCard(), "operations"))
                .addPane("Recent transactions / Links", dashboardPair(recentTransactionsCard(), quickLinksCard(), "activity"))
                .addPane("First month", firstMonthCard());
        Tab firstMonth = workPanes.getTabs().get(workPanes.getTabs().size() - 1);
        firstMonthShortcut.setId("dashboardFirstMonthShortcut");
        firstMonthShortcut.setWrapText(true);
        firstMonthShortcut.getStyleClass().add("dashboard-footer-link");
        firstMonthShortcut.managedProperty().bind(firstMonthShortcut.visibleProperty());
        firstMonthShortcut.setOnAction(event -> workPanes.getSelectionModel().select(firstMonth));
        return workPanes;
    }

    private SplitPane dashboardPair(Node first, Node second, String key)
    {
        SplitPane pair = new SplitPane(first, second);
        pair.setOrientation(javafx.geometry.Orientation.HORIZONTAL);
        pair.setId("dashboard-" + key + "-split");
        pair.setMinSize(0, 0);
        CompanySplitPaneStateBinder.bind(pair, "dashboard-" + key + "-v2", 0.5);
        return pair;
    }

    private Node cashCard()
    {
        HBox amountRow = new HBox(12, bookCash, cashTrend);
        amountRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(cashTrend, Priority.ALWAYS);
        periodCloseLink.setId("dashboardPeriodCloseLink");
        periodCloseLink.setWrapText(true);
        periodCloseLink.setTooltip(new javafx.scene.control.Tooltip("View overlapping close ranges without changing the active period or reopening."));
        periodCloseLink.visibleProperty().bind(MainWindow.sharedSessionState().periodCloseEnabledProperty());
        periodCloseLink.managedProperty().bind(periodCloseLink.visibleProperty());
        periodState.setId("dashboardPeriodState");
        periodState.setWrapText(true);
        periodState.visibleProperty().bind(periodCloseLink.visibleProperty().not());
        periodState.managedProperty().bind(periodState.visibleProperty());
        VBox body = new VBox(
                8,
                muted("All Bank Accounts"),
                amountRow,
                clearedCash,
                mutedNode(cashAsOf), periodState, periodCloseLink, firstMonthShortcut);
        return card("Cash Balances", body, null);
    }

    private Node surplusCard()
    {
        HBox amountRow = new HBox(12, yearToDateSurplus, surplusBars);
        amountRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(surplusBars, Priority.ALWAYS);
        surplusComparison.getStyleClass().add("dashboard-emphasis");
        VBox body = new VBox(
                8,
                muted("All Funds"),
                amountRow,
                surplusBudget,
                surplusComparison);
        return card("YTD Surplus (Deficit)", body, null);
    }

    private Node budgetPerformanceCard()
    {
        budgetPerformance.setLabelsVisible(false);
        budgetPerformance.setLegendVisible(true);
        budgetPerformance.setPrefHeight(145);
        budgetPerformanceEmpty.setWrapText(true);
        budgetPerformanceEmpty.getStyleClass().add("muted");
        StackPane body = new StackPane(budgetPerformance, budgetPerformanceEmpty);
        return card(
                "Budget Performance",
                new VBox(5, muted("YTD"), body, muted("Based on Budget Categories")),
                null);
    }

    private Node openItemsCard()
    {
        GridPane values = new GridPane();
        values.setHgap(16);
        values.setVgap(8);
        addKeyValue(values, 0, "Receivables", receivables);
        addKeyValue(values, 1, "Payables", payables);
        addKeyValue(values, 2, "Prepaid Expenses", prepaidExpenses);
        addKeyValue(values, 3, "Deferred Revenue", deferredRevenue);
        addKeyValue(values, 4, "Other Assets", otherAssets);
        addKeyValue(values, 5, "Other Liabilities", otherLiabilities);
        Region line = new Region();
        line.getStyleClass().add("dashboard-rule");
        VBox body = new VBox(
                10,
                values,
                line,
                keyValueRow("Total Open Items", totalOpenItems));
        return card("Open Items", body, null);
    }

    private Node recentTransactionsCard()
    {
        configureRecentTransactions();
        Label showing = muted("Showing up to " + RECENT_TRANSACTION_LIMIT + " transactions");
        var rowActions = RowActions.install(recentTransactions, row -> RowActions.journal(row.transactionId()));
        Hyperlink viewJournal = link("View Journal  →", AppPanelId.JOURNAL_PANE);
        return card("Recent Transactions",
                tableAndFooter(recentTransactions, footer(new javafx.scene.layout.FlowPane(8, 6, showing, rowActions), viewJournal)),
                null);
    }

    private Node reconciliationCard()
    {
        configureReconciliations();
        Hyperlink go = link(
                "Go to Banking & Reconciliation  →",
                AppPanelId.RECONCILIATION_RUNS);
        return card("Bank Reconciliation Status",
                tableAndFooter(reconciliations, footer(new Label(), go)),
                null);
    }

    private Node budgetActualCard()
    {
        configureBudgetActuals();
        Hyperlink go = link(
                "View Budget vs Actual Report  →",
                AppPanelId.BUDGET_VS_ACTUAL);
        return card("Budget vs Actual (YTD)",
                tableAndFooter(budgetActuals, footer(new Label(), go)),
                null);
    }

    private Node quickLinksCard()
    {
        VBox links = new VBox(
                9,
                quickLink("▣", "New Transaction", "Record a new transaction", this::onNew),
                quickLink(
                        "▤",
                        "Enter Journal Entry",
                        "Create a manual journal entry",
                        () -> open(AppPanelId.TXN_EDITOR, "Dashboard: journal entry")),
                quickLink(
                        "⇩",
                        "Import SCLX File",
                        "Preview and import an SCLX file",
                        () -> open(AppPanelId.IMPORT_PREVIEW, "Dashboard: SCLX import")),
                quickLink(
                        "✓",
                        "Reconcile Bank Account",
                        "Open reconciliation window",
                        () -> open(AppPanelId.RECONCILIATION_RUNS, "Dashboard: reconciliation")));
        return card("Quick Links", links, null);
    }

    private Node firstMonthCard()
    {
        firstMonthProgress.setId("dashboardFirstMonthProgress");
        firstMonthSteps.setId("dashboardFirstMonthSteps");
        firstMonthSteps.setHgap(14);
        firstMonthSteps.setVgap(5);
        firstMonthReports.setId("dashboardFirstMonthReports");
        firstMonthReports.setWrapText(true);
        firstMonthReports.managedProperty().bind(firstMonthReports.visibleProperty());
        return card("First-month checklist", new VBox(8, firstMonthProgress, firstMonthSteps, firstMonthReports), null);
    }

    private record ChecklistStep(String text, boolean complete, AppPanelId destination, String context) { }

    private void showFirstMonth(Optional<DashboardSnapshot.FirstMonth> checklist, String emptyMessage)
    {
        firstMonthSteps.getChildren().clear();
        firstMonthReports.setVisible(checklist.isPresent());
        firstMonthShortcut.setVisible(false);
        if (checklist.isEmpty())
        {
            firstMonthProgress.setText(emptyMessage);
            return;
        }

        var saved = checklist.orElseThrow();
        var steps = new ArrayList<>(List.of(
                new ChecklistStep("Select an active chart", saved.activeChart(), AppPanelId.CHART_OF_ACCOUNTS, ""),
                new ChecklistStep("Set up at least two posting accounts", saved.postingAccounts(), AppPanelId.CHART_OF_ACCOUNTS, ""),
                new ChecklistStep("Set up an active fund", saved.activeFund(), AppPanelId.FUNDS, "")));
        if (saved.openingReview() != DashboardSnapshot.OpeningReview.NOT_APPLICABLE)
        {
            steps.add(new ChecklistStep("Review opening balances",
                    saved.openingReview() == DashboardSnapshot.OpeningReview.SIGNED_OFF, AppPanelId.OPENING_CONVERSION, ""));
        }
        steps.add(new ChecklistStep("Post a journal entry", saved.postedEntry(), AppPanelId.JOURNAL_PANE,
                saved.postedEntry() ? "" : "Dashboard: new transaction"));
        steps.add(new ChecklistStep("Configure a bank account", saved.configuredBankAccount(), AppPanelId.BANKING, "banking:accounts"));
        steps.add(new ChecklistStep("Complete a bank reconciliation", saved.completedReconciliation(),
                AppPanelId.RECONCILIATION_RUNS, ""));

        int complete = 0;
        for (int index = 0; index < steps.size(); index++)
        {
            ChecklistStep step = steps.get(index);
            String status = step.complete() ? "Done" : "To do";
            firstMonthSteps.add(muted(status), 0, index);
            Hyperlink action = link(step.text(), step.destination(), step.context());
            action.setWrapText(true);
            action.setAccessibleText(step.text() + " · " + status);
            firstMonthSteps.add(action, 1, index);
            if (step.complete()) complete++;
        }
        String progress = complete + " of " + steps.size() + " milestones complete";
        firstMonthProgress.setText(progress);
        firstMonthShortcut.setText("First-month checklist · " + progress);
        firstMonthShortcut.setVisible(complete < steps.size());
    }

    private void configureRecentTransactions()
    {
        recentTransactions.getStyleClass().add("dashboard-table");
        recentTransactions.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        recentTransactions.setPrefHeight(210);
        recentTransactions.setFixedCellSize(28);
        recentTransactions.getColumns().setAll(
                column("Date", row -> companyFormat.formatDate(row.transactionDate()), 85),
                column("Txn #", row -> Long.toString(row.transactionId()), 62),
                column("Description", DashboardSnapshot.RecentTransaction::description, 150),
                column("Account", DashboardSnapshot.RecentTransaction::accountSummary, 150),
                column("Fund", DashboardSnapshot.RecentTransaction::fundSummary, 105),
                column("Debit", row -> amountText(row.debitTotal()), 82),
                column("Credit", row -> amountText(row.creditTotal()), 82),
                column("Balance", row -> optionalAmountText(row.runningBankBalance()), 90),
                column("Affects Bank", row -> mark(row.affectsBank()), 82),
                column("Affects Budget", row -> mark(row.affectsBudget()), 92),
                column("Status", row -> displayStatus(row.status()), 82));
        recentTransactions.setPlaceholder(
                new Label("No transactions through the selected date."));
        recentTransactions.setRowFactory(table ->
        {
            TableRow<DashboardSnapshot.RecentTransaction> row = new TableRow<>();
            row.setOnMouseClicked(event ->
            {
                if (event.getButton() == javafx.scene.input.MouseButton.PRIMARY && event.getClickCount() == 2 && !row.isEmpty())
                {
                    DrillThroughCoordinator.openLedgerWithContext(
                            "Dashboard transaction id: " + row.getItem().transactionId());
                }
            });
            return row;
        });
    }

    private void configureReconciliations()
    {
        reconciliations.getStyleClass().add("dashboard-table");
        reconciliations.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        reconciliations.setPrefHeight(155);
        reconciliations.setFixedCellSize(28);
        reconciliations.getColumns().setAll(
                column(
                        "Bank Account",
                        DashboardSnapshot.ReconciliationStatus::bankAccount,
                        150),
                column(
                        "Statement Date",
                        row -> companyFormat.formatDate(row.statementEndingOn()),
                        100),
                column(
                        "Status",
                        row -> displayStatus(row.status()),
                        100),
                column(
                        "Difference",
                        row -> companyFormat.formatMoney(row.differenceAmount()),
                        90));
        reconciliations.setPlaceholder(
                new Label("No current reconciliation sessions for the active organization."));
    }

    private void configureBudgetActuals()
    {
        budgetActuals.getStyleClass().add("dashboard-table");
        budgetActuals.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        budgetActuals.setPrefHeight(155);
        budgetActuals.setFixedCellSize(28);
        budgetActuals.getColumns().setAll(
                column("Category", DashboardHomePanel::budgetCategoryLabel, 145),
                column("Budget", row -> optionalAmountText(row.budget()), 90),
                column("Actual", row -> companyFormat.formatMoney(row.actual()), 90),
                column("Variance", row -> optionalAmountText(row.variance()), 90),
                column("%", row -> percentText(row.performancePercent()), 55));
        budgetActuals.setPlaceholder(
                new Label("No posted budget-category activity through the selected date."));
    }

    private void applyCashTrend(List<DashboardSnapshot.RecentTransaction> transactions)
    {
        List<DashboardSnapshot.RecentTransaction> chronological = new ArrayList<>(transactions);
        Collections.reverse(chronological);
        XYChart.Series<Number, Number> series = new XYChart.Series<>();
        int index = 0;
        for (DashboardSnapshot.RecentTransaction transaction : chronological)
        {
            if (transaction.runningBankBalance().isPresent())
            {
                series.getData().add(new XYChart.Data<>(
                        index++,
                        transaction.runningBankBalance().orElseThrow()));
            }
        }
        cashTrend.getData().setAll(series);
        cashTrend.setVisible(!series.getData().isEmpty());
        cashTrend.setManaged(!series.getData().isEmpty());
    }

    private void applySurplusBars(List<DashboardSnapshot.BudgetActual> actuals)
    {
        XYChart.Series<String, Number> series = new XYChart.Series<>();
        actuals.stream().limit(6).forEach(row -> series.getData().add(
                new XYChart.Data<>(row.categoryCode(), row.actual())));
        surplusBars.getData().setAll(series);
        surplusBars.setVisible(!series.getData().isEmpty());
        surplusBars.setManaged(!series.getData().isEmpty());
    }

    private void applyBudgetPerformance(List<DashboardSnapshot.BudgetActual> actuals)
    {
        long onTrack = 0;
        long under = 0;
        long over = 0;
        for (DashboardSnapshot.BudgetActual row : actuals)
        {
            if (row.budget().isEmpty())
            {
                continue;
            }
            BigDecimal budget = row.budget().orElseThrow();
            BigDecimal denominator = budget.abs().compareTo(BigDecimal.ZERO) == 0
                    ? BigDecimal.ONE
                    : budget.abs();
            BigDecimal variance = row.actual().subtract(budget);
            BigDecimal ratio = variance.abs().divide(
                    denominator,
                    8,
                    RoundingMode.HALF_UP);
            if (ratio.compareTo(ON_TRACK_TOLERANCE) <= 0)
            {
                onTrack++;
            }
            else if (variance.signum() < 0)
            {
                under++;
            }
            else
            {
                over++;
            }
        }

        List<PieChart.Data> slices = new ArrayList<>();
        if (onTrack > 0)
        {
            slices.add(new PieChart.Data("On Track", onTrack));
        }
        if (under > 0)
        {
            slices.add(new PieChart.Data("Under", under));
        }
        if (over > 0)
        {
            slices.add(new PieChart.Data("Over", over));
        }
        budgetPerformance.setData(FXCollections.observableArrayList(slices));
        boolean empty = slices.isEmpty();
        budgetPerformance.setManaged(!empty);
        budgetPerformance.setVisible(!empty);
        budgetPerformanceEmpty.setManaged(empty);
        budgetPerformanceEmpty.setVisible(empty);
    }

    private void applyBudgetComparison(
            List<DashboardSnapshot.BudgetActual> actuals,
            BigDecimal surplus)
    {
        BigDecimal totalBudget = actuals.stream()
                .map(DashboardSnapshot.BudgetActual::budget)
                .flatMap(Optional::stream)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (totalBudget.compareTo(BigDecimal.ZERO) == 0)
        {
            surplusBudget.setText("Budget not configured");
            surplusComparison.setText("");
            return;
        }
        surplusBudget.setText("Budget " + companyFormat.formatMoney(totalBudget));
        BigDecimal percent = surplus
                .divide(totalBudget.abs(), 4, RoundingMode.HALF_UP)
                .multiply(new BigDecimal("100"));
        surplusComparison.setText(
                percent.setScale(1, RoundingMode.HALF_UP) + "% vs Budget");
    }

    private static LineChart<Number, Number> createCashTrend()
    {
        NumberAxis xAxis = new NumberAxis();
        NumberAxis yAxis = new NumberAxis();
        xAxis.setForceZeroInRange(false);
        yAxis.setForceZeroInRange(false);
        xAxis.setOpacity(0.0);
        yAxis.setOpacity(0.0);
        LineChart<Number, Number> chart = new LineChart<>(xAxis, yAxis);
        chart.setAnimated(false);
        chart.setLegendVisible(false);
        chart.setCreateSymbols(false);
        chart.setPrefSize(115, 70);
        chart.setMinSize(80, 55);
        chart.getStyleClass().add("dashboard-sparkline");
        return chart;
    }

    private static BarChart<String, Number> createSurplusBars()
    {
        CategoryAxis xAxis = new CategoryAxis();
        NumberAxis yAxis = new NumberAxis();
        xAxis.setOpacity(0.0);
        yAxis.setOpacity(0.0);
        BarChart<String, Number> chart = new BarChart<>(xAxis, yAxis);
        chart.setAnimated(false);
        chart.setLegendVisible(false);
        chart.setCategoryGap(2.0);
        chart.setBarGap(1.0);
        chart.setPrefSize(115, 70);
        chart.setMinSize(80, 55);
        chart.getStyleClass().add("dashboard-mini-bars");
        return chart;
    }

    private static VBox card(String titleText, Node content, Node footer)
    {
        Label title = new Label(titleText);
        title.getStyleClass().add("dashboard-card-title");
        VBox box = new VBox(8, title, content);
        box.getStyleClass().add("dashboard-card");
        box.setMinWidth(0);
        VBox.setVgrow(content, Priority.ALWAYS);
        if (footer != null)
        {
            box.getChildren().add(footer);
        }
        return box;
    }

    private static HBox footer(Node left, Node right)
    {
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox footer = new HBox(8, left, spacer, right);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.getStyleClass().add("dashboard-card-footer");
        return footer;
    }

    private static Node tableAndFooter(TableView<?> table, Node footer)
    {
        BorderPane region = new BorderPane(table);
        region.setBottom(footer);
        region.setMinSize(0, 0);
        return region;
    }

    private static HBox quickLink(
            String glyph,
            String title,
            String detail,
            Runnable action)
    {
        Label icon = new Label(glyph);
        icon.getStyleClass().add("dashboard-quick-icon");
        Label heading = new Label(title);
        heading.getStyleClass().add("dashboard-link-title");
        VBox text = new VBox(1, heading, muted(detail));
        HBox link = new HBox(10, icon, text);
        link.setAlignment(Pos.CENTER_LEFT);
        link.getStyleClass().add("dashboard-quick-link");
        link.setOnMouseClicked(event -> action.run());
        return link;
    }

    private static void addKeyValue(
            GridPane grid,
            int row,
            String key,
            Label value)
    {
        grid.add(new Label(key), 0, row);
        grid.add(value, 1, row);
        GridPane.setHalignment(value, javafx.geometry.HPos.RIGHT);
    }

    private static HBox keyValueRow(String key, Label value)
    {
        Label keyLabel = new Label(key);
        keyLabel.getStyleClass().add("dashboard-link-title");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        return new HBox(8, keyLabel, spacer, value);
    }

    private static Hyperlink link(String text, AppPanelId panelId)
    {
        return link(text, panelId, "Dashboard link: " + text);
    }

    private static Hyperlink link(String text, AppPanelId panelId, String context)
    {
        Hyperlink link = new Hyperlink(text);
        link.getStyleClass().add("dashboard-footer-link");
        link.setOnAction(event -> open(panelId, context));
        return link;
    }

    private static void open(AppPanelId panelId, String context)
    {
        UiDebug.log("dashboard", "Opening " + panelId + " with context '" + context + "'.");
        DrillThroughCoordinator.openPanelWithContext(panelId, context);
    }

    private static <T> TableColumn<T, String> column(
            String title,
            Function<T, String> value,
            double prefWidth)
    {
        TableColumn<T, String> column = new TableColumn<>(title);
        column.setCellValueFactory(
                cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        column.setPrefWidth(prefWidth);
        return column;
    }

    private static Label moneyLabel()
    {
        Label label = new Label("$0.00");
        label.getStyleClass().add("dashboard-money");
        return label;
    }

    private static Label valueLabel()
    {
        Label label = new Label("0");
        label.getStyleClass().add("dashboard-value");
        return label;
    }

    private static Label linkValueLabel()
    {
        Label label = valueLabel();
        label.getStyleClass().add("dashboard-link-value");
        return label;
    }

    private static Label muted(String text)
    {
        Label label = new Label(text);
        label.getStyleClass().add("muted");
        label.setWrapText(true);
        return label;
    }

    private static Node mutedNode(Label label)
    {
        label.getStyleClass().add("muted");
        return label;
    }

    private static String budgetCategoryLabel(DashboardSnapshot.BudgetActual row)
    {
        return row.categoryCode() == null || row.categoryCode().isBlank()
                ? row.categoryName()
                : row.categoryCode() + " " + row.categoryName();
    }

    private String amountText(BigDecimal value)
    {
        return value == null || value.compareTo(BigDecimal.ZERO) == 0
                ? ""
                : companyFormat.formatMoney(value);
    }

    private String optionalAmountText(Optional<BigDecimal> value)
    {
        return value == null || value.isEmpty()
                ? "—"
                : companyFormat.formatMoney(value.orElseThrow());
    }

    private static String percentText(Optional<BigDecimal> value)
    {
        return value == null || value.isEmpty()
                ? "—"
                : value.orElseThrow().setScale(1, RoundingMode.HALF_UP) + "%";
    }

    private static String mark(boolean value)
    {
        return value ? "✓" : "";
    }

    private static String displayStatus(String status)
    {
        if (status == null || status.isBlank())
        {
            return "";
        }
        if (status.equalsIgnoreCase("ENTERED"))
        {
            return "● Posted";
        }
        String lower = status.toLowerCase().replace('_', ' ');
        String display = Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
        return "● " + display;
    }

    private void showLoadMessage(String message, boolean error)
    {
        loadMessage.setText(message == null ? "" : message);
        loadMessage.getStyleClass().remove("dashboard-message-error");
        if (error)
        {
            loadMessage.getStyleClass().add("dashboard-message-error");
        }
        boolean visible = message != null && !message.isBlank();
        loadMessage.setManaged(visible);
        loadMessage.setVisible(visible);
    }
}
