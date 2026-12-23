package org.nonprofitbookkeeping.report;

import com.fasterxml.jackson.databind.JsonNode;
import org.nonprofitbookkeeping.report.template.RenderedSemanticReport;
import org.nonprofitbookkeeping.report.template.SemanticReportRenderer;
import org.nonprofitbookkeeping.report.template.SemanticReportValueSet;
import org.nonprofitbookkeeping.report.template.WorkbookSemanticReportService;
import org.nonprofitbookkeeping.service.FinancialReportDisplayFormat;
import org.nonprofitbookkeeping.service.FinancialReportRenderer;
import org.nonprofitbookkeeping.service.FinancialReportService;
import org.nonprofitbookkeeping.service.SupplementalOpenItemQueryService;

import java.time.LocalDate;
import java.util.Objects;

/** Executes a validated report request against authoritative report projections. */
public final class ReportExecutionService
{
    private final FinancialReportService reports;
    private final FinancialReportDisplayFormat displayFormat;
    private final SemanticAccountingReportQueryService semanticQueries;
    private final AssetInventoryReportQueryService assetInventoryQueries;
    private final SupplementalOpenItemQueryService supplementalQueries;
    private final ReportPresentationMetadata presentationMetadata;

    public ReportExecutionService(
            FinancialReportService reports,
            FinancialReportDisplayFormat displayFormat)
    {
        this(reports, displayFormat, null, null, null, ReportPresentationMetadata.EMPTY);
    }

    public ReportExecutionService(
            FinancialReportService reports,
            FinancialReportDisplayFormat displayFormat,
            SemanticAccountingReportQueryService semanticQueries)
    {
        this(reports, displayFormat, semanticQueries, null, null, ReportPresentationMetadata.EMPTY);
    }

    public ReportExecutionService(
            FinancialReportService reports,
            FinancialReportDisplayFormat displayFormat,
            SemanticAccountingReportQueryService semanticQueries,
            AssetInventoryReportQueryService assetInventoryQueries)
    {
        this(reports, displayFormat, semanticQueries, assetInventoryQueries, null,
                ReportPresentationMetadata.EMPTY);
    }

    public ReportExecutionService(
            FinancialReportService reports,
            FinancialReportDisplayFormat displayFormat,
            SemanticAccountingReportQueryService semanticQueries,
            AssetInventoryReportQueryService assetInventoryQueries,
            ReportPresentationMetadata presentationMetadata)
    {
        this(reports, displayFormat, semanticQueries, assetInventoryQueries, null, presentationMetadata);
    }

    public ReportExecutionService(
            FinancialReportService reports,
            FinancialReportDisplayFormat displayFormat,
            SemanticAccountingReportQueryService semanticQueries,
            AssetInventoryReportQueryService assetInventoryQueries,
            SupplementalOpenItemQueryService supplementalQueries,
            ReportPresentationMetadata presentationMetadata)
    {
        this.reports = Objects.requireNonNull(reports, "reports");
        this.displayFormat = displayFormat == null
                ? FinancialReportDisplayFormat.plain()
                : displayFormat;
        this.semanticQueries = semanticQueries;
        this.assetInventoryQueries = assetInventoryQueries;
        this.supplementalQueries = supplementalQueries;
        this.presentationMetadata = presentationMetadata == null
                ? ReportPresentationMetadata.EMPTY : presentationMetadata;
    }

    public ReportResult execute(ReportRequest request)
    {
        Objects.requireNonNull(request, "request");
        ReportResult result = switch (request.definition().source())
        {
            case SEMANTIC -> executeSemantic(request);
            case SUPPLEMENTAL -> executeSupplemental(request);
            case CORE -> executeCore(request);
        };
        return result.withHeading(ReportHeading.resolve(request, presentationMetadata, displayFormat), displayFormat);
    }

    private ReportResult executeCore(ReportRequest request)
    {
        return switch (request.definition())
        {
            case FUNCTIONAL_EXPENSES -> {
                var filter = (ReportDomainFilter.EventSelection)request.domainFilter();
                yield FunctionalExpenseReportBuilder.result(request,
                        reports.functionalExpenses(request.startDate(), request.endDate(), request.fundCode(), filter.eventId()), displayFormat);
            }
            case TRIAL_BALANCE -> {
                FinancialReportService.TrialBalanceReport report =
                        reports.trialBalance(request.asOfDate(), request.fundCode());
                yield new ReportResult(
                        request,
                        FinancialReportRenderer.renderTrialBalanceText(report, displayFormat),
                        FinancialReportRenderer.renderTrialBalanceCsv(report),
                        null,
                        null,
                        CoreFinancialReportTableBuilder.trialBalance(report, displayFormat));
            }
            case GENERAL_LEDGER_DETAIL -> {
                ReportDomainFilter.AccountSelection filter =
                        (ReportDomainFilter.AccountSelection) request.domainFilter();
                java.util.List<FinancialReportService.GeneralLedgerRow> rows =
                        reports.generalLedgerDetail(
                                request.startDate(),
                                request.endDate(),
                                request.fundCode(),
                                request.rowLimit(),
                                filter.accountId());
                yield new ReportResult(
                        request,
                        FinancialReportRenderer.renderGeneralLedgerText(rows, displayFormat),
                        FinancialReportRenderer.renderGeneralLedgerCsv(rows),
                        null,
                        null,
                        CoreFinancialReportTableBuilder.generalLedger(rows));
            }
            case BALANCE_SHEET -> {
                LocalDate openingDate = previousDay(request.startDate());
                FinancialReportService.BalanceSheetReport opening =
                        reports.balanceSheet(openingDate, request.fundCode());
                FinancialReportService.BalanceSheetReport closing =
                        reports.balanceSheet(request.asOfDate(), request.fundCode());
                FinancialReportService.IncomeStatementReport periodIncome =
                        reports.incomeStatement(
                                request.startDate(),
                                request.endDate(),
                                request.fundCode());
                var table = CoreFinancialReportTableBuilder.balanceSheet(opening, closing, periodIncome,
                        displayFormat, presentationMetadata);
                yield new ReportResult(request,
                        FinancialReportRenderer.renderBalanceSheetText(closing, displayFormat),
                        FinancialReportRenderer.renderBalanceSheetCsv(closing), null, null, table)
                        .withForm(ExchequerStatementForms.balance(table, request, openingDate,
                                presentationMetadata, displayFormat));
            }
            case INCOME_STATEMENT -> {
                FinancialReportService.IncomeStatementReport report =
                        reports.incomeStatement(request.startDate(), request.endDate(), request.fundCode());
                FinancialReportService.BalanceSheetReport opening =
                        reports.balanceSheet(previousDay(request.startDate()), request.fundCode());
                FinancialReportService.BalanceSheetReport closing =
                        reports.balanceSheet(request.endDate(), request.fundCode());
                var table = CoreFinancialReportTableBuilder.incomeStatement(report, opening, closing,
                        displayFormat, presentationMetadata);
                yield new ReportResult(request,
                        FinancialReportRenderer.renderIncomeStatementText(report, displayFormat),
                        FinancialReportRenderer.renderIncomeStatementCsv(report), null, null, table)
                        .withForm(ExchequerStatementForms.income(table, request, presentationMetadata, displayFormat));
            }
            case CHECKS_AND_TRANSFERS -> {
                if (semanticQueries == null) throw new IllegalStateException("Bank payment reporting is unavailable.");
                var account = (ReportDomainFilter.AccountSelection) request.domainFilter();
                yield ChecksAndTransfersForm.result(request,
                        semanticQueries.outgoingPayments(request.asOfDate(), account.accountId()),
                        presentationMetadata, displayFormat);
            }
            case WORKBOOK_TABLES -> {
                if (semanticQueries == null || assetInventoryQueries == null || supplementalQueries == null)
                {
                    throw new IllegalStateException("WorkbookTables requires company-scoped reporting services.");
                }
                yield new WorkbookTablesReport(request, displayFormat, presentationMetadata)
                        .result(supplementalQueries,
                                semanticQueries.statementActivity(request.startDate(), request.endDate()),
                                schedule -> schedule.definition().source() == ReportDefinition.ReportSource.SUPPLEMENTAL
                                        ? executeSupplemental(schedule).tableModel() : semanticSchedule(schedule));
            }
            default -> throw new IllegalArgumentException(
                    "Report is not a core report: " + request.definition().displayName());
        };
    }

    private static LocalDate previousDay(LocalDate value)
    {
        return LocalDate.MIN.equals(value) ? value : value.minusDays(1);
    }

    private ReportResult executeSupplemental(ReportRequest request)
    {
        if (supplementalQueries == null)
        {
            throw new IllegalStateException("Supplemental report query service is unavailable.");
        }
        if (request.definition() == ReportDefinition.MERCHANT_RECEIVABLE_MOVEMENTS)
        {
            return MerchantReceivableReportBuilder.result(request,
                    supplementalQueries.queryMerchantReceivables(request.startDate(), request.endDate()), displayFormat);
        }
        if (request.definition() == ReportDefinition.NMR_PERIOD_MOVEMENTS)
        {
            return NmrPeriodReportBuilder.result(request,
                    supplementalQueries.queryNmrPeriod(request.startDate(), request.endDate()), displayFormat);
        }
        if (request.definition() == ReportDefinition.NMR_LIABILITIES)
        {
            return NmrLiabilityReportBuilder.result(request, supplementalQueries.queryNmr(request.asOfDate()), displayFormat);
        }
        SupplementalOpenItemQueryService.Kind kind =
                SupplementalOpenItemQueryService.Kind.valueOf(request.definition().templateId());
        Long activityId = request.domainFilter() instanceof ReportDomainFilter.EventSelection event
                ? event.eventId() : null;
        return SupplementalOpenItemReportBuilder.result(
                request, supplementalQueries.query(kind, request.asOfDate(), request.fund().id(), activityId), displayFormat);
    }

    private ReportResult executeSemantic(ReportRequest request)
    {
        WorkbookSemanticReportService semantic =
                new WorkbookSemanticReportService(
                        reports, semanticQueries, assetInventoryQueries);
        String templateId = request.definition().templateId();
        JsonNode template = semantic.loadTemplate(templateId);
        SemanticReportValueSet values = semantic.loadValues(request);
        RenderedSemanticReport rendered =
                new SemanticReportRenderer(displayFormat).render(template, values);
        return new ReportResult(
                request,
                rendered.text(),
                rendered.csv(),
                template,
                values,
                SemanticReportTableModelBuilder.build(
                        template,
                        values,
                        displayFormat));
    }

    private ReportTableModel semanticSchedule(ReportRequest request)
    {
        var semantic = new WorkbookSemanticReportService(reports, semanticQueries, assetInventoryQueries);
        return SemanticReportTableModelBuilder.build(semantic.loadTemplate(request.definition().templateId()),
                semantic.loadValues(request), displayFormat, true);
    }
}
