package org.nonprofitbookkeeping.ui;

import org.nonprofitbookkeeping.service.ImportPreviewService;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/** Creates workspace panels from one shell-owned composition root. */
public final class PanelFactory
{
    private final Map<AppPanelId, Supplier<AppPanel>> factories = new EnumMap<>(AppPanelId.class);

    PanelFactory(WorkspaceServices services)
    {
        Objects.requireNonNull(services, "services");
        registerFactories(
                () -> new DashboardHomePanel(
                        services.dashboardQueryService(),
                        services.context()),
                () -> new AdministrationPanel(
                        services.companySessionController(),
                        services.databaseTransferActions(),
                        services.stateStore()),
                () -> new DiagnosticsPanel(services.diagnosticsQueryService()),
                () -> new ImportPreviewPanel(
                        new ImportPreviewService(),
                        services::sclxImportPreviewService,
                        services::sclxImportCommitService,
                        services.context()::activeCompanyCode,
                        services::bankConfigurationService,
                        services::bankStatementReviewService,
                        services::bankCsvReviewService,
                        services::bankCsvMappingProfileService,
                        services::normalizedBankCsvReviewService));
        factories.put(AppPanelId.BANKING,
                () -> new BankingWorkspacePanel(
                        services::bankingWorkspaceQuery, services::bankReconciliationWorkspace,
                        services::bankConfigurationService, services::transactionEntry,
                        services.context()::activeCompanyCode,
                        () -> services.context().activeDatabasePath().toString(),
                        () -> new BankingPanel(services.bankReviewQueryService(), services.context()::activeCompanyCode),
                        () -> new BankTransactionsPanel(services.ledgerQueryService(), services.bankReviewQueryService(),
                                services.context()::activeCompanyCode, services::bankConfigurationService,
                                services.bankStatementExportActions(), services::reviewedStatementAcceptanceService,
                                services::transactionReferenceDataService)));
        factories.put(AppPanelId.CHECKBOOK_LEDGER, () -> new CheckbookLedgerPanel(services::bankingWorkspaceQuery));

    }

    PanelFactory(CompanySessionController companySessionController)
    {
        Objects.requireNonNull(companySessionController, "companySessionController");
        registerFactories(
                DashboardHomePanel::new,
                () -> new AdministrationPanel(companySessionController),
                DiagnosticsPanel::new,
                ImportPreviewPanel::new);
    }

    PanelFactory()
    {
        registerFactories(
                DashboardHomePanel::new,
                AdministrationPanel::new,
                DiagnosticsPanel::new,
                ImportPreviewPanel::new);
    }

    private void registerFactories(
            Supplier<AppPanel> dashboardFactory,
            Supplier<AppPanel> administrationFactory,
            Supplier<AppPanel> diagnosticsFactory,
            Supplier<AppPanel> importPreviewFactory)
    {
        factories.put(AppPanelId.DASHBOARD, dashboardFactory);
        factories.put(AppPanelId.JOURNAL_PANE, JournalWorkspaceCompliancePanel::new);
        factories.put(AppPanelId.CHECKBOOK_LEDGER, () -> new CheckbookLedgerPanel(UiServiceRegistry::bankingWorkspaceQuery));
        factories.putIfAbsent(AppPanelId.BANKING, BankingWorkspacePanel::new);
        factories.put(AppPanelId.BUDGET_EDITOR, BudgetEditorPanel::new);
        factories.put(AppPanelId.BUDGET_VS_ACTUAL, BudgetVsActualPanel::new);
        factories.put(AppPanelId.BUDGET_CATEGORIES, BudgetCategoriesPanel::new);
        factories.put(AppPanelId.RECOGNITION_ASSISTANT, RecognitionAssistantPanel::new);
        factories.put(AppPanelId.COUNTERPARTIES, CounterpartiesPanel::new);
        factories.put(AppPanelId.MERCHANTS, MerchantsPanel::new);
        factories.put(AppPanelId.MERCHANT_SETTLEMENT_ASSISTANT, MerchantSettlementAssistantPanel::new);
        factories.put(AppPanelId.ASSETS_REGISTER, AssetsRegisterPanel::new);
        factories.put(AppPanelId.DEPRECIATION_RUNS, DepreciationRunsPanel::new);
        factories.put(AppPanelId.INVENTORY, InventoryPanel::new);
        factories.put(AppPanelId.PROPERTY_CUSTODY, PropertyCustodyPanel::new);
        factories.put(AppPanelId.PERIOD_CLOSE_RUNS, PeriodCloseRunsPanel::new);
        factories.put(AppPanelId.IMPORT_PREVIEW, importPreviewFactory);
        factories.put(AppPanelId.APPROVAL_AUDIT, ApprovalAuditPanel::new);
        factories.put(AppPanelId.REPORT_LIBRARY, ReportLibraryPanel::new);
        factories.put(AppPanelId.CHART_OF_ACCOUNTS, ChartOfAccountsInterchangePanel::new);
        factories.put(AppPanelId.FUNDS, FundsPanel::new);
        factories.put(AppPanelId.FUND_TRANSFERS, FundTransfersPanel::new);
        factories.put(AppPanelId.ACTIVITIES, EventsWorkspacePanel::new);
        factories.put(AppPanelId.SETTINGS, administrationFactory);
        factories.put(AppPanelId.DIAGNOSTICS, diagnosticsFactory);
        factories.put(AppPanelId.HELP, HelpPanel::new);
    }

    public EnumSet<AppPanelId> supportedPanelIds()
    {
        EnumSet<AppPanelId> result = EnumSet.copyOf(factories.keySet());
        result.add(AppPanelId.LEDGER_REGISTER);
        result.add(AppPanelId.TXN_EDITOR);
        result.add(AppPanelId.RECONCILIATION_RUNS);
        result.add(AppPanelId.BANK_TRANSACTIONS);
        result.add(AppPanelId.EVENT_ACCOUNTING);
        result.add(AppPanelId.OPENING_CONVERSION);
        return result;
    }

    public AppPanel create(AppPanelId id)
    {
        AppPanelId canonicalId = AppPanelId.canonical(Objects.requireNonNull(id, "id"));
        Supplier<AppPanel> factory = factories.get(canonicalId);
        if (factory == null)
        {
            throw new IllegalArgumentException("Unsupported panel id: " + id);
        }
        AppPanel panel = factory.get();
        prepareProductionPanel(panel, canonicalId);
        if (id == AppPanelId.EVENT_ACCOUNTING && panel instanceof EventsWorkspacePanel events) events.showDestination(id);
        return panel;
    }
    /** Shared production preparation for created panels and injected workflow regression fixtures. */
    static void prepareProductionPanel(AppPanel panel, AppPanelId id)
    {
        AppPanelId canonicalId = AppPanelId.canonical(id);
        CompanyTableStateBinder.applyProductionPanel(panel.root(), canonicalId);
        PanelViewport.prepare(panel.root(), "panel-" + canonicalId.name());
    }
}
