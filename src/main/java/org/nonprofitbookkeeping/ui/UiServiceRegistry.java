package org.nonprofitbookkeeping.ui;

import org.nonprofitbookkeeping.interchange.coa.ChartOfAccountsJsonImportService;
import org.nonprofitbookkeeping.interchange.sclx.SclxCoreSnapshotQueryService;
import org.nonprofitbookkeeping.interchange.sclx.SclxFileExportService;
import org.nonprofitbookkeeping.interchange.sclx.SclxImportPreviewService;
import org.nonprofitbookkeeping.interchange.sclx.SclxImportCommitService;
import org.nonprofitbookkeeping.interchange.bank.BankCsvMappingProfileService;
import org.nonprofitbookkeeping.interchange.bank.BankCsvReviewService;
import org.nonprofitbookkeeping.interchange.bank.BankReviewQueryService;
import org.nonprofitbookkeeping.interchange.bank.BankStatementCsvExportService;
import org.nonprofitbookkeeping.interchange.bank.BankStatementOfxExportService;
import org.nonprofitbookkeeping.interchange.bank.BankStatementReviewService;
import org.nonprofitbookkeeping.interchange.bank.NormalizedBankCsvReviewService;
import org.nonprofitbookkeeping.persistence.DatabaseLocationService;
import org.nonprofitbookkeeping.persistence.DatabaseTransferService;
import org.nonprofitbookkeeping.persistence.Jpa;
import org.nonprofitbookkeeping.repository.JdbcCompanyUiPreferenceRepository;
import org.nonprofitbookkeeping.repository.JdbcPeriodCloseRunRepository;
import org.nonprofitbookkeeping.repository.JdbcReconciliationRunRepository;
import org.nonprofitbookkeeping.repository.PeriodCloseRunRepository;
import org.nonprofitbookkeeping.repository.ReconciliationRunRepository;
import org.nonprofitbookkeeping.report.SemanticAccountingReportQueryService;
import org.nonprofitbookkeeping.report.AssetInventoryReportQueryService;
import org.nonprofitbookkeeping.report.ReportExecutionService;
import org.nonprofitbookkeeping.report.ReportPresentationMetadata;
import org.nonprofitbookkeeping.service.AccountAdminService;
import org.nonprofitbookkeeping.service.ChartAdminService;
import org.nonprofitbookkeeping.service.AccountLookupService;
import org.nonprofitbookkeeping.service.ActivityAdminService;
import org.nonprofitbookkeeping.service.ActivityLookupService;
import org.nonprofitbookkeeping.service.AuthenticationService;
import org.nonprofitbookkeeping.service.AuditHistoryService;
import org.nonprofitbookkeeping.service.AuthorizationGuard;
import org.nonprofitbookkeeping.service.BankConfigurationService;
import org.nonprofitbookkeeping.service.BankReconciliationWorkspaceService;
import org.nonprofitbookkeeping.service.BudgetCategoryAdminService;
import org.nonprofitbookkeeping.service.CounterpartyAdminService;
import org.nonprofitbookkeeping.service.MerchantAdminService;
import org.nonprofitbookkeeping.service.NmrPolicyService;
import org.nonprofitbookkeeping.service.OpeningConversionService;
import org.nonprofitbookkeeping.service.FundTransferService;
import org.nonprofitbookkeeping.service.BudgetCategoryLookupService;
import org.nonprofitbookkeeping.service.BudgetPlanService;
import org.nonprofitbookkeeping.service.CompanyAdminService;
import org.nonprofitbookkeeping.service.CompanyOwnershipService;
import org.nonprofitbookkeeping.service.CompanyView;
import org.nonprofitbookkeeping.service.CompanyUiPreferencesService;
import org.nonprofitbookkeeping.service.CoaCsvImportService;
import org.nonprofitbookkeeping.service.DatabaseAdministrationService;
import org.nonprofitbookkeeping.service.DiagnosticsQueryService;
import org.nonprofitbookkeeping.service.EventAccountingQueryService;
import org.nonprofitbookkeeping.service.FinancialReportService;
import org.nonprofitbookkeeping.service.FinancialReportDisplayFormat;
import org.nonprofitbookkeeping.service.FixedAssetService;
import org.nonprofitbookkeeping.service.FundAdminService;
import org.nonprofitbookkeeping.service.FundBalanceService;
import org.nonprofitbookkeeping.service.FundLookupService;
import org.nonprofitbookkeeping.service.InventoryService;
import org.nonprofitbookkeeping.service.PropertyCustodyService;
import org.nonprofitbookkeeping.service.LedgerQueryService;
import org.nonprofitbookkeeping.service.PeriodCloseRangeService;
import org.nonprofitbookkeeping.service.PeriodCloseService;
import org.nonprofitbookkeeping.service.ReconciliationComparisonService;
import org.nonprofitbookkeeping.service.ReconciliationService;
import org.nonprofitbookkeeping.service.ReviewedStatementAcceptanceService;
import org.nonprofitbookkeeping.service.SampleCompanyService;
import org.nonprofitbookkeeping.service.SupplementalOpenItemQueryService;
import org.nonprofitbookkeeping.service.SupplementalRecognitionService;
import org.nonprofitbookkeeping.service.SecurityAdminService;
import org.nonprofitbookkeeping.service.SecurityBootstrapService;
import org.nonprofitbookkeeping.service.TransactionEntryService;
import org.nonprofitbookkeeping.service.TransactionCorrectionService;
import org.nonprofitbookkeeping.service.TransactionReferenceDataService;
import org.nonprofitbookkeeping.service.UserAdminService;
import org.nonprofitbookkeeping.service.dashboard.DashboardQueryService;
import org.nonprofitbookkeeping.service.dashboard.JpaDashboardQueryService;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/** Lightweight service wiring for JavaFX runtime without CDI bootstrap. */
public final class UiServiceRegistry
{
    private static final Object LOCK = new Object();

    private static ServiceBundle services;
    private static RuntimeException lastInitializationFailure;

    private UiServiceRegistry()
    {
    }

    public static AccountLookupService accountLookup() { return services().accountLookup(); }
    public static FundLookupService fundLookup() { return services().fundLookup(); }
    public static BudgetCategoryLookupService budgetCategoryLookup() { return services().budgetCategoryLookup(); }
    public static ActivityLookupService activityLookup() { return services().activityLookup(); }
    public static EventAccountingQueryService eventAccounting()
    {
        return new EventAccountingQueryService(services().jpa(), UiServiceRegistry::activeCompanyCode);
    }
    public static AccountAdminService accountAdmin() { return services().accountAdmin(); }
    public static ChartAdminService chartAdmin()
    {
        ServiceBundle current = services();
        String company = activeCompanyCode();
        return new ChartAdminService(current.jpa(), () -> company, current.authorizationGuard());
    }
    static java.util.function.Supplier<ChartOfAccountsPanel.ChartData> chartDataLoader()
    {
        ServiceBundle current = services();
        String companyCode = activeCompanyCode();
        var companyAdmin = new CompanyAdminService(current.jpa());
        var lookup = new AccountLookupService(current.jpa(), () -> companyCode);
        return () ->
        {
            var company = companyAdmin.requireActiveCompany(companyCode);
            return new ChartOfAccountsPanel.ChartData(company.id(),companyAdmin.listCompanyCharts(company.id()),
                    lookup.listAllCompanyAccountsForMaintenance());
        };
    }
    public static CoaCsvImportService coaCsvImport()
    {
        ServiceBundle current = services();
        return new CoaCsvImportService(
                current.jpa(), UiServiceRegistry::activeCompanyCode, current.authorizationGuard());
    }
    public static ChartOfAccountsJsonImportService coaJsonImport()
    {
        ServiceBundle current = services();
        return new ChartOfAccountsJsonImportService(
                current.jpa(), UiServiceRegistry::activeCompanyCode, current.authorizationGuard());
    }
    public static FundAdminService fundAdmin() { return services().fundAdmin(); }
    public static ActivityAdminService activityAdmin() { return services().activityAdmin(); }
    public static CounterpartyAdminService counterpartyAdmin() { return services().counterpartyAdmin(); }
    public static FundTransferService fundTransfers() { return services().fundTransfers(); }
    public static MerchantAdminService merchantAdmin() { return services().merchantAdmin(); }
    public static NmrPolicyService nmrPolicies() { return services().nmrPolicies(); }
    public static OpeningConversionService openingConversion()
    {
        ServiceBundle current = services();
        String company = activeCompanyCode();
        return new OpeningConversionService(
                current.jpa(), () -> company, current.authorizationGuard());
    }
    public static BudgetCategoryAdminService budgetCategoryAdmin() { return services().budgetCategoryAdmin(); }
    public static BudgetPlanService budgetPlan() { return services().budgetPlan(); }
    public static BankConfigurationService bankConfiguration() { return services().bankConfiguration(); }
    public static BankStatementReviewService bankStatementReview()
    {
        ServiceBundle current = services();
        return new BankStatementReviewService(current.jpa(), current.authorizationGuard());
    }
    public static BankCsvReviewService bankCsvReview()
    {
        ServiceBundle current = services();
        return new BankCsvReviewService(current.jpa(), current.authorizationGuard());
    }
    public static BankCsvMappingProfileService bankCsvMappingProfiles()
    {
        ServiceBundle current = services();
        return new BankCsvMappingProfileService(current.jpa(), current.authorizationGuard());
    }
    public static NormalizedBankCsvReviewService normalizedBankCsvReview()
    {
        ServiceBundle current = services();
        return new NormalizedBankCsvReviewService(current.jpa(), current.authorizationGuard());
    }
    public static BankReviewQueryService bankReviewQuery()
    {
        return new BankReviewQueryService(services().jpa());
    }
    public static BankStatementCsvExportService bankStatementCsvExport(Path activeDatabasePath)
    {
        Path fixedDatabasePath = Objects.requireNonNull(activeDatabasePath, "activeDatabasePath")
                .toAbsolutePath()
                .normalize();
        return new BankStatementCsvExportService(services().jpa(), () -> fixedDatabasePath);
    }
    public static BankStatementOfxExportService bankStatementOfxExport(Path activeDatabasePath)
    {
        Path fixedDatabasePath = Objects.requireNonNull(activeDatabasePath, "activeDatabasePath")
                .toAbsolutePath()
                .normalize();
        return new BankStatementOfxExportService(services().jpa(), () -> fixedDatabasePath);
    }
    public static FixedAssetService fixedAssets() { return services().fixedAssets(); }
    public static InventoryService inventory() { return services().inventory(); }
    public static PropertyCustodyService propertyCustody()
    {
        ServiceBundle current = services();
        return new PropertyCustodyService(current.jpa(), UiServiceRegistry::activeCompanyCode,
                current.authorizationGuard());
    }
    static org.nonprofitbookkeeping.interchange.sclx.CompanyCloneService companyClone()
    {
        ServiceBundle current = services();
        return new org.nonprofitbookkeeping.interchange.sclx.CompanyCloneService(current.jpa(), current.authorizationGuard());
    }

    public static CompanyAdminService companyAdmin() { return services().companyAdmin(); }
    public static CompanyOwnershipService companyOwnership()
    {
        ServiceBundle current = services();
        return new CompanyOwnershipService(current.jpa(), current.authorizationGuard());
    }
    public static DatabaseAdministrationService databaseAdministration(DatabaseTransferService transferService)
    {
        Objects.requireNonNull(transferService, "transferService");
        return new DatabaseAdministrationService(
                transferService,
                () -> services().authorizationGuard());
    }
    public static CompanyUiPreferencesService companyUiPreferences()
    {
        ServiceBundle current = services();
        return new CompanyUiPreferencesService(
                new JdbcCompanyUiPreferenceRepository(UiDataSources.forCurrentSessionDatabase()),
                current.authorizationGuard());
    }
    public static UserAdminService userAdmin() { return services().userAdmin(); }
    public static AuthenticationService authentication() { return new AuthenticationService(services().jpa()); }
    /** @return the plugin manager guarded by the active authenticated session */
    static org.nonprofitbookkeeping.report.ReportPluginStore reportPluginStore()
    {
        return new org.nonprofitbookkeeping.report.ReportPluginStore(services().authorizationGuard());
    }

    public static SecurityAdminService securityAdmin()
    {
        ServiceBundle current = services();
        return new SecurityAdminService(current.jpa(), current.authorizationGuard());
    }
    public static SecurityBootstrapService securityBootstrap() { return new SecurityBootstrapService(services().jpa()); }
    public static FundBalanceService fundBalance() { return services().fundBalance(); }
    public static LedgerQueryService ledgerQuery() { return services().ledgerQuery(); }
    public static TransactionEntryService transactionEntry() { return services().transactionEntry(); }
    public static org.nonprofitbookkeeping.service.CheckExceptionService checkExceptions()
    {
        ServiceBundle current = services();
        String companyCode = activeCompanyCode();
        return new org.nonprofitbookkeeping.service.CheckExceptionService(
                current.jpa(), () -> companyCode, current.authorizationGuard());
    }

    public static org.nonprofitbookkeeping.service.ExchequerImportService exchequerImport(String companyCode)
    {
        ServiceBundle current = services();
        return new org.nonprofitbookkeeping.service.ExchequerImportService(current.jpa(), companyCode,
                current.authorizationGuard());
    }

    public static TransactionReferenceDataService exchequerReferences(String companyCode)
    {
        return new TransactionReferenceDataService(services().jpa(), () -> companyCode);
    }

    public static TransactionCorrectionService transactionCorrection() { return services().transactionCorrection(); }
    public static TransactionReferenceDataService transactionReferenceData() { return services().transactionReferenceData(); }
    public static ReviewedStatementAcceptanceService reviewedStatementAcceptance()
    {
        ServiceBundle current = services();
        return new ReviewedStatementAcceptanceService(
                current.jpa(), current.transactionEntry(), UiServiceRegistry::activeCompanyCode,
                current.authorizationGuard());
    }
    public static SampleCompanyService sampleCompany() { return services().sampleCompany(); }
    public static FinancialReportService financialReports() { return services().financialReports(); }

    static ReportExecutionService reportLibraryExecution(
            String company, FinancialReportDisplayFormat format, ReportPresentationMetadata metadata)
    {
        var jpa = services().jpa();
        return new ReportExecutionService(new FinancialReportService(jpa, () -> company), format,
                new SemanticAccountingReportQueryService(jpa, () -> company),
                new AssetInventoryReportQueryService(jpa, () -> company),
                new SupplementalOpenItemQueryService(jpa, () -> company), metadata);
    }

    public static org.nonprofitbookkeeping.service.CoreAccountingPacketService coreAccountingPacket()
    {
        Path database = DatabaseLocationService.resolveDatabasePath(
                MainWindow.sharedSessionState().databaseSelection().activeDatabasePath());
        String company = activeCompanyCode();
        return new org.nonprofitbookkeeping.service.CoreAccountingPacketService(
                () -> database, () -> company, services().authorizationGuard());
    }

    public static org.nonprofitbookkeeping.service.CloseReviewEvidenceService closeReviewEvidence()
    {
        ServiceBundle bundle = services();
        String company = activeCompanyCode();
        var packet = coreAccountingPacket();
        return new org.nonprofitbookkeeping.service.CloseReviewEvidenceService(
                bundle.jpa(), () -> company, () -> packet, bundle.authorizationGuard());
    }
    public static SemanticAccountingReportQueryService semanticAccountingReports()
    {
        return new SemanticAccountingReportQueryService(
                services().jpa(), UiServiceRegistry::activeCompanyCode);
    }
    public static AssetInventoryReportQueryService assetInventoryReports()
    {
        return new AssetInventoryReportQueryService(
                services().jpa(), UiServiceRegistry::activeCompanyCode);
    }
    public static SupplementalOpenItemQueryService supplementalOpenItems()
    {
        return new SupplementalOpenItemQueryService(
                services().jpa(), UiServiceRegistry::activeCompanyCode);
    }
    public static SupplementalRecognitionService supplementalRecognition()
    {
        ServiceBundle current = services();
        return new SupplementalRecognitionService(
                current.jpa(), UiServiceRegistry::activeCompanyCode, current.transactionEntry());
    }
    public static org.nonprofitbookkeeping.service.MerchantSettlementAssistantService merchantSettlementAssistant()
    {
        ServiceBundle current = services();
        return new org.nonprofitbookkeeping.service.MerchantSettlementAssistantService(
                current.jpa(), UiServiceRegistry::activeCompanyCode, current.transactionEntry());
    }
    public static DashboardQueryService dashboardQuery() { return services().dashboardQuery(); }
    public static SclxFileExportService sclxFileExport(String companyCode, Path activeDatabasePath)
    {
        String fixedCompanyCode = Objects.requireNonNull(companyCode, "companyCode").strip();
        if (fixedCompanyCode.isBlank())
        {
            throw new IllegalArgumentException("companyCode must not be blank");
        }
        Path fixedDatabasePath = Objects.requireNonNull(activeDatabasePath, "activeDatabasePath")
                .toAbsolutePath()
                .normalize();
        ServiceBundle current = services();
        return new SclxFileExportService(
                new SclxCoreSnapshotQueryService(current.jpa(), () -> fixedCompanyCode),
                () -> fixedDatabasePath);
    }
    static org.nonprofitbookkeeping.interchange.sclx.SetupDataTransfer setupDataTransfer(CoaJsonReviewPane.Scope scope)
    {
        ServiceBundle current = services();
        return new org.nonprofitbookkeeping.interchange.sclx.SetupDataTransfer(
                current.jpa(), current.authorizationGuard(), scope.company(), Path.of(scope.database()));
    }

    public static SclxImportPreviewService sclxImportPreview()
    {
        return sclxImportPreview(activeCompanyCode());
    }
    public static SclxImportPreviewService sclxImportPreview(String companyCode)
    {
        String fixedCompanyCode = Objects.requireNonNull(companyCode, "companyCode").strip();
        if (fixedCompanyCode.isBlank())
        {
            throw new IllegalArgumentException("companyCode must not be blank");
        }
        return new SclxImportPreviewService(services().jpa(), () -> fixedCompanyCode);
    }
    public static SclxImportCommitService sclxImportCommit(String companyCode)
    {
        String fixedCompanyCode = Objects.requireNonNull(companyCode, "companyCode").strip();
        if (fixedCompanyCode.isBlank())
        {
            throw new IllegalArgumentException("companyCode must not be blank");
        }
        ServiceBundle current = services();
        return new SclxImportCommitService(
                current.jpa(), () -> fixedCompanyCode, current.authorizationGuard());
    }
    public static org.nonprofitbookkeeping.service.BankingWorkspaceQuery bankingWorkspaceQuery()
    {
        return new org.nonprofitbookkeeping.service.BankingWorkspaceQuery(services().jpa());
    }

    public static BankReconciliationWorkspaceService bankReconciliationWorkspace() { return services().bankReconciliationWorkspace(); }
    public static PeriodCloseRangeService periodCloseRangeService() { return services().periodCloseRangeService(); }
    public static AuditHistoryService auditHistory() { return services().auditHistory(); }
    public static DiagnosticsQueryService diagnosticsQuery()
    {
        ServiceBundle current = services();
        return new DiagnosticsQueryService(
                UiDataSources.forCurrentSessionDatabase(),
                current.accountLookup(),
                current.fundLookup(),
                UiServiceRegistry::activeCompanyCode,
                () -> DatabaseLocationService.resolveDatabasePath(
                        MainWindow.sharedSessionState().databaseSelection().activeDatabasePath()));
    }

    private static ServiceBundle services()
    {
        ServiceBundle current = services;
        if (current != null)
        {
            return current;
        }
        synchronized (LOCK)
        {
            if (services != null)
            {
                return services;
            }
            if (lastInitializationFailure != null)
            {
                System.err.println("[NPBK] Previous UiServiceRegistry initialization failure will be rethrown.");
                lastInitializationFailure.printStackTrace(System.err);
                throw lastInitializationFailure;
            }
            try
            {
                System.err.println("[NPBK] UiServiceRegistry initializing services.");
                services = buildServices(defaultJpa());
                System.err.println("[NPBK] UiServiceRegistry services initialized.");
                return services;
            }
            catch (RuntimeException ex)
            {
                lastInitializationFailure = ex;
                System.err.println("[NPBK] UiServiceRegistry service initialization failed: "
                        + ex.getClass().getName() + ": " + ex.getMessage());
                ex.printStackTrace(System.err);
                throw ex;
            }
        }
    }

    private static Jpa defaultJpa()
    {
        Path databasePath = DatabaseLocationService.resolveDatabasePath(
                MainWindow.sharedSessionState().databaseSelection().activeDatabasePath());
        System.err.println("[NPBK] UiServiceRegistry selected database path: " + databasePath.toAbsolutePath());
        try
        {
            return new Jpa(databasePath);
        }
        catch (RuntimeException ex)
        {
            throw new IllegalStateException("Could not initialize services for selected database "
                    + databasePath.toAbsolutePath() + ". Underlying error: " + ex.getMessage(), ex);
        }
    }

    private static ServiceBundle buildServices(Jpa jpa)
    {
        System.err.println("[NPBK] Building UI service bundle.");
        AuthorizationGuard authorizationGuard = new AuthorizationGuard(
                jpa,
                ApplicationSessionContext.sharedSessionState()::authenticatedUser);
        TransactionEntryService transactionEntry = new TransactionEntryService(
                jpa, UiServiceRegistry::activeCompanyCode, authorizationGuard);
        TransactionCorrectionService transactionCorrection = new TransactionCorrectionService(
                jpa, UiServiceRegistry::activeCompanyCode, authorizationGuard);
        PeriodCloseRangeService periodCloseRange = new PeriodCloseRangeService(jpa, authorizationGuard);
        return new ServiceBundle(
                jpa,
                authorizationGuard,
                new AccountLookupService(jpa, UiServiceRegistry::activeCompanyCode),
                new FundLookupService(jpa, UiServiceRegistry::activeCompanyCode),
                new BudgetCategoryLookupService(jpa, UiServiceRegistry::activeCompanyCode),
                new ActivityLookupService(jpa, UiServiceRegistry::activeCompanyCode),
                new AccountAdminService(jpa, UiServiceRegistry::activeCompanyCode, authorizationGuard),
                new FundAdminService(jpa, UiServiceRegistry::activeCompanyCode, authorizationGuard),
                new ActivityAdminService(jpa, UiServiceRegistry::activeCompanyCode, authorizationGuard),
                new BudgetCategoryAdminService(jpa, UiServiceRegistry::activeCompanyCode, authorizationGuard),
                new CounterpartyAdminService(jpa, UiServiceRegistry::activeCompanyCode, authorizationGuard),
                new MerchantAdminService(jpa, UiServiceRegistry::activeCompanyCode, authorizationGuard),
                new NmrPolicyService(jpa, UiServiceRegistry::activeCompanyCode, authorizationGuard),
                new FundTransferService(jpa, UiServiceRegistry::activeCompanyCode, authorizationGuard),
                new BudgetPlanService(jpa, UiServiceRegistry::activeCompanyCode, authorizationGuard),
                new BankConfigurationService(jpa, authorizationGuard),
                new FixedAssetService(
                        jpa, transactionEntry, UiServiceRegistry::activeCompanyCode, authorizationGuard),
                new InventoryService(
                        jpa, transactionEntry, transactionCorrection, UiServiceRegistry::activeCompanyCode,
                        authorizationGuard),
                new CompanyAdminService(jpa, authorizationGuard),
                new UserAdminService(jpa, UiServiceRegistry::activeCompanyCode, authorizationGuard),
                new FundBalanceService(jpa),
                new LedgerQueryService(jpa),
                transactionEntry,
                transactionCorrection,
                new TransactionReferenceDataService(jpa, UiServiceRegistry::activeCompanyCode),
                new SampleCompanyService(jpa, authorizationGuard),
                new FinancialReportService(jpa, UiServiceRegistry::activeCompanyCode),
                new JpaDashboardQueryService(jpa),
                new BankReconciliationWorkspaceService(jpa, authorizationGuard),
                periodCloseRange,
                new AuditHistoryService(jpa, UiServiceRegistry::activeCompanyCode));
    }

    static String activeCompanyCode()
    {
        String company = MainWindow.sharedSessionState().multiCompany().activeCompanyCode();
        return company == null || company.isBlank() ? "DEFAULT" : company.trim();
    }

    public static ReconciliationRunRepository reconciliationRunRepository()
    {
        return new JdbcReconciliationRunRepository(UiDataSources.forCurrentSessionDatabase());
    }

    public static PeriodCloseRunRepository periodCloseRunRepository()
    {
        return new JdbcPeriodCloseRunRepository(UiDataSources.forCurrentSessionDatabase());
    }

    public static ReconciliationService reconciliationService()
    {
        return new ReconciliationService(reconciliationRunRepository());
    }

    public static ReconciliationComparisonService reconciliationComparison()
    {
        return new ReconciliationComparisonService(services().jpa(), reconciliationService());
    }

    /** Legacy run-artifact service retained for compatibility outside the production Period Close workspace. */
    @Deprecated
    public static PeriodCloseService periodCloseService()
    {
        return new PeriodCloseService(periodCloseRunRepository());
    }

    static DatabaseSessionController.PreparedConnection prepareDatabaseConnection(
            Path databaseFile,
            String preferredCompanyCode)
    {
        Path resolved = DatabaseLocationService.ensureParentDirectory(databaseFile);
        System.err.println("[NPBK] UiServiceRegistry preparing database: " + resolved.toAbsolutePath());

        Jpa nextJpa = new Jpa(resolved);
        ServiceBundle nextServices;
        try
        {
            nextServices = buildServices(nextJpa);
        }
        catch (RuntimeException ex)
        {
            nextJpa.close();
            throw ex;
        }

        try
        {
            CompanyView selected = nextServices.companyAdmin().resolveActiveCompany(preferredCompanyCode);
            List<String> activeCompanies = nextServices.companyAdmin().listActiveCompanyViews().stream()
                    .map(CompanyView::code)
                    .toList();
            if (activeCompanies.isEmpty())
            {
                throw new IllegalStateException(
                        "The selected database has no active company and cannot become the active session.");
            }
            return new PreparedServiceBundle(resolved, selected.code(), activeCompanies, nextServices);
        }
        catch (RuntimeException ex)
        {
            nextServices.close();
            throw ex;
        }
    }

    public static void reconnectToDatabase(Path databaseFile)
    {
        try (DatabaseSessionController.PreparedConnection prepared = prepareDatabaseConnection(
                databaseFile,
                activeCompanyCode()))
        {
            prepared.activate();
        }
    }

    private static final class PreparedServiceBundle implements DatabaseSessionController.PreparedConnection
    {
        private final Path databasePath;
        private final String activeCompanyCode;
        private final List<String> activeCompanyCodes;
        private ServiceBundle preparedServices;
        private boolean activated;

        private PreparedServiceBundle(
                Path databasePath,
                String activeCompanyCode,
                List<String> activeCompanyCodes,
                ServiceBundle preparedServices)
        {
            this.databasePath = databasePath;
            this.activeCompanyCode = activeCompanyCode;
            this.activeCompanyCodes = List.copyOf(activeCompanyCodes);
            this.preparedServices = preparedServices;
        }

        @Override
        public Path databasePath()
        {
            return databasePath;
        }

        @Override
        public String activeCompanyCode()
        {
            return activeCompanyCode;
        }

        @Override
        public List<String> activeCompanyCodes()
        {
            return activeCompanyCodes;
        }

        @Override
        public void activate()
        {
            if (activated)
            {
                return;
            }
            synchronized (LOCK)
            {
                ServiceBundle oldServices = services;
                services = Objects.requireNonNull(preparedServices, "preparedServices");
                preparedServices = null;
                lastInitializationFailure = null;
                activated = true;
                if (oldServices != null)
                {
                    try
                    {
                        oldServices.close();
                    }
                    catch (RuntimeException ex)
                    {
                        System.err.println("[NPBK] Could not close previous database services: "
                                + ex.getMessage());
                    }
                }
            }
            System.err.println("[NPBK] UiServiceRegistry activated database: "
                    + databasePath.toAbsolutePath());
        }

        @Override
        public void close()
        {
            if (!activated && preparedServices != null)
            {
                try
                {
                    preparedServices.close();
                }
                finally
                {
                    preparedServices = null;
                }
            }
        }
    }

    private record ServiceBundle(
            Jpa jpa,
            AuthorizationGuard authorizationGuard,
            AccountLookupService accountLookup,
            FundLookupService fundLookup,
            BudgetCategoryLookupService budgetCategoryLookup,
            ActivityLookupService activityLookup,
            AccountAdminService accountAdmin,
            FundAdminService fundAdmin,
            ActivityAdminService activityAdmin,
            BudgetCategoryAdminService budgetCategoryAdmin,
            CounterpartyAdminService counterpartyAdmin,
            MerchantAdminService merchantAdmin,
            NmrPolicyService nmrPolicies,
            FundTransferService fundTransfers,
            BudgetPlanService budgetPlan,
            BankConfigurationService bankConfiguration,
            FixedAssetService fixedAssets,
            InventoryService inventory,
            CompanyAdminService companyAdmin,
            UserAdminService userAdmin,
            FundBalanceService fundBalance,
            LedgerQueryService ledgerQuery,
            TransactionEntryService transactionEntry,
            TransactionCorrectionService transactionCorrection,
            TransactionReferenceDataService transactionReferenceData,
            SampleCompanyService sampleCompany,
            FinancialReportService financialReports,
            DashboardQueryService dashboardQuery,
            BankReconciliationWorkspaceService bankReconciliationWorkspace,
            PeriodCloseRangeService periodCloseRangeService,
            AuditHistoryService auditHistory)
    {
        void close()
        {
            jpa.close();
        }
    }
}
