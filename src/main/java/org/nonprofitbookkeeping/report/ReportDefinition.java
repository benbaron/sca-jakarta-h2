package org.nonprofitbookkeeping.report;

import java.util.Arrays;
import java.util.List;

/** Typed catalog entry for every selectable Report Library report. */
public enum ReportDefinition
{
    TRIAL_BALANCE(
            "trial-balance",
            "Trial Balance",
            ReportSource.CORE,
            null,
            DateMode.AS_OF,
            true,
            false),
    GENERAL_LEDGER_DETAIL(
            "general-ledger-detail",
            "General Ledger Detail",
            ReportSource.CORE,
            null,
            DateMode.RANGE,
            true,
            true,
            DomainFilterMode.ACCOUNT),
    BALANCE_SHEET(
            "balance-sheet",
            "Balance Sheet",
            ReportSource.CORE,
            null,
            DateMode.RANGE,
            true,
            false),
    INCOME_STATEMENT(
            "income-statement",
            "Income Statement",
            ReportSource.CORE,
            null,
            DateMode.RANGE,
            true,
            false),
    WORKBOOK_SUMMARY(
            "workbook-summary",
            "Workbook Summary",
            ReportSource.SEMANTIC,
            "WorkbookSummary",
            DateMode.RANGE,
            true,
            false),
    WORKBOOK_TABLES(
            "workbook-tables", "WorkbookTables", ReportSource.CORE,
            null, DateMode.RANGE, false, false),
    TRANSACTIONS_LIST(
            "transactions-list",
            "Transactions List",
            ReportSource.SEMANTIC,
            "TransactionsList",
            DateMode.RANGE,
            true,
            true,
            DomainFilterMode.ACCOUNT),
    ALL_CHECKS_TFRS(
            "all-checks-transfers",
            "Bank Account Activity",
            ReportSource.SEMANTIC,
            "AllChecksTfrs",
            DateMode.RANGE,
            true,
            true),
    CHECKS_AND_TRANSFERS(
            "checks-and-transfers", "Checks and Transfers", ReportSource.CORE,
            null, DateMode.RANGE, false, false, DomainFilterMode.ACCOUNT),
    FUND_TRANSFERS(
            "fund-transfers",
            "Fund Transfers",
            ReportSource.SEMANTIC,
            "FundTransfers",
            DateMode.RANGE,
            false,
            true),
    FIXED_ASSET_REGISTER(
            "fixed-asset-register",
            "Fixed Asset Register",
            ReportSource.SEMANTIC,
            "FixedAssetRegister",
            DateMode.AS_OF,
            true,
            true,
            DomainFilterMode.FIXED_ASSET),
    FIXED_ASSET_DEPRECIATION(
            "fixed-asset-depreciation-history-schedule",
            "Fixed Asset Depreciation History & Schedule",
            ReportSource.SEMANTIC,
            "FixedAssetDepreciation",
            DateMode.RANGE,
            true,
            true,
            DomainFilterMode.FIXED_ASSET),
    INVENTORY_VALUATION(
            "inventory-on-hand-valuation",
            "Inventory On Hand & Valuation",
            ReportSource.SEMANTIC,
            "InventoryValuation",
            DateMode.AS_OF,
            true,
            true,
            DomainFilterMode.INVENTORY),
    INVENTORY_MOVEMENT_HISTORY(
            "inventory-movement-history",
            "Inventory Movement History",
            ReportSource.SEMANTIC,
            "InventoryMovementHistory",
            DateMode.RANGE,
            true,
            true,
            DomainFilterMode.INVENTORY),
    PROPERTY_CUSTODY_TRANSFERS(
            "property-custody-transfers",
            "Property Custody & Transfers",
            ReportSource.SEMANTIC,
            "PropertyCustodyTransfers",
            DateMode.RANGE,
            false,
            true),
    ACCOUNTS_RECEIVABLE(
            "accounts-receivable", "Accounts Receivable", ReportSource.SUPPLEMENTAL,
            "RECEIVABLE", DateMode.AS_OF, true, true, DomainFilterMode.EVENT),
    ACCOUNTS_PAYABLE(
            "accounts-payable", "Accounts Payable", ReportSource.SUPPLEMENTAL,
            "PAYABLE", DateMode.AS_OF, true, true, DomainFilterMode.EVENT),
    PREPAID_EXPENSES(
            "prepaid-expenses", "Prepaid Expenses", ReportSource.SUPPLEMENTAL,
            "PREPAID_EXPENSE", DateMode.AS_OF, true, true, DomainFilterMode.EVENT),
    DEFERRED_REVENUE(
            "deferred-revenue", "Deferred Revenue", ReportSource.SUPPLEMENTAL,
            "DEFERRED_REVENUE", DateMode.AS_OF, true, true, DomainFilterMode.EVENT),
    OTHER_ASSETS(
            "other-assets", "Other Assets", ReportSource.SUPPLEMENTAL,
            "OTHER_ASSET", DateMode.AS_OF, true, true, DomainFilterMode.EVENT),
    OTHER_LIABILITIES(
            "other-liabilities", "Other Liabilities", ReportSource.SUPPLEMENTAL,
            "OTHER_LIABILITY", DateMode.AS_OF, true, true, DomainFilterMode.EVENT),
    NMR_LIABILITIES(
            "nmr-liabilities", "NMR Liabilities", ReportSource.SUPPLEMENTAL,
            "OTHER_LIABILITY", DateMode.AS_OF, false, true),
    NMR_PERIOD_MOVEMENTS(
            "nmr-period-movements", "NMR Period Movements", ReportSource.SUPPLEMENTAL,
            "OTHER_LIABILITY", DateMode.RANGE, false, true),
    FUNCTIONAL_EXPENSES("functional-expenses", "Functional Expenses", ReportSource.CORE,
            null, DateMode.RANGE, true, true, DomainFilterMode.EVENT),
    MERCHANT_RECEIVABLE_MOVEMENTS(
            "merchant-receivable-movements", "Merchant Receivable Movements", ReportSource.SUPPLEMENTAL,
            "RECEIVABLE", DateMode.RANGE, false, true);

    private final String id;
    private final String displayName;
    private final ReportSource source;
    private final String templateId;
    private final DateMode dateMode;
    private final boolean supportsFund;
    private final boolean supportsRowLimit;
    private final DomainFilterMode domainFilterMode;

    ReportDefinition(
            String id,
            String displayName,
            ReportSource source,
            String templateId,
            DateMode dateMode,
            boolean supportsFund,
            boolean supportsRowLimit)
    {
        this(id, displayName, source, templateId, dateMode, supportsFund, supportsRowLimit,
                DomainFilterMode.NONE);
    }

    ReportDefinition(
            String id,
            String displayName,
            ReportSource source,
            String templateId,
            DateMode dateMode,
            boolean supportsFund,
            boolean supportsRowLimit,
            DomainFilterMode domainFilterMode)
    {
        this.id = id;
        this.displayName = displayName;
        this.source = source;
        this.templateId = templateId;
        this.dateMode = dateMode;
        this.supportsFund = supportsFund;
        this.supportsRowLimit = supportsRowLimit;
        this.domainFilterMode = domainFilterMode;
    }

    public String id()
    {
        return id;
    }

    public String displayName()
    {
        return displayName;
    }

    public ReportSource source()
    {
        return source;
    }

    public String templateId()
    {
        return templateId;
    }

    public DateMode dateMode()
    {
        return dateMode;
    }

    public boolean supportsFund()
    {
        return supportsFund;
    }

    public boolean supportsRowLimit()
    {
        return supportsRowLimit;
    }

    public DomainFilterMode domainFilterMode()
    {
        return domainFilterMode;
    }

    public static List<ReportDefinition> catalog()
    {
        return Arrays.stream(values()).filter(ReportPlugins::isAvailable).toList();
    }

    /**
     * Identifies reserved slots so older saved IDs can survive plugin removal.
     * @return true when execution requires a provider
     */
    boolean requiresPlugin()
    {
        return switch (this)
        {
            case WORKBOOK_SUMMARY, WORKBOOK_TABLES, CHECKS_AND_TRANSFERS, NMR_LIABILITIES, NMR_PERIOD_MOVEMENTS -> true;
            default -> false;
        };
    }

    public enum ReportSource
    {
        CORE,
        SEMANTIC,
        SUPPLEMENTAL
    }

    public enum DateMode
    {
        AS_OF,
        RANGE
    }

    public enum DomainFilterMode
    {
        NONE,
        ACCOUNT,
        FIXED_ASSET,
        INVENTORY,
        EVENT
    }
}
