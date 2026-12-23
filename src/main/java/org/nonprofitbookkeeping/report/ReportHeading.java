package org.nonprofitbookkeeping.report;

import org.nonprofitbookkeeping.service.FinancialReportDisplayFormat;

import java.util.ArrayList;
import java.util.List;

/** Company, optional captions and reporting scope shared by all human-readable report formats. */
public record ReportHeading(String companyName, List<String> captions, String scope, String currency)
{
    public ReportHeading
    {
        captions = List.copyOf(captions);
    }

    static ReportHeading resolve(ReportRequest request, ReportPresentationMetadata company,
            FinancialReportDisplayFormat format)
    {
        var options = request.headerOptions();
        return new ReportHeading(options.companyName().isBlank() ? company.companyHeading() : options.companyName(),
                options.lines(), request.reportingScope(format::formatDate), company.currency());
    }

    public List<ReportTableModel.HeaderLine> lines()
    {
        var lines = new ArrayList<ReportTableModel.HeaderLine>();
        if (!companyName.isBlank())
        {
            lines.add(new ReportTableModel.HeaderLine(companyName, "", ReportTableModel.HeaderStyle.PRIMARY));
        }
        captions.forEach(caption -> lines.add(new ReportTableModel.HeaderLine(
                caption, "", ReportTableModel.HeaderStyle.SECONDARY)));
        lines.add(new ReportTableModel.HeaderLine(scopeLine(), "", ReportTableModel.HeaderStyle.SECONDARY));
        return List.copyOf(lines);
    }

    private String scopeLine()
    {
        return currency.isBlank() ? scope : scope + " | " + currency;
    }
}
