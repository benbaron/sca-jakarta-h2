package org.nonprofitbookkeeping.report;

import org.nonprofitbookkeeping.model.AccountType;
import org.nonprofitbookkeeping.service.FinancialReportDisplayFormat;
import org.nonprofitbookkeeping.service.SupplementalOpenItemQueryService;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.nonprofitbookkeeping.report.ReportTableModel.RowStyle.*;
import static org.nonprofitbookkeeping.report.ReportTableModel.ValueFormat.*;

/** Arranges the workbook's neighboring schedules as individually readable report forms. */
final class WorkbookTablesReport
{
    private final FinancialReportDisplayFormat format;
    private final ReportPresentationMetadata company;
    private final ReportRequest request;
    private final String cutoff;
    private final String period;

    WorkbookTablesReport(ReportRequest request, FinancialReportDisplayFormat format, ReportPresentationMetadata company)
    {
        this.request = request;
        this.format = format;
        this.company = company;
        cutoff = "As of " + format.formatDate(request.asOfDate());
        period = format.formatDate(request.startDate()) + " to " + format.formatDate(request.endDate());
    }

    ReportResult result(
            SupplementalOpenItemQueryService openItems,
            List<SemanticAccountingReportQueryService.StatementActivity> activity,
            Function<ReportRequest, ReportTableModel> supportingTable)
    {
        List<ReportTableModel> schedules = new ArrayList<>();
        schedules.add(openItems(openItems, SupplementalOpenItemQueryService.Kind.RECEIVABLE, ReportDefinition.ACCOUNTS_RECEIVABLE));
        schedules.add(supporting(supportingTable, ReportDefinition.INVENTORY_VALUATION, "Inventory",
                "rowType itemName itemType accountCode quantity unit totalValue notes"));
        schedules.add(supporting(supportingTable, ReportDefinition.FIXED_ASSET_REGISTER, "Fixed Assets",
                "rowType assetName acquisitionDate accountCode recognizedCost recognizedContra bookValue notes"));
        schedules.add(supporting(supportingTable, ReportDefinition.FIXED_ASSET_DEPRECIATION, "Depreciation",
                "rowType date assetName accountCode txnId amount remainingDepreciable notes"));
        schedules.add(openItems(openItems, SupplementalOpenItemQueryService.Kind.PREPAID_EXPENSE, ReportDefinition.PREPAID_EXPENSES));
        schedules.add(openItems(openItems, SupplementalOpenItemQueryService.Kind.OTHER_ASSET, ReportDefinition.OTHER_ASSETS));
        schedules.add(openItems(openItems, SupplementalOpenItemQueryService.Kind.DEFERRED_REVENUE, ReportDefinition.DEFERRED_REVENUE));
        schedules.add(openItems(openItems, SupplementalOpenItemQueryService.Kind.PAYABLE, ReportDefinition.ACCOUNTS_PAYABLE));
        schedules.add(openItems(openItems, SupplementalOpenItemQueryService.Kind.OTHER_LIABILITY, ReportDefinition.OTHER_LIABILITIES));
        schedules.add(statement("Income Detail", AccountType.INCOME, activity));
        schedules.add(statement("Expense Detail", AccountType.EXPENSE, activity));
        schedules.add(supporting(supportingTable, ReportDefinition.FUND_TRANSFERS, "Transfers Between Funds",
                "rowType transferDate txnId transferId fundCode counterFundCode netEffect memo"));
        schedules.add(supporting(supportingTable, ReportDefinition.INVENTORY_MOVEMENT_HISTORY, "Inventory Movements",
                "rowType date itemName txnId quantityChange signedValue accountingState notes"));
        schedules.add(supporting(supportingTable, ReportDefinition.PROPERTY_CUSTODY_TRANSFERS, "Property Custody",
                "date eventId eventType subjectName quantity guardian location accounting"));
        schedules.add(supporting(supportingTable, ReportDefinition.NMR_PERIOD_MOVEMENTS, "NMR Movements",
                "record recipient event transaction movement opening change closing status"));
        schedules.add(0, index(schedules));
        var form = new ReportForm(request.definition().displayName(), company.companyHeading(),
                period + " | All funds", company.currency(), true, schedules, List.of(), false, true);
        return new ReportResult(request, ReportFormText.render(form, format, false),
                ReportFormText.render(form, format, true), null, null).withForm(form);
    }

    private ReportTableModel index(List<ReportTableModel> schedules)
    {
        List<ReportTableModel.Row> rows = new ArrayList<>();
        schedules.forEach(schedule -> rows.add(new ReportTableModel.Row(DETAIL,
                Map.of("schedule", schedule.title(), "basis", schedule.subtitle()))));
        rows.add(coverageGap("Fundraising, events, donations and other income",
                "See Income Detail for recorded accounts, budget categories and events. Gross receipts, "
                        + "processing fees and refunds require explicit classification."));
        rows.add(coverageGap("Advertising, bad debts, fees, insurance, other and donation expenses",
                "See Expense Detail for recorded accounts and budget categories. Dedicated workbook categories "
                        + "and recipient FEIN totals require separate mapping."));
        rows.add(coverageGap("Cost of sales", "Inventory Movements shows posted and unlinked movements. "
                + "An inventory issue alone does not establish a sale or a cost of sales."));
        rows.add(coverageGap("Internal and external branch transfers",
                "The workbook's four incoming/outgoing schedules require branch and transfer classifications. "
                        + "Transfers Between Funds covers funds within this company."));
        return new ReportTableModel("workbook-tables-index", "Schedules", "Supporting schedules for the selected company and period.",
                List.of(column("schedule", "Schedule", TEXT, 230), column("basis", "Source and coverage", TEXT, 500)), rows);
    }

    private static ReportTableModel.Row coverageGap(String name, String explanation)
    {
        return new ReportTableModel.Row(STATUS_WARNING, Map.of("schedule", name, "basis", explanation));
    }

    private ReportTableModel openItems(SupplementalOpenItemQueryService query,
                                      SupplementalOpenItemQueryService.Kind kind, ReportDefinition definition)
    {
        var projection = query.query(kind, request.asOfDate(), null, null);
        var source = SupplementalOpenItemReportBuilder.table(supportRequest(definition), projection, projection.rows());
        var rows = new ArrayList<ReportTableModel.Row>();
        for (var sourceRow : source.rows())
        {
            Map<String, Object> values = new LinkedHashMap<>(sourceRow.values());
            var control = values.get("ledger") != null;
            values.put("label", joinValues(values, control
                    ? List.of("account", "description", "status", "notes")
                    : List.of("counterparty", "description", "entryRef", "status", "notes")));
            values.put("detail", control ? sourceRow.value("explained") : sourceRow.value("open"));
            rows.add(new ReportTableModel.Row(sourceRow.style(), values));
        }
        if (rows.isEmpty())
        {
            rows.add(new ReportTableModel.Row(NOTE, Map.of("label", "No items or control balances at the cutoff.")));
        }
        else
        {
            rows.add(new ReportTableModel.Row(TOTAL, Map.of("label", "Open items total (authoritative positive balances)",
                    "detail", projection.openAmount())));
        }
        return new ReportTableModel(definition.id(), source.title(),
                cutoff + " • Journal supplemental items and control accounts. "
                        + (projection.ready() ? "No allocation gaps reported." : "Review allocation gaps before relying on this schedule."),
                List.of(column("label", "Item or control", TEXT, 315),
                        column("date", "Date", DATE, 85), column("transaction", "Txn", NUMBER, 72),
                        column("ledger", "Ledger", MONEY, 85), column("detail", "Open / Explained", MONEY, 105),
                        column("unmatched", "Unmatched", MONEY, 82), column("difference", "Difference", MONEY, 82)),
                rows);
    }

    private ReportTableModel supporting(Function<ReportRequest, ReportTableModel> load,
                                        ReportDefinition definition, String name, String keys)
    {
        var source = load.apply(supportRequest(definition));
        var columns = Stream.of(keys.split(" "))
                .map(key -> source.columns().stream().filter(c -> c.key().equals(key)).findFirst().orElseThrow(
                        () -> new IllegalStateException("Missing field " + key + " in " + source.title())))
                .map(c -> column(c.key(), c.label(), c.format(), printWidth(c)))
                .toList();
        List<ReportTableModel.Row> rows = new ArrayList<>(source.rows());
        long sourceRows = switch (definition)
        {
            case INVENTORY_VALUATION -> rows.stream().filter(row -> row.value("itemId") != null).count();
            case FIXED_ASSET_REGISTER -> rows.stream().filter(row -> row.value("assetId") != null).count();
            case FUND_TRANSFERS -> rows.stream().filter(row -> "Transfer source".equals(row.value("rowType"))).count();
            case INVENTORY_MOVEMENT_HISTORY -> rows.stream().filter(row -> row.value("movementId") != null).count();
            case PROPERTY_CUSTODY_TRANSFERS -> rows.stream().filter(row -> row.value("eventId") != null).count();
            default -> 0; // Depreciation and NMR already report their underlying detail limits.
        };
        if (sourceRows >= ReportRequest.MAX_ROW_LIMIT)
        {
            rows.add(0, new ReportTableModel.Row(STATUS_WARNING, Map.of(columns.get(0).key(),
                    "The source report reached its detail capacity. Some detail or detail-based totals may be incomplete.")));
        }
        String range = definition.dateMode() == ReportDefinition.DateMode.AS_OF ? cutoff : period;
        return new ReportTableModel(definition.id(), name, range + " • " + source.subtitle(), columns, rows);
    }

    private ReportRequest supportRequest(ReportDefinition definition)
    {
        return new ReportRequest(definition, request.startDate(), request.endDate(), request.fund(), ReportRequest.MAX_ROW_LIMIT);
    }

    private ReportTableModel statement(String title, AccountType type,
                                       List<SemanticAccountingReportQueryService.StatementActivity> activity)
    {
        var rows = new ArrayList<ReportTableModel.Row>();
        var accounts = activity.stream().filter(line -> line.type() == type)
                .collect(Collectors.groupingBy(SemanticAccountingReportQueryService.StatementActivity::accountCode,
                        LinkedHashMap::new, Collectors.toList()));
        BigDecimal total = BigDecimal.ZERO;
        for (var account : accounts.values())
        {
            var first = account.get(0);
            var name = first.accountCode() + " — " + first.accountName();
            BigDecimal subtotal = BigDecimal.ZERO;
            for (var line : account)
            {
                var dimensions = Stream.of(line.fund(), line.budgetCategory(), line.activity())
                        .map(value -> value == null || value.isBlank() ? "—" : value).collect(Collectors.joining(" / "));
                var description = Stream.of(line.payee(), line.memo())
                        .filter(Objects::nonNull).filter(value -> !value.isBlank()).collect(Collectors.joining(" — "));
                rows.add(new ReportTableModel.Row(DETAIL, Map.of("account", name, "date", line.date(),
                        "journal", line.transactionId() + " / " + line.splitId(), "dimensions", dimensions,
                        "description", description, "amount", line.amount())));
                subtotal = subtotal.add(line.amount());
            }
            rows.add(new ReportTableModel.Row(TOTAL, Map.of("account", name + " subtotal", "amount", subtotal)));
            total = total.add(subtotal);
        }
        rows.add(new ReportTableModel.Row(TOTAL, Map.of("account", "Period total", "amount", total)));
        return new ReportTableModel(type == AccountType.INCOME ? "workbook-income-detail" : "workbook-expense-detail",
                title, period + " • Active-chart Journal splits by account, with recorded classifications.",
                List.of(column("account", "Account", TEXT, 180), column("date", "Date", DATE, 80),
                        column("journal", "Txn / Split", TEXT, 80),
                        column("dimensions", "Fund / Budget category / Event", TEXT, 145),
                        column("description", "Payee / Memo", TEXT, 160), column("amount", "Net amount", MONEY, 88)), rows);
    }

    private static double printWidth(ReportTableModel.Column column)
    {
        return switch (column.format())
        {
            case MONEY -> 86;
            case DATE, NUMBER -> 74;
            case TEXT -> Math.min(170, column.preferredWidth() * 0.68);
        };
    }

    private static ReportTableModel.Column column(String key, String label, ReportTableModel.ValueFormat format, double width)
    {
        return new ReportTableModel.Column(key, label, format, width);
    }

    private static String joinValues(Map<String, Object> values, List<String> keys)
    {
        return keys.stream().map(values::get).filter(Objects::nonNull).map(Object::toString)
                .filter(value -> !value.isBlank()).collect(Collectors.joining(" • "));
    }
}
