package org.nonprofitbookkeeping.report;

import org.junit.jupiter.api.Test;
import org.nonprofitbookkeeping.report.template.SemanticReportTemplateLoader;
import org.nonprofitbookkeeping.service.FinancialReportService;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.nonprofitbookkeeping.report.ReportDefinition.*;

/** Runs in separate JVMs against the two actual distribution classpaths during verify. */
class ReportPluginPackagingIT
{
    /**
     * Exercises all reports with the actual distribution dependencies.
     * @param directory temporary company database
     * @throws Exception if any report fails to execute
     */
    @Test void verifyReportExecution(@org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws Exception
    {
        new ExchequerReportFormsTest().everyReportUsesTheSameCompanyAndScopeParameters(directory);
    }

    /** Confirms the provider, definitions, forms and template travel together. */
    @Test void verifyDistribution()
    {
        boolean installed = Boolean.parseBoolean(System.getProperty("expectedPlugin"));
        String location = ReportDefinition.class.getProtectionDomain().getCodeSource().getLocation().toString();
        assertTrue(location.endsWith(".jar"), location);
        var catalog = ReportDefinition.catalog();
        assertTrue(catalog.containsAll(List.of(TRIAL_BALANCE, GENERAL_LEDGER_DETAIL, BALANCE_SHEET,
                INCOME_STATEMENT, TRANSACTIONS_LIST, ALL_CHECKS_TFRS, FUND_TRANSFERS)));
        var optional = Set.of(WORKBOOK_SUMMARY, WORKBOOK_TABLES, CHECKS_AND_TRANSFERS,
                NMR_LIABILITIES, NMR_PERIOD_MOVEMENTS);
        for (var definition : optional)
            assertEquals(installed, catalog.contains(definition), definition.id());
        for (var definition : List.of(BALANCE_SHEET, INCOME_STATEMENT))
            assertEquals(installed, ReportPlugins.findLayout(definition) != null);
        for (String name : List.of("ScaReports", "ChecksAndTransfersForm", "ExchequerStatementForms",
                "WorkbookTablesReport", "NmrLiabilityReportBuilder", "NmrPeriodReportBuilder"))
        {
            var resource = ReportDefinition.class.getResource(name + ".class");
            if (installed)
                assertTrue(resource != null && resource.toString().contains("-sca-reports.jar!"), name);
            else
                assertNull(resource, name);
        }
        if (installed)
        {
            assertEquals("WorkbookSummary", SemanticReportTemplateLoader.load("WorkbookSummary").get("templateId").asText());
            var provider = ReportPlugins.requireProvider(WORKBOOK_SUMMARY);
            assertThrows(IllegalArgumentException.class, () -> new ReportPlugins(List.of(provider, provider)));
        }
        else
        {
            assertThrows(IllegalArgumentException.class, () -> SemanticReportTemplateLoader.load("WorkbookSummary"));
            var execution = new ReportExecutionService(new FinancialReportService(null), null);
            for (var definition : optional)
            {
                var request = new ReportRequest(definition, LocalDate.of(2026, 1, 1),
                        LocalDate.of(2026, 3, 31), null, 100);
                var failure = assertThrows(IllegalStateException.class, () -> execution.execute(request));
                assertTrue(failure.getMessage().contains("plugin required"));
            }
        }
    }
}
