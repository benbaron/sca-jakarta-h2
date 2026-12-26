package org.nonprofitbookkeeping.report;

import org.nonprofitbookkeeping.service.FinancialReportDisplayFormat;
import java.util.ArrayList;
import java.util.List;

/** Shared text and CSV rendering for standard and optional reports. */
public final class ReportTableExport
{
    /** Prevent construction of this stateless renderer. */
    private ReportTableExport()
    {
    }

    /**
     * Renders localized display text alongside raw CSV values.
     * @param request selected period and report
     * @param table typed rows and column definitions
     * @param format company display conventions
     * @return both representations and the original typed table
     */
    public static ReportResult render(ReportRequest request, ReportTableModel table, FinancialReportDisplayFormat format)
    {
        var columns = table.columns();
        var rows = table.rows();
        StringBuilder text = new StringBuilder(table.title()).append('\n').append(table.subtitle()).append('\n');
        text.append(columns.stream().map(ReportTableModel.Column::label).collect(java.util.stream.Collectors.joining(" | "))).append('\n');
        StringBuilder csv = new StringBuilder();
        csv.append(columns.stream().map(c -> quote(c.key())).collect(java.util.stream.Collectors.joining(","))).append('\n');
        csv.append(columns.stream().map(c -> quote(c.key().equals("status") ? table.subtitle() : "")).collect(java.util.stream.Collectors.joining(","))).append('\n');
        for (var row : rows)
        {
            List<String> displayed = new ArrayList<>();
            List<String> raw = new ArrayList<>();
            for (var column : columns)
            {
                Object value = row.values().get(column.key());
                raw.add(quote(value == null ? "" : value.toString()));
                displayed.add(value == null ? "" : value instanceof java.math.BigDecimal amount ? format.formatMoney(amount)
                        : value instanceof java.time.LocalDate date ? format.formatDate(date) : value.toString());
            }
            text.append(String.join(" | ", displayed)).append('\n');
            csv.append(String.join(",", raw)).append('\n');
        }
        return new ReportResult(request, text.toString(), csv.toString(), null, null, table);
    }

    /**
     * Escapes embedded CSV quotes.
     * @param text raw field
     * @return quoted field
     */
    private static String quote(String text)
    {
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }
}
