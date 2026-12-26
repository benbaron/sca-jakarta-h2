package org.nonprofitbookkeeping.report;

import org.nonprofitbookkeeping.service.FinancialReportDisplayFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.stream.Collectors;

/** Text and CSV views of printable report sections. */
public final class ReportFormText
{
    private ReportFormText() {}

    public static String render(ReportForm form, FinancialReportDisplayFormat format, boolean csv)
    {
        if (form.separateSections()) return renderSchedules(form, format, csv);
        var columns = form.sections().get(0).columns();
        var output = new StringBuilder();
        if (csv) output.append("Section,").append(columns.stream().map(c -> quote(c.label()))
                .collect(Collectors.joining(","))).append('\n');
        else appendHeading(output, form);
        for (var section : form.sections())
        {
            if (!csv) output.append('\n').append(section.title()).append('\n');
            for (var row : section.rows())
            {
                if (csv) output.append(quote(section.title())).append(',');
                output.append(columns.stream().map(c -> value(row.value(c.key()), format, csv))
                        .collect(Collectors.joining(csv ? "," : " | "))).append('\n');
            }
        }
        if (!csv) form.notes().forEach(note -> output.append(note).append('\n'));
        return output.toString();
    }

    private static String renderSchedules(ReportForm form, FinancialReportDisplayFormat format, boolean csv)
    {
        var output = new StringBuilder();
        if (csv) output.append("Company,Scope,Currency,Schedule,Basis,Row,Field,Value\n");
        else appendHeading(output, form);
        for (var schedule : form.sections())
        {
            if (!csv)
            {
                output.append('\n').append(schedule.title()).append('\n').append(schedule.subtitle()).append('\n');
                output.append(schedule.columns().stream().map(ReportTableModel.Column::label)
                        .collect(Collectors.joining(" | "))).append('\n');
            }
            var heading = form.heading();
            String prefix = String.join(",", quote(heading.companyName()), quote(heading.scope()), quote(heading.currency()),
                    quote(schedule.title()), quote(schedule.subtitle())) + ",";
            int index = 0;
            for (var row : schedule.rows())
            {
                index++;
                if (csv)
                {
                    for (var column : schedule.columns())
                    {
                        Object cell = row.value(column.key());
                        if (cell == null || "".equals(cell)) continue;
                        output.append(prefix).append(index).append(',').append(quote(column.label())).append(',')
                                .append(value(cell, format, true)).append('\n');
                    }
                }
                else
                {
                    output.append(schedule.columns().stream().map(column -> {
                        Object cell = row.value(column.key());
                        return cell instanceof BigDecimal decimal && column.format() != ReportTableModel.ValueFormat.MONEY
                                ? decimal.toPlainString() : value(cell, format, false);
                    })
                            .collect(Collectors.joining(" | "))).append('\n');
                }
            }
        }
        return output.toString();
    }

    private static void appendHeading(StringBuilder output, ReportForm form)
    {
        form.heading().lines().forEach(line -> output.append(line.text()).append('\n'));
        output.append(form.title()).append('\n');
    }

    private static String value(Object value, FinancialReportDisplayFormat format, boolean csv)
    {
        if (value == null) return "";
        if (value instanceof BigDecimal amount) return csv ? amount.toPlainString() : format.formatMoney(amount);
        if (value instanceof LocalDate date) return csv ? date.toString() : format.formatDate(date);
        return csv ? quote(value.toString()) : value.toString();
    }

    private static String quote(String text)
    {
        String trimmed = text.stripLeading();
        if (!trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0)) >= 0) text = "'" + text;
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }
}
