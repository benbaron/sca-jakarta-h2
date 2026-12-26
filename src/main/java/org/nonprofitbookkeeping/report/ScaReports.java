package org.nonprofitbookkeeping.report;

import java.time.LocalDate;
import java.util.Set;
import static org.nonprofitbookkeeping.report.ReportDefinition.*;

/** SCA reports distributed in the optional reports JAR. */
public final class ScaReports implements ReportPlugin
{
    /** {@inheritDoc} */
    @Override public Set<ReportDefinition> reports()
    {
        return Set.of(WORKBOOK_SUMMARY, WORKBOOK_TABLES, CHECKS_AND_TRANSFERS, NMR_LIABILITIES, NMR_PERIOD_MOVEMENTS);
    }

    /** {@inheritDoc} */
    @Override public Set<ReportDefinition> layouts()
    {
        return Set.of(BALANCE_SHEET, INCOME_STATEMENT);
    }

    /** {@inheritDoc} */
    @Override public ReportResult attachLayout(ReportResult statement, Context context)
    {
        var request = statement.request();
        var start = request.startDate();
        var opening = LocalDate.MIN.equals(start) ? start : start.minusDays(1);
        var table = statement.tableModel();
        return statement.withForm(switch (request.definition())
        {
            case BALANCE_SHEET -> ExchequerStatementForms.balance(table, request, opening,
                    context.metadata(), context.format());
            case INCOME_STATEMENT -> ExchequerStatementForms.income(table, request,
                    context.metadata(), context.format());
            default -> throw new IllegalArgumentException("Unsupported statement layout");
        });
    }

    /** {@inheritDoc} */
    @Override public ReportResult execute(ReportRequest request, Context context)
    {
        var queries = context.queries();
        var supplemental = context.supplemental();
        var format = context.format();
        if (supplemental == null && request.definition().source() == ReportSource.SUPPLEMENTAL)
            throw new IllegalStateException("Supplemental reporting is unavailable.");
        return switch (request.definition())
        {
            case WORKBOOK_SUMMARY -> context.semantic().apply(request);
            case CHECKS_AND_TRANSFERS ->
            {
                if (queries == null)
                    throw new IllegalStateException("Bank payment reporting is unavailable.");
                var account = (ReportDomainFilter.AccountSelection) request.domainFilter();
                yield ChecksAndTransfersForm.result(request,
                        queries.outgoingPayments(request.asOfDate(), account.accountId()), context.metadata(), format);
            }
            case WORKBOOK_TABLES ->
            {
                if (queries == null || supplemental == null)
                    throw new IllegalStateException("WorkbookTables requires company-scoped reporting services.");
                yield new WorkbookTablesReport(request, format, context.metadata()).result(supplemental,
                        queries.statementActivity(request.startDate(), request.endDate()), context.schedule());
            }
            case NMR_PERIOD_MOVEMENTS -> NmrPeriodReportBuilder.result(request,
                    supplemental.queryNmrPeriod(request.startDate(), request.endDate()), format);
            case NMR_LIABILITIES -> NmrLiabilityReportBuilder.result(request,
                    supplemental.queryNmr(request.asOfDate()), format);
            default -> throw new IllegalArgumentException("Unsupported SCA report");
        };
    }
}
