package org.nonprofitbookkeeping.report;

import org.nonprofitbookkeeping.service.FinancialReportDisplayFormat;
import org.nonprofitbookkeeping.service.SupplementalOpenItemQueryService;
import java.util.Set;
import java.util.function.Function;

/** Trusted classpath extension for the host's typed report slots. Providers must be stateless. */
public interface ReportPlugin
{
    /**
     * Identifies the optional definitions supplied together.
     * @return complete set of report slots owned by this provider
     */
    Set<ReportDefinition> reports();

    /**
     * Identifies existing statements with alternate print and preview layouts.
     * @return statements with an optional form
     */
    Set<ReportDefinition> layouts();

    /**
     * Builds an optional result using the host's company-scoped services.
     * @param request validated report selection
     * @param context active report services and presentation settings
     * @return result before the common heading is applied
     */
    ReportResult execute(ReportRequest request, Context context);

    /**
     * Adds the optional layout to a standard statement without changing its figures.
     * @param statement standard statement
     * @param context current reporting scope
     * @return statement including its alternate form
     */
    ReportResult attachLayout(ReportResult statement, Context context);

    /**
     * Host services kept local to one request.
     * @param queries company accounting projections
     * @param supplemental open item and liability queries
     * @param metadata company presentation
     * @param format amount and date conventions
     * @param schedule builds an existing supporting schedule
     * @param semantic renders the provider's declarative template
     */
    record Context(SemanticAccountingReportQueryService queries, SupplementalOpenItemQueryService supplemental,
                   ReportPresentationMetadata metadata, FinancialReportDisplayFormat format,
                   Function<ReportRequest, ReportTableModel> schedule, Function<ReportRequest, ReportResult> semantic)
    {
    }
}
