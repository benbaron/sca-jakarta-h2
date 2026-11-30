package org.nonprofitbookkeeping.interchange.sclx;

import org.nonprofitbookkeeping.model.Account;
import org.nonprofitbookkeeping.model.AccountClassification;
import org.nonprofitbookkeeping.model.AuditEvent;
import org.nonprofitbookkeeping.model.Activity;
import org.nonprofitbookkeeping.model.BudgetLine;
import org.nonprofitbookkeeping.model.BudgetPlan;
import org.nonprofitbookkeeping.model.ChartOfAccounts;
import org.nonprofitbookkeeping.model.Company;
import org.nonprofitbookkeeping.model.Counterparty;
import org.nonprofitbookkeeping.model.Fund;
import org.nonprofitbookkeeping.model.FixedAsset;
import org.nonprofitbookkeeping.model.FixedAssetDepreciationRun;
import org.nonprofitbookkeeping.model.InventoryItem;
import org.nonprofitbookkeeping.model.InventoryMovement;
import org.nonprofitbookkeeping.model.Merchant;
import org.nonprofitbookkeeping.model.NormalBalance;
import org.nonprofitbookkeeping.model.Txn;
import org.nonprofitbookkeeping.model.TxnSplit;
import org.nonprofitbookkeeping.model.TxnSupplementalLine;
import org.nonprofitbookkeeping.service.PeriodCloseEventView;
import org.nonprofitbookkeeping.service.PeriodCloseRangeView;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Maps a bounded selected-company entity graph into the immutable SCLX DTO graph.
 * Querying remains outside this class so callers must supply an already company-scoped snapshot.
 */
public final class SclxCoreSnapshotAssembler
{
    private static final Comparator<BudgetLine> BUDGET_LINE_ORDER = Comparator
            .comparing((BudgetLine line) -> line.getBudgetCategory().getCode())
            .thenComparing(line -> line.getFund() == null ? "" : line.getFund().getCode())
            .thenComparing(line -> line.getPeriodMonth() == null ? "" : line.getPeriodMonth().toString())
            .thenComparing(BudgetLine::getAmount);

    private static final Comparator<TxnSplit> TRANSACTION_LINE_ORDER = Comparator
            .comparing((TxnSplit split) -> split.getAccount().getCode())
            .thenComparing(split -> Objects.toString(split.getAccount().getChart().getPortableId(), ""))
            .thenComparing(split -> split.getFund().getCode())
            .thenComparing(split -> split.getActivity() == null ? "" : split.getActivity().getCode())
            .thenComparing(split -> split.getMerchant() == null ? "" : split.getMerchant().getPortableId().toString())
            .thenComparing(TxnSplit::getAmountSigned)
            .thenComparing(split -> split.getNotes() == null ? "" : split.getNotes());

    private static final Comparator<TxnSupplementalLine> SUPPLEMENTAL_DETAIL_ORDER = Comparator
            .comparingInt(TxnSupplementalLine::getLineOrder)
            .thenComparing(TxnSupplementalLine::getKind)
            .thenComparing(line -> nullableSort(line.getEntryRef()))
            .thenComparing(line -> nullableSort(line.getCounterparty()))
            .thenComparing(TxnSupplementalLine::getDescription)
            .thenComparing(line -> nullableSort(line.getReference()))
            .thenComparing(TxnSupplementalLine::getAmount)
            .thenComparing(line -> nullableSort(line.getDueDate()))
            .thenComparing(line -> nullableSort(line.getStartDate()))
            .thenComparing(line -> nullableSort(line.getEndDate()))
            .thenComparing(line -> nullableSort(line.getNotes()))
            .thenComparing(line -> nullableSort(line.getItemId()))
            .thenComparing(line -> nullableSort(line.getItemEffect()))
            .thenComparing(line -> line.getTxnSplit() == null ? -1L : line.getTxnSplit().getId());

    private final SclxExportDocumentValidator validator = new SclxExportDocumentValidator();

    public SclxExportDocument assemble(
            Company company,
            List<Account> accounts,
            List<Fund> funds,
            Instant exportedAt)
    {
        return assemble(
                company,
                accounts,
                funds,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                exportedAt);
    }

    public SclxExportDocument assemble(
            Company company,
            List<Account> accounts,
            List<Fund> funds,
            List<BudgetPlan> budgetPlans,
            List<BudgetLine> budgetLines,
            List<Txn> transactions,
            List<TxnSplit> transactionLines,
            Instant exportedAt)
    {
        return assemble(
                company,
                accounts,
                funds,
                List.of(),
                budgetPlans,
                budgetLines,
                transactions,
                transactionLines,
                exportedAt);
    }

    public SclxExportDocument assemble(
            Company company,
            List<Account> accounts,
            List<Fund> funds,
            List<Activity> activities,
            List<BudgetPlan> budgetPlans,
            List<BudgetLine> budgetLines,
            List<Txn> transactions,
            List<TxnSplit> transactionLines,
            Instant exportedAt)
    {
        return assemble(
                company,
                accounts,
                funds,
                activities,
                List.of(),
                List.of(),
                budgetPlans,
                budgetLines,
                transactions,
                transactionLines,
                exportedAt);
    }

    public SclxExportDocument assemble(
            Company company,
            List<Account> accounts,
            List<Fund> funds,
            List<Activity> activities,
            List<Counterparty> counterparties,
            List<Merchant> merchants,
            List<BudgetPlan> budgetPlans,
            List<BudgetLine> budgetLines,
            List<Txn> transactions,
            List<TxnSplit> transactionLines,
            Instant exportedAt)
    {
        return assemble(
                company,
                accounts,
                funds,
                activities,
                counterparties,
                merchants,
                budgetPlans,
                budgetLines,
                transactions,
                transactionLines,
                List.of(),
                exportedAt);
    }

    public SclxExportDocument assemble(
            Company company,
            List<Account> accounts,
            List<Fund> funds,
            List<Activity> activities,
            List<Counterparty> counterparties,
            List<Merchant> merchants,
            List<BudgetPlan> budgetPlans,
            List<BudgetLine> budgetLines,
            List<Txn> transactions,
            List<TxnSplit> transactionLines,
            List<TxnSupplementalLine> supplementalDetails,
            Instant exportedAt)
    {
        return assemble(
                company,
                accounts,
                funds,
                activities,
                counterparties,
                merchants,
                budgetPlans,
                budgetLines,
                transactions,
                transactionLines,
                supplementalDetails,
                SclxBankingSnapshot.empty(),
                exportedAt);
    }

    public SclxExportDocument assemble(
            Company company,
            List<Account> accounts,
            List<Fund> funds,
            List<Activity> activities,
            List<Counterparty> counterparties,
            List<Merchant> merchants,
            List<BudgetPlan> budgetPlans,
            List<BudgetLine> budgetLines,
            List<Txn> transactions,
            List<TxnSplit> transactionLines,
            List<TxnSupplementalLine> supplementalDetails,
            SclxBankingSnapshot banking,
            Instant exportedAt)
    {
        return assemble(
                company, accounts, funds, activities, counterparties, merchants,
                budgetPlans, budgetLines, transactions, transactionLines,
                supplementalDetails, banking, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), exportedAt);
    }

    public SclxExportDocument assemble(
            Company company,
            List<Account> accounts,
            List<Fund> funds,
            List<Activity> activities,
            List<Counterparty> counterparties,
            List<Merchant> merchants,
            List<BudgetPlan> budgetPlans,
            List<BudgetLine> budgetLines,
            List<Txn> transactions,
            List<TxnSplit> transactionLines,
            List<TxnSupplementalLine> supplementalDetails,
            SclxBankingSnapshot banking,
            List<FixedAsset> fixedAssets,
            List<FixedAssetDepreciationRun> depreciationRuns,
            List<InventoryItem> inventoryItems,
            List<InventoryMovement> inventoryMovements,
            List<PeriodCloseRangeView> periodCloseRanges,
            List<PeriodCloseEventView> periodCloseEvents,
            Instant exportedAt)
    {
        return assemble(
                company, accounts, funds, activities, counterparties, merchants,
                budgetPlans, budgetLines, transactions, transactionLines, supplementalDetails, banking,
                fixedAssets, depreciationRuns, inventoryItems, inventoryMovements,
                periodCloseRanges, periodCloseEvents, List.of(), exportedAt);
    }

    public SclxExportDocument assemble(
            Company company,
            List<Account> accounts,
            List<Fund> funds,
            List<Activity> activities,
            List<Counterparty> counterparties,
            List<Merchant> merchants,
            List<BudgetPlan> budgetPlans,
            List<BudgetLine> budgetLines,
            List<Txn> transactions,
            List<TxnSplit> transactionLines,
            List<TxnSupplementalLine> supplementalDetails,
            SclxBankingSnapshot banking,
            List<FixedAsset> fixedAssets,
            List<FixedAssetDepreciationRun> depreciationRuns,
            List<InventoryItem> inventoryItems,
            List<InventoryMovement> inventoryMovements,
            List<PeriodCloseRangeView> periodCloseRanges,
            List<PeriodCloseEventView> periodCloseEvents,
            List<AuditEvent> auditEvents,
            Instant exportedAt)
    {
        Objects.requireNonNull(company, "company");
        Objects.requireNonNull(accounts, "accounts");
        Objects.requireNonNull(funds, "funds");
        Objects.requireNonNull(activities, "activities");
        Objects.requireNonNull(counterparties, "counterparties");
        Objects.requireNonNull(merchants, "merchants");
        Objects.requireNonNull(budgetPlans, "budgetPlans");
        Objects.requireNonNull(budgetLines, "budgetLines");
        Objects.requireNonNull(transactions, "transactions");
        Objects.requireNonNull(transactionLines, "transactionLines");
        Objects.requireNonNull(supplementalDetails, "supplementalDetails");
        Objects.requireNonNull(banking, "banking");
        Objects.requireNonNull(fixedAssets, "fixedAssets");
        Objects.requireNonNull(depreciationRuns, "depreciationRuns");
        Objects.requireNonNull(inventoryItems, "inventoryItems");
        Objects.requireNonNull(inventoryMovements, "inventoryMovements");
        Objects.requireNonNull(periodCloseRanges, "periodCloseRanges");
        Objects.requireNonNull(periodCloseEvents, "periodCloseEvents");
        Objects.requireNonNull(auditEvents, "auditEvents");
        Objects.requireNonNull(exportedAt, "exportedAt");

        ChartOfAccounts activeChart = company.getActiveChartOfAccounts();
        if (activeChart == null)
        {
            activeChart = new ChartOfAccounts();
            activeChart.setCompany(company);
        }
        final ChartOfAccounts scope = activeChart;
        if (!SclxChartScope.sameCompany(activeChart.getCompany(), company))
        {
            throw new IllegalArgumentException("active chart does not belong to the selected company");
        }

        String companyCode = requireText(company.getCode(), "company code");
        String currency = requireText(company.getDefaultCurrency(), "company currency");
        LocalDate fiscalYearStart = LocalDate.of(
                exportedAt.atZone(ZoneOffset.UTC).getYear(),
                company.getFiscalYearStartMonth(),
                company.getFiscalYearStartDay());

        List<SclxExportDocument.Account> exportedAccounts = accounts.stream()
                .peek(account -> requireAccountOwnership(account, scope))
                .sorted(Comparator.comparing(Account::getCode))
                .map(account -> mapAccount(companyCode, currency, account))
                .toList();

        List<SclxExportDocument.Fund> exportedFunds = funds.stream()
                .peek(fund -> requireFundOwnership(fund, company))
                .sorted(Comparator.comparing(Fund::getCode))
                .map(fund -> mapFund(companyCode, fund))
                .toList();

        List<Map<String, Object>> exportedActivities = activities.stream()
                .peek(activity -> requireActivityOwnership(activity, company))
                .sorted(Comparator.comparing(Activity::getCode))
                .map(activity -> SclxActivityExtension.entry(
                        SclxPortableIdentity.activity(companyCode, activity.getCode()),
                        activity.getCode(),
                        activity.getName(),
                        activity.isActive()))
                .toList();

        List<Map<String, Object>> exportedCounterparties = counterparties.stream()
                .peek(counterparty -> requireCounterpartyOwnership(counterparty, company))
                .sorted(Comparator.comparing(counterparty -> counterparty.getPortableId().toString()))
                .map(counterparty -> SclxPartyExtension.counterpartyEntry(
                        SclxPortableIdentity.counterparty(
                                companyCode,
                                counterparty.getPortableId().toString()),
                        counterparty.getDisplayName(),
                        counterparty.getKind().name(),
                        counterparty.getEmail(),
                        counterparty.getPhone(),
                        counterparty.getNotes(),
                        counterparty.isActive()))
                .toList();

        List<Map<String, Object>> exportedMerchants = merchants.stream()
                .peek(merchant -> requireMerchantOwnership(merchant, company))
                .sorted(Comparator.comparing(merchant -> merchant.getPortableId().toString()))
                .map(merchant -> SclxPartyExtension.merchantEntry(
                        SclxPortableIdentity.merchant(
                                companyCode,
                                merchant.getPortableId().toString()),
                        merchant.getName(),
                        merchant.getNotes(),
                        merchant.isActive()))
                .toList();

        Set<Counterparty> includedCounterparties = identitySet(counterparties);
        Set<Merchant> includedMerchants = identitySet(merchants);

        Set<BudgetPlan> includedBudgetPlans = identitySet(budgetPlans);
        List<SclxExportDocument.Budget> exportedBudgets = budgetPlans.stream()
                .peek(plan -> requireBudgetOwnership(plan, company))
                .sorted(Comparator.comparingInt(BudgetPlan::getFiscalYear)
                        .thenComparing(BudgetPlan::getVersionCode))
                .map(plan -> mapBudget(
                        companyCode,
                        company,
                        plan,
                        budgetLines.stream()
                                .filter(line -> line.getBudgetPlan() == plan)
                                .peek(line -> requireBudgetLineOwnership(line, company, includedBudgetPlans))
                                .sorted(BUDGET_LINE_ORDER)
                                .toList()))
                .toList();
        for (BudgetLine line : budgetLines)
        {
            requireBudgetLineOwnership(line, company, includedBudgetPlans);
        }

        Set<Txn> includedTransactions = identitySet(transactions);
        Map<Txn, String> exportedTransactionIds = new IdentityHashMap<>();
        Map<TxnSplit, String> exportedLineIds = new IdentityHashMap<>();
        Set<Txn> orderedTransactions = identitySet(supplementalDetails.stream()
                .filter(detail -> detail.getItemId() != null).map(TxnSupplementalLine::getTxn).toList());
        // Classified expense inverses retain source line order, including mixed purposes on one account.
        transactionLines.stream().filter(line -> line.getExpenseFunction() != null)
                .map(TxnSplit::getTxn).forEach(orderedTransactions::add);
        for (Txn transaction : transactions)
        {
            Set<Txn> visited = identitySet(List.of());
            for (Txn source = transaction.getReversalOf(); source != null && visited.add(source); source = source.getReversalOf())
            {
                if (orderedTransactions.contains(source))
                {
                    orderedTransactions.add(transaction);
                    break;
                }
            }
        }
        List<SclxExportDocument.Transaction> exportedTransactions = transactions.stream()
                .peek(transaction -> requireTransactionOwnership(transaction, company, includedTransactions, includedCounterparties))
                .sorted(Comparator.comparing(Txn::getTxnDate)
                        .thenComparing(transaction -> transaction.getPortableId().toString()))
                .map(transaction ->
                {
                    SclxExportDocument.Transaction exported = mapTransaction(
                            companyCode,
                            transaction,
                            transactionLines.stream()
                                    .filter(line -> line.getTxn() == transaction)
                                    .peek(line -> requireTransactionLineOwnership(
                                            line, company, scope, includedTransactions, includedCounterparties, includedMerchants))
                                    .sorted(orderedTransactions.contains(transaction) ? Comparator.comparing(TxnSplit::getId) : TRANSACTION_LINE_ORDER)
                                    .toList(),
                            exportedLineIds);
                    exportedTransactionIds.put(transaction, exported.transactionId());
                    return exported;
                })
                .toList();
        for (TxnSplit line : transactionLines)
        {
            requireTransactionLineOwnership(line, company, scope, includedTransactions, includedCounterparties, includedMerchants);
        }
        for (TxnSupplementalLine detail : supplementalDetails)
        {
            requireSupplementalDetailOwnership(detail, company, includedTransactions);
        }

        List<Map<String, Object>> exportedSupplementalDetails = new java.util.ArrayList<>();
        transactions.stream()
                .sorted(Comparator.comparing(Txn::getTxnDate)
                        .thenComparing(transaction -> transaction.getPortableId().toString()))
                .forEach(transaction ->
                {
                    String transactionId = Objects.requireNonNull(
                            exportedTransactionIds.get(transaction),
                            "exported transaction identity");
                    List<TxnSupplementalLine> transactionDetails = supplementalDetails.stream()
                            .filter(detail -> detail.getTxn() == transaction)
                            .sorted(SUPPLEMENTAL_DETAIL_ORDER)
                            .toList();
                    int ordinal = 1;
                    for (TxnSupplementalLine detail : transactionDetails)
                    {
                        exportedSupplementalDetails.add(mapSupplementalDetail(
                                transactionId,
                                ordinal++,
                                detail, exportedLineIds));
                    }
                });

        List<Map<String, Object>> transactionLineMerchants = transactionLines.stream()
                .filter(line -> line.getMerchant() != null)
                .map(line -> SclxPartyExtension.transactionLineMerchantEntry(
                        Objects.requireNonNull(exportedLineIds.get(line), "exported transaction line identity"),
                        SclxPortableIdentity.merchant(
                                companyCode,
                                Objects.requireNonNull(
                                        line.getMerchant().getPortableId(),
                                        "merchant portableId").toString())))
                .sorted(Comparator.comparing(link -> (String) link.get("lineId")))
                .toList();

        SclxBankingSnapshotAssembler.Result exportedBanking = new SclxBankingSnapshotAssembler().assemble(
                companyCode,
                company,
                activeChart,
                banking,
                includedTransactions,
                exportedTransactionIds,
                transactionLines,
                exportedLineIds);

        Map<String, Object> exportedFixedAssets = new SclxFixedAssetSnapshotAssembler().assemble(
                companyCode,
                company,
                activeChart,
                new SclxFixedAssetSnapshot(fixedAssets, depreciationRuns),
                includedTransactions,
                exportedTransactionIds);

        Map<String, Object> exportedInventory = new SclxInventorySnapshotAssembler().assemble(
                companyCode,
                company,
                activeChart,
                new SclxInventorySnapshot(inventoryItems, inventoryMovements),
                includedTransactions,
                exportedTransactionIds);

        Map<String, Object> extensionValues = new LinkedHashMap<>();
        if (company.getActiveChartOfAccounts() != null)
        {
            extensionValues.put("activeChartName", activeChart.getName());
            extensionValues.put("activeChartVersion", activeChart.getVersion());
        }
        if (!budgetPlans.isEmpty())
        {
            extensionValues.put(SclxBudgetMetadata.KEY, SclxBudgetMetadata.export(companyCode, budgetPlans, budgetLines));
        }
        extensionValues.put(SclxActivityExtension.KEY, exportedActivities);
        extensionValues.put(SclxPartyExtension.KEY, SclxPartyExtension.value(
                exportedCounterparties,
                exportedMerchants,
                transactionLineMerchants));
        extensionValues.put(SclxSupplementalDetailExtension.KEY, List.copyOf(exportedSupplementalDetails));
        extensionValues.put(SclxBankConfigurationExtension.KEY, exportedBanking.bankConfiguration());
        extensionValues.put(SclxBankStatementFactsExtension.KEY, exportedBanking.bankStatementFacts());
        extensionValues.put(SclxReconciliationExtension.KEY, exportedBanking.reconciliation());
        extensionValues.put(SclxFixedAssetsExtension.KEY, exportedFixedAssets);
        List<Map<String, String>> acquisitions = new java.util.ArrayList<>();
        for (FixedAsset asset : fixedAssets)
        {
            if (asset.getAcquisitionSource() == null)
            {
                continue;
            }
            Map<String, String> fact = new LinkedHashMap<>();
            fact.put("assetId", SclxPortableIdentity.fixedAsset(companyCode, asset.getPortableId().toString()));
            fact.put("source", asset.getAcquisitionSource().name());
            if (asset.getAcquisitionSplit() != null)
            {
                String lineId = exportedLineIds.entrySet().stream()
                        .filter(entry -> entry.getKey().getId().equals(asset.getAcquisitionSplit().getId()))
                        .map(Map.Entry::getValue).findFirst().orElseThrow(
                                () -> new IllegalStateException("Acquisition line is outside the company snapshot."));
                fact.put("lineId", lineId);
            }
            acquisitions.add(Map.copyOf(fact));
        }
        if (!acquisitions.isEmpty())
        {
            extensionValues.put(SclxAssetAcquisitions.KEY, Map.of("version", 1, "assets", List.copyOf(acquisitions)));
        }
        extensionValues.put(SclxInventoryExtension.KEY, exportedInventory);
        List<Map<String, String>> transactionBudgets = transactionLines.stream()
                .filter(line -> line.getBudgetCategory() != null)
                .map(line -> Map.of("lineId", Objects.requireNonNull(exportedLineIds.get(line)),
                        "categoryCode", requireText(line.getBudgetCategory().getCode(), "Budget category code")))
                .sorted(Comparator.comparing(link -> link.get("lineId")))
                .toList();
        if (!transactionBudgets.isEmpty())
        {
            extensionValues.put(SclxTransactionBudgetExtension.KEY, Map.of("version", 1, "lines", transactionBudgets));
        }
        List<Map<String, String>> expenseFunctions = transactionLines.stream()
                .filter(line -> line.getExpenseFunction() != null)
                .map(line -> Map.of("lineId", Objects.requireNonNull(exportedLineIds.get(line)),
                        "code", line.getExpenseFunction().name()))
                .sorted(Comparator.comparing(fact -> fact.get("lineId"))).toList();
        if (!expenseFunctions.isEmpty())
        {
            extensionValues.put(SclxExpenseFunctions.KEY, Map.of("version", 1, "lines", expenseFunctions));
        }
        List<String> nmrLines = transactionLines.stream()
                .filter(TxnSplit::isNmr)
                .map(line -> Objects.requireNonNull(exportedLineIds.get(line)))
                .sorted()
                .toList();
        if (!nmrLines.isEmpty())
        {
            extensionValues.put(SclxTransactionNmrExtension.KEY, Map.of("version", 1, "lineIds", nmrLines));
        }
        List<Map<String, Object>> journalInformation = transactions.stream()
                .filter(transaction -> !transaction.getInformation().isEmpty())
                .map(transaction -> SclxJournalInformation.export(exportedTransactionIds.get(transaction), transaction.getInformation()))
                .sorted(Comparator.comparing(value -> value.get("transactionId").toString())).toList();
        if (!journalInformation.isEmpty())
        {
            extensionValues.put(SclxJournalInformation.KEY, Map.of("version", 1, "transactions", journalInformation));
        }
        List<Map<String, Object>> paymentReferences = transactionLines.stream()
                .filter(line -> line.getPaymentMethod() != null)
                .map(line -> SclxPaymentReferences.export(line, exportedLineIds.get(line))).toList();
        if (!paymentReferences.isEmpty())
        {
            extensionValues.put(SclxPaymentReferences.KEY, Map.of("version", 2, "lines", paymentReferences));
        }
        extensionValues.put(SclxPeriodCloseExtension.KEY,
                new SclxPeriodCloseSnapshotAssembler().assemble(companyCode, periodCloseRanges, periodCloseEvents));
        extensionValues.put(SclxAuditHistoryExtension.KEY,
                new SclxAuditHistorySnapshotAssembler().assemble(companyCode, company, auditEvents));

        SclxExportDocument document = SclxExportDocument.version13(
                exportedAt,
                new SclxExportDocument.Organization(
                        SclxPortableIdentity.organization(companyCode),
                        companyCode,
                        requireText(company.getDisplayName(), "company display name"),
                        currency,
                        fiscalYearStart),
                exportedAccounts,
                exportedFunds,
                exportedBudgets,
                exportedTransactions,
                new SclxExportDocument.Extensions(1, extensionValues));
        validator.validate(document);
        return document;
    }

    private static Map<String, Object> mapFixedAsset(String companyCode, FixedAsset asset)
    {
        return SclxFixedAssetsExtension.assetEntry(
                SclxPortableIdentity.fixedAsset(
                        companyCode,
                        Objects.requireNonNull(asset.getPortableId(), "fixed asset portableId").toString()),
                requireText(asset.getName(), "fixed asset name"),
                Objects.requireNonNull(asset.getAcquisitionDate(), "fixed asset acquisitionDate"),
                Objects.requireNonNull(asset.getAcquisitionCost(), "fixed asset acquisitionCost"),
                Objects.requireNonNull(asset.getSalvageValue(), "fixed asset salvageValue"),
                asset.getUsefulLifeMonths(),
                Objects.requireNonNull(asset.getDepreciationMethod(), "fixed asset depreciationMethod").name(),
                Objects.requireNonNull(asset.getOpeningAccumulatedDepreciation(),
                        "fixed asset openingAccumulatedDepreciation"),
                Objects.requireNonNull(asset.getStatus(), "fixed asset status").name(),
                asset.getNotes(),
                SclxPortableIdentity.account(companyCode, asset.getAssetAccount()),
                SclxPortableIdentity.account(companyCode, asset.getAccumulatedDepreciationAccount()),
                SclxPortableIdentity.account(companyCode, asset.getDepreciationExpenseAccount()),
                SclxPortableIdentity.fund(companyCode, asset.getFund().getCode()),
                Objects.requireNonNull(asset.getCreatedAt(), "fixed asset createdAt"),
                Objects.requireNonNull(asset.getUpdatedAt(), "fixed asset updatedAt"));
    }

    private static Map<String, Object> mapDepreciationRun(
            String companyCode,
            FixedAssetDepreciationRun run)
    {
        return SclxFixedAssetsExtension.depreciationRunEntry(
                SclxPortableIdentity.fixedAssetDepreciationRun(
                        companyCode,
                        Objects.requireNonNull(run.getPortableId(), "depreciation run portableId").toString()),
                SclxPortableIdentity.fixedAsset(
                        companyCode,
                        Objects.requireNonNull(run.getFixedAsset().getPortableId(),
                                "depreciation run asset portableId").toString()),
                Objects.requireNonNull(run.getRunDate(), "depreciation run date"),
                Objects.requireNonNull(run.getDepreciationAmount(), "depreciation run amount"),
                SclxPortableIdentity.transaction(
                        companyCode,
                        Objects.requireNonNull(run.getTransaction().getPortableId(),
                                "depreciation run transaction portableId").toString()),
                run.getNotes(),
                Objects.requireNonNull(run.getCreatedAt(), "depreciation run createdAt"));
    }

    private static void requireFixedAssetOwnership(
            FixedAsset asset,
            Company company,
            ChartOfAccounts activeChart)
    {
        if (asset.getCompany() != company)
        {
            throw new IllegalArgumentException("fixed asset does not belong to the selected company");
        }
        if (!SclxChartScope.sameCompany(asset.getAssetAccount().getChart().getCompany(), company)
                || !SclxChartScope.sameCompany(asset.getAccumulatedDepreciationAccount().getChart().getCompany(), company)
                || !SclxChartScope.sameCompany(asset.getDepreciationExpenseAccount().getChart().getCompany(), company))
        {
            throw new IllegalArgumentException("fixed asset account does not belong to the selected company");
        }
        if (asset.getFund().getCompany() != company)
        {
            throw new IllegalArgumentException("fixed asset fund does not belong to the selected company");
        }
    }

    private static void requireDepreciationRunOwnership(
            FixedAssetDepreciationRun run,
            Company company,
            Set<FixedAsset> includedFixedAssets,
            Set<Txn> includedTransactions)
    {
        if (!includedFixedAssets.contains(run.getFixedAsset()))
        {
            throw new IllegalArgumentException("depreciation run references an asset outside the selected snapshot");
        }
        if (run.getFixedAsset().getCompany() != company)
        {
            throw new IllegalArgumentException("depreciation run asset does not belong to the selected company");
        }
        if (!includedTransactions.contains(run.getTransaction()) || run.getTransaction().getCompany() != company)
        {
            throw new IllegalArgumentException("depreciation run transaction is outside the selected company snapshot");
        }
    }

    static SclxExportDocument.Account mapAccount(
            String companyCode, String currency, Account account)
    {
        String accountId = SclxPortableIdentity.account(companyCode, account);
        String parentId = account.getParent() == null
                ? null
                : SclxPortableIdentity.account(companyCode, account.getParent());
        return new SclxExportDocument.Account(
                accountId,
                account.getCode(),
                account.getName(),
                AccountClassification.portableType(account),
                account.getSubtype() == null ? null : account.getSubtype().name(),
                account.getNormalBalance().name(),
                parentId,
                currency,
                account.getOpeningBalance(),
                account.isPosting(),
                account.isActive());
    }

    private static SclxExportDocument.Fund mapFund(String companyCode, Fund fund)
    {
        String parentId = fund.getParent() == null
                ? null
                : SclxPortableIdentity.fund(companyCode, fund.getParent().getCode());
        return new SclxExportDocument.Fund(
                SclxPortableIdentity.fund(companyCode, fund.getCode()),
                fund.getCode(),
                fund.getName(),
                fund.getFundType().name(),
                parentId,
                fund.isActive(),
                fund.getEffectiveFrom(),
                fund.getEffectiveTo(),
                fund.getRestrictionText());
    }

    private static SclxExportDocument.Budget mapBudget(
            String companyCode,
            Company company,
            BudgetPlan plan,
            List<BudgetLine> lines)
    {
        String budgetId = SclxPortableIdentity.budget(
                companyCode, plan.getFiscalYear(), plan.getVersionCode());
        List<SclxExportDocument.BudgetLine> exportedLines = lines.stream()
                .map(line -> mapBudgetLine(companyCode, company, budgetId, line))
                .toList();
        return new SclxExportDocument.Budget(
                budgetId,
                requireText(plan.getName(), "budget plan name"),
                plan.getFiscalYear(),
                requireText(plan.getVersionCode(), "budget plan version"),
                plan.getStatus() == BudgetPlan.Status.ACTIVE,
                exportedLines);
    }

    private static SclxExportDocument.BudgetLine mapBudgetLine(
            String companyCode,
            Company company,
            String budgetId,
            BudgetLine line)
    {
        String categoryCode = requireText(line.getBudgetCategory().getCode(), "budget category code");
        String fundId = line.getFund() == null
                ? null
                : SclxPortableIdentity.fund(companyCode, line.getFund().getCode());
        String activityId = line.getActivity() == null
                ? null
                : SclxPortableIdentity.activity(companyCode, line.getActivity().getCode());
        String periodMonth = line.getPeriodMonth() == null ? null : line.getPeriodMonth().toString();
        return new SclxExportDocument.BudgetLine(
                SclxPortableIdentity.budgetLine(budgetId, categoryCode, null, fundId, activityId, periodMonth),
                null,
                fundId,
                activityId,
                categoryCode,
                periodMonth,
                Objects.requireNonNull(line.getAmount(), "budget line amount"));
    }

    private static SclxExportDocument.Transaction mapTransaction(
            String companyCode,
            Txn transaction,
            List<TxnSplit> lines,
            Map<TxnSplit, String> exportedLineIds)
    {
        String transactionId = SclxPortableIdentity.transaction(
                companyCode,
                Objects.requireNonNull(transaction.getPortableId(), "transaction portableId").toString());

        Txn correctedTransaction = transaction.getReplacementFor() != null
                ? transaction.getReplacementFor()
                : transaction.getReversalOf();
        String correctionType = transaction.getReplacementFor() != null
                ? "REPLACEMENT"
                : transaction.getReversalOf() == null ? null : "REVERSAL";
        String correctionOfTransactionId = correctedTransaction == null
                ? null
                : SclxPortableIdentity.transaction(
                        companyCode,
                        Objects.requireNonNull(
                                correctedTransaction.getPortableId(),
                                "corrected transaction portableId").toString());

        List<SclxExportDocument.TransactionLine> exportedLines = new java.util.ArrayList<>();
        int ordinal = 1;
        for (TxnSplit line : lines)
        {
            SclxExportDocument.TransactionLine exportedLine = mapTransactionLine(
                    companyCode,
                    transactionId,
                    ordinal++,
                    line);
            exportedLineIds.put(line, exportedLine.lineId());
            exportedLines.add(exportedLine);
        }

        return new SclxExportDocument.Transaction(
                transactionId,
                Objects.requireNonNull(transaction.getTxnDate(), "transaction date"),
                transactionDescription(transaction),
                null,
                requireText(transaction.getStatus(), "transaction status"),
                correctionType,
                correctionOfTransactionId,
                exportedLines);
    }

    private static SclxExportDocument.TransactionLine mapTransactionLine(
            String companyCode,
            String transactionId,
            int ordinal,
            TxnSplit line)
    {
        BigDecimal signed = Objects.requireNonNull(line.getAmountSigned(), "transaction line amount");
        BigDecimal debit = BigDecimal.ZERO;
        BigDecimal credit = BigDecimal.ZERO;
        if (line.getAccount().getNormalBalance() == NormalBalance.DEBIT)
        {
            if (signed.signum() >= 0)
            {
                debit = signed;
            }
            else
            {
                credit = signed.abs();
            }
        }
        else if (signed.signum() >= 0)
        {
            credit = signed;
        }
        else
        {
            debit = signed.abs();
        }

        Counterparty payee = line.getTxn().getPayee();
        String counterpartyId = payee == null
                ? null
                : SclxPortableIdentity.counterparty(
                        companyCode,
                        Objects.requireNonNull(payee.getPortableId(), "counterparty portableId").toString());

        return new SclxExportDocument.TransactionLine(
                SclxPortableIdentity.transactionLine(transactionId, ordinal),
                SclxPortableIdentity.account(companyCode, line.getAccount()),
                SclxPortableIdentity.fund(companyCode, line.getFund().getCode()),
                line.getActivity() == null
                        ? null
                        : SclxPortableIdentity.activity(companyCode, line.getActivity().getCode()),
                counterpartyId,
                debit,
                credit,
                line.getNotes());
    }

    private static Map<String, Object> mapSupplementalDetail(
            String transactionId,
            int ordinal,
            TxnSupplementalLine detail, Map<TxnSplit, String> exportedLineIds)
    {
        Map<String, Object> value = new LinkedHashMap<>(SclxSupplementalDetailExtension.entry(
                SclxPortableIdentity.supplementalDetail(transactionId, ordinal),
                transactionId,
                detail.getLineOrder(),
                detail.getKind(),
                detail.getEntryRef(),
                detail.getCounterparty(),
                detail.getDescription(),
                detail.getReference(),
                detail.getAmount(),
                detail.getDueDate(),
                detail.getStartDate(),
                detail.getEndDate(),
                detail.getNotes()));
        if (detail.getItemId() != null || detail.getTxnSplit() != null || detail.getItemEffect() != null)
        {
            if (detail.getItemId() == null || detail.getTxnSplit() == null || detail.getItemEffect() == null
                    || detail.getTxnSplit().getTxn() != detail.getTxn())
            {
                throw new IllegalStateException("Cannot export incomplete or foreign supplemental lifecycle links.");
            }
            value.put("lifecycle", new SclxSupplementalLifecycle.Link(detail.getItemId(), detail.getItemEffect().name(),
                    Objects.requireNonNull(exportedLineIds.get(detail.getTxnSplit()), "exported lifecycle split")).value());
        }
        if (detail.getNmrRecipient() != null)
        {
            requireCounterpartyOwnership(detail.getNmrRecipient(), detail.getTxn().getCompany());
            Map<String, Object> facts = new LinkedHashMap<>();
            boolean detailed = detail.getNmrMovement() != null || detail.getNmrEvidenceReference() != null;
            facts.put("version", detailed ? 2 : 1);
            facts.put("recipientId", SclxPortableIdentity.counterparty(
                    detail.getTxn().getCompany().getCode(), detail.getNmrRecipient().getPortableId().toString()));
            if (detailed)
            {
                facts.put("movement", detail.getNmrMovement() == null ? null : detail.getNmrMovement().name());
                facts.put("evidenceReference", detail.getNmrEvidenceReference());
            }
            value.put("nmr", facts);
        }
        if (detail.getMerchantRole() != null)
        {
            Map<String, Object> facts = new LinkedHashMap<>();
            facts.put("version", 1);
            facts.put("role", detail.getMerchantRole().name());
            facts.put("withheldUnconfirmed", detail.getMerchantWithheldUnconfirmed() == null ? null : detail.getMerchantWithheldUnconfirmed().toPlainString());
            facts.put("evidenceReference", detail.getMerchantEvidenceReference());
            facts.put("components", detail.getMerchantComponents().entrySet().stream()
                    .sorted(Comparator.comparing((Map.Entry<TxnSplit, org.nonprofitbookkeeping.model.MerchantComponentKind> e) -> e.getValue().name())
                            .thenComparing(e -> Objects.requireNonNull(exportedLineIds.get(e.getKey()), "exported merchant component")))
                    .map(e -> Map.of("kind", e.getValue().name(), "lineId", exportedLineIds.get(e.getKey()))).toList());
            value.put("merchantSettlement", facts);
        }
        return java.util.Collections.unmodifiableMap(value);
    }

    private static String transactionDescription(Txn transaction)
    {
        if (transaction.getMemo() != null && !transaction.getMemo().isBlank())
        {
            return transaction.getMemo().strip();
        }
        if (transaction.getPayee() != null
                && transaction.getPayee().getDisplayName() != null
                && !transaction.getPayee().getDisplayName().isBlank())
        {
            return transaction.getPayee().getDisplayName().strip();
        }
        return "Accounting transaction";
    }

    private static void requireAccountOwnership(Account account, ChartOfAccounts activeChart)
    {
        SclxChartScope.requireAccount(account, activeChart, "account", "The company snapshot");
    }

    private static void requireFundOwnership(Fund fund, Company company)
    {
        Objects.requireNonNull(fund, "fund");
        if (fund.getCompany() != company)
        {
            throw new IllegalArgumentException("fund is outside the selected company: " + fund.getCode());
        }
    }

    private static void requireActivityOwnership(Activity activity, Company company)
    {
        Objects.requireNonNull(activity, "activity");
        if (activity.getCompany() != company)
        {
            throw new IllegalArgumentException("activity is outside the selected company: " + activity.getCode());
        }
        requireText(activity.getCode(), "activity code");
        requireText(activity.getName(), "activity name");
    }

    private static void requireCounterpartyOwnership(Counterparty counterparty, Company company)
    {
        Objects.requireNonNull(counterparty, "counterparty");
        if (counterparty.getCompany() != company)
        {
            throw new IllegalArgumentException(
                    "counterparty is outside the selected company: " + counterparty.getDisplayName());
        }
        Objects.requireNonNull(counterparty.getPortableId(), "counterparty portableId");
        requireText(counterparty.getDisplayName(), "counterparty display name");
        Objects.requireNonNull(counterparty.getKind(), "counterparty kind");
    }

    private static void requireMerchantOwnership(Merchant merchant, Company company)
    {
        Objects.requireNonNull(merchant, "merchant");
        if (merchant.getCompany() != company)
        {
            throw new IllegalArgumentException(
                    "merchant is outside the selected company: " + merchant.getName());
        }
        Objects.requireNonNull(merchant.getPortableId(), "merchant portableId");
        requireText(merchant.getName(), "merchant name");
    }

    private static void requireBudgetOwnership(BudgetPlan plan, Company company)
    {
        Objects.requireNonNull(plan, "budget plan");
        if (plan.getCompany() != company)
        {
            throw new IllegalArgumentException("budget plan is outside the selected company: " + plan.getName());
        }
    }

    private static void requireBudgetLineOwnership(
            BudgetLine line,
            Company company,
            Set<BudgetPlan> includedBudgetPlans)
    {
        Objects.requireNonNull(line, "budget line");
        if (!includedBudgetPlans.contains(line.getBudgetPlan()))
        {
            throw new IllegalArgumentException("budget line references a plan outside the exported snapshot");
        }
        requireBudgetOwnership(line.getBudgetPlan(), company);
        if (line.getBudgetCategory() == null || line.getBudgetCategory().getCompany() != company)
        {
            throw new IllegalArgumentException("budget line category is outside the selected company");
        }
        if (line.getFund() != null && line.getFund().getCompany() != company)
        {
            throw new IllegalArgumentException("budget line fund is outside the selected company");
        }
    }

    private static void requireTransactionOwnership(
            Txn transaction,
            Company company,
            Set<Txn> includedTransactions,
            Set<Counterparty> includedCounterparties)
    {
        Objects.requireNonNull(transaction, "transaction");
        if (transaction.getCompany() != company)
        {
            throw new IllegalArgumentException("transaction is outside the selected company");
        }
        Objects.requireNonNull(transaction.getPortableId(), "transaction portableId");
        if (transaction.getPayee() != null)
        {
            requireCounterpartyOwnership(transaction.getPayee(), company);
            if (!includedCounterparties.contains(transaction.getPayee()))
            {
                throw new IllegalArgumentException("transaction payee is outside the exported party snapshot");
            }
        }
        if (transaction.getReplacementFor() != null && !includedTransactions.contains(transaction.getReplacementFor()))
        {
            throw new IllegalArgumentException("replacement transaction target is outside the exported snapshot");
        }
        if (transaction.getReversalOf() != null && !includedTransactions.contains(transaction.getReversalOf()))
        {
            throw new IllegalArgumentException("reversal transaction target is outside the exported snapshot");
        }
    }

    private static void requireTransactionLineOwnership(
            TxnSplit line,
            Company company,
            ChartOfAccounts activeChart,
            Set<Txn> includedTransactions,
            Set<Counterparty> includedCounterparties,
            Set<Merchant> includedMerchants)
    {
        Objects.requireNonNull(line, "transaction line");
        if (!includedTransactions.contains(line.getTxn()))
        {
            throw new IllegalArgumentException("transaction line references a transaction outside the exported snapshot");
        }
        requireTransactionOwnership(line.getTxn(), company, includedTransactions, includedCounterparties);
        SclxChartScope.requireAccount(line.getAccount(), activeChart, "account",
                "Journal transaction #" + line.getTxn().getId() + " dated " + line.getTxn().getTxnDate(),
                "Review the entry’s account selection in Journal.",
                SclxOwnershipFailure.Target.JOURNAL, line.getTxn().getId());
        if (line.getFund() != null && !SclxChartScope.sameCompany(line.getFund().getCompany(), company))
        {
            throw new SclxOwnershipFailure("Transaction line fund is outside the selected company.",
                    SclxOwnershipFailure.Target.JOURNAL, line.getTxn().getId());
        }
        requireFundOwnership(line.getFund(), company);
        if (line.getBudgetCategory() != null && line.getBudgetCategory().getCompany() != company)
        {
            throw new SclxOwnershipFailure("Transaction line budget category is outside the selected company.",
                    SclxOwnershipFailure.Target.JOURNAL, line.getTxn().getId());
        }
        if (line.getActivity() != null && line.getActivity().getCompany() != company)
        {
            throw new SclxOwnershipFailure("Transaction line activity is outside the selected company.",
                    SclxOwnershipFailure.Target.JOURNAL, line.getTxn().getId());
        }
        if (line.getMerchant() != null)
        {
            requireMerchantOwnership(line.getMerchant(), company);
            if (!includedMerchants.contains(line.getMerchant()))
            {
                throw new IllegalArgumentException("transaction line merchant is outside the exported party snapshot");
            }
        }
    }

    private static void requireSupplementalDetailOwnership(
            TxnSupplementalLine detail,
            Company company,
            Set<Txn> includedTransactions)
    {
        Objects.requireNonNull(detail, "supplemental detail");
        Txn transaction = Objects.requireNonNull(detail.getTxn(), "supplemental detail transaction");
        if (!includedTransactions.contains(transaction))
        {
            throw new IllegalArgumentException(
                    "supplemental detail references a transaction outside the exported snapshot");
        }
        if (transaction.getCompany() != company)
        {
            throw new IllegalArgumentException(
                    "supplemental detail transaction is outside the selected company");
        }
        SclxSupplementalDetailExtension.entry(
                "validation",
                "validation",
                detail.getLineOrder(),
                detail.getKind(),
                detail.getEntryRef(),
                detail.getCounterparty(),
                detail.getDescription(),
                detail.getReference(),
                detail.getAmount(),
                detail.getDueDate(),
                detail.getStartDate(),
                detail.getEndDate(),
                detail.getNotes());
    }

    private static String nullableSort(Object value)
    {
        return value == null ? "" : value.toString();
    }

    private static <T> Set<T> identitySet(List<T> values)
    {
        Set<T> result = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        result.addAll(values);
        return result;
    }

    private static String requireText(String value, String field)
    {
        if (value == null || value.isBlank())
        {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }
}
