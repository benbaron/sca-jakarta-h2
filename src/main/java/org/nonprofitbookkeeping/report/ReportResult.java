package org.nonprofitbookkeeping.report;

import com.fasterxml.jackson.databind.JsonNode;
import org.nonprofitbookkeeping.report.template.SemanticReportValueSet;
import org.nonprofitbookkeeping.service.FinancialReportDisplayFormat;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Result generated from one immutable ReportRequest.
 *
 * <p>A semantic result may also carry a structured table model for binary
 * export while its JavaFX preview continues to use the semantic template.</p>
 */
public record ReportResult(
        ReportRequest request,
        String text,
        String csv,
        JsonNode semanticTemplate,
        SemanticReportValueSet semanticValues,
        ReportTableModel tableModel,
        ReportForm form)
{
    public ReportResult(ReportRequest request, String text, String csv, JsonNode semanticTemplate,
            SemanticReportValueSet semanticValues, ReportTableModel tableModel)
    {
        this(request, text, csv, semanticTemplate, semanticValues, tableModel, null);
    }

    public ReportResult withForm(ReportForm reportForm)
    {
        return new ReportResult(request, text, csv, semanticTemplate, semanticValues, tableModel, reportForm);
    }

    ReportResult withHeading(ReportHeading heading, FinancialReportDisplayFormat format)
    {
        var table = tableModel == null ? null : new ReportTableModel(tableModel.id(), tableModel.title(),
                tableModel.subtitle(), heading.lines(), tableModel.columns(), tableModel.rows());
        var headedForm = form == null ? null : form.withHeading(heading);
        String headedText = table == null && headedForm != null
                ? ReportFormText.render(headedForm, format, false)
                : heading.lines().stream().map(ReportTableModel.HeaderLine::text)
                        .collect(Collectors.joining("\n", "", "\n\n")) + text;
        return new ReportResult(request, headedText, csv, semanticTemplate, semanticValues, table, headedForm);
    }

    public List<ReportTableModel.HeaderLine> headerLines()
    {
        if (tableModel != null) return tableModel.headerLines();
        return form == null ? List.of() : form.heading().lines();
    }

    public ReportResult(
            ReportRequest request,
            String text,
            String csv,
            JsonNode semanticTemplate,
            SemanticReportValueSet semanticValues)
    {
        this(request, text, csv, semanticTemplate, semanticValues, null);
    }

    public ReportResult
    {
        if (request == null)
        {
            throw new IllegalArgumentException("request is required.");
        }
        text = text == null ? "" : text;
        csv = csv == null ? "" : csv;
        if ((semanticTemplate == null) != (semanticValues == null))
        {
            throw new IllegalArgumentException("Semantic template and values must be supplied together.");
        }
    }

    public boolean semantic()
    {
        return semanticTemplate != null;
    }

    public boolean tabular()
    {
        return tableModel != null;
    }
}
