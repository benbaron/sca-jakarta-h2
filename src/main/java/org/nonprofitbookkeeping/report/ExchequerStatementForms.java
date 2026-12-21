package org.nonprofitbookkeeping.report;

import org.nonprofitbookkeeping.service.FinancialReportDisplayFormat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.nonprofitbookkeeping.report.ReportTableModel.RowStyle.SECTION;
import static org.nonprofitbookkeeping.report.ReportTableModel.RowStyle.TOTAL;
import static org.nonprofitbookkeeping.report.ReportTableModel.ValueFormat.MONEY;
import static org.nonprofitbookkeeping.report.ReportTableModel.ValueFormat.TEXT;

/** Arranges existing statement figures into the approved printed sections. */
final class ExchequerStatementForms
{
    private ExchequerStatementForms() {}

    static ReportForm balance(ReportTableModel table, ReportRequest request, LocalDate beginning,
            ReportPresentationMetadata metadata, FinancialReportDisplayFormat format)
    {
        var columns = List.of(column("description", "Account or category", false, 285),
                column("beginning", "Beginning", true, 92), column("ending", "Ending", true, 92),
                column("difference", "Change", true, 92));
        var tieOut = List.of(columns.get(0), column("ending", "Amount", true, 105));
        var sections = new ArrayList<ReportTableModel>();
        String title = "";
        var rows = new ArrayList<ReportTableModel.Row>();
        int sectionIndex = 0;
        for (var row : table.rows())
        {
            if (row.style() == SECTION)
            {
                if (!rows.isEmpty()) sections.add(section("balance", sectionIndex++, title, columns, rows));
                rows.clear();
                title = switch (String.valueOf(row.value("description")))
                {
                    case "Cash and bank account breakout" -> "Cash breakout";
                    case "NET WORTH" -> "Net worth";
                    default -> String.valueOf(row.value("description"));
                };
            }
            else if (row.style() == TOTAL && "Change in Net Worth".equals(row.value("description")))
            {
                sections.add(section("balance", sectionIndex++, title, columns, rows));
                rows.clear();
                title = "Reconciliation to Income Statement";
                columns = tieOut;
                rows.add(row);
            }
            else rows.add(row);
        }
        sections.add(section("balance", sectionIndex, title, columns, rows));
        return new ReportForm("Balance Statement", metadata.companyHeading(),
                "Beginning " + format.formatDate(beginning) + "  •  Ending " + format.formatDate(request.endDate())
                        + "  •  " + request.fund().displayLabel(),
                metadata.currency(), false, sections,
                List.of("Cash includes accounts classified as Cash. Review outstanding payments separately in Checks and Transfers."),
                true);
    }

    static ReportForm income(ReportTableModel table, ReportRequest request,
            ReportPresentationMetadata metadata, FinancialReportDisplayFormat format)
    {
        var label = column("description", "Category", false, 265);
        var incomeColumns = List.of(label, column("gross", "Gross", true, 91),
                column("cost", "Cost / Refunds", true, 91), column("total", "Net", true, 91));
        var expenseColumns = new ArrayList<ReportTableModel.Column>();
        expenseColumns.add(label);
        table.columns().stream().filter(column -> column.key().startsWith("allocation"))
                .map(column -> column(column.key(), column.label(), true, 77))
                .forEach(expenseColumns::add);
        expenseColumns.add(column("total", "Total", true, 91));
        var sections = new ArrayList<ReportTableModel>();
        var rows = new ArrayList<ReportTableModel.Row>();
        for (var row : table.rows())
        {
            if (row.style() == SECTION)
            {
                if (!rows.isEmpty())
                {
                    sections.add(section("income", 0, "Income", incomeColumns, rows));
                    rows.clear();
                }
            }
            else if (row.style() == TOTAL && "Change in Net Worth, from Balance Statement".equals(row.value("description")))
            {
                sections.add(section("income", 1, "Expenses", expenseColumns, rows));
                rows.clear();
                rows.add(row);
            }
            else rows.add(row);
        }
        sections.add(section("income", 2, "Reconciliation to Balance Statement",
                List.of(label, column("total", "Amount", true, 105)), rows));
        return new ReportForm("Income Statement", metadata.companyHeading(),
                format.formatDate(request.startDate()) + " through " + format.formatDate(request.endDate())
                        + "  •  " + request.fund().displayLabel(),
                metadata.currency(), expenseColumns.size() > 5, sections,
                List.of("Gross and Cost / Refunds reflect the statement account balances. Separate costs require posted classification.",
                        "Expense columns follow the active chart."), true);
    }

    private static ReportTableModel section(String id, int index, String title,
            List<ReportTableModel.Column> columns, List<ReportTableModel.Row> rows)
    {
        return new ReportTableModel("exchequer-" + id + "-" + index, title, "", columns, rows);
    }

    private static ReportTableModel.Column column(String key, String title, boolean money, int width)
    {
        return new ReportTableModel.Column(key, title, money ? MONEY : TEXT, width);
    }
}
