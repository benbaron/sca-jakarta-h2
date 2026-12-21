package org.nonprofitbookkeeping.report;

import org.nonprofitbookkeeping.report.SemanticAccountingReportQueryService.OutgoingPayment;
import org.nonprofitbookkeeping.report.SemanticAccountingReportQueryService.PaymentStatus;
import org.nonprofitbookkeeping.service.FinancialReportDisplayFormat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static org.nonprofitbookkeeping.report.ReportTableModel.ValueFormat.*;

final class ChecksAndTransfersForm
{
    private static final List<ReportTableModel.Column> COLUMNS = List.of(
            new ReportTableModel.Column("bank", "Bank account", TEXT, 133),
            new ReportTableModel.Column("reference", "Method / reference", TEXT, 120),
            new ReportTableModel.Column("issued", "Issued / sent", DATE, 82),
            new ReportTableModel.Column("cleared", "Cleared by cutoff", DATE, 95),
            new ReportTableModel.Column("description", "Payee / description", TEXT, 165),
            new ReportTableModel.Column("status", "Status at cutoff", TEXT, 95),
            new ReportTableModel.Column("amount", "Amount", MONEY, 80));

    private ChecksAndTransfersForm() {}

    static ReportResult result(ReportRequest request, List<OutgoingPayment> payments,
            ReportPresentationMetadata metadata, FinancialReportDisplayFormat format)
    {
        var inScope = payments.stream().filter(payment -> !payment.paymentDate().isAfter(request.endDate()))
                .sorted(Comparator.comparing(OutgoingPayment::paymentDate).thenComparingLong(OutgoingPayment::transactionId))
                .toList();
        var outstanding = new ArrayList<ReportTableModel.Row>();
        var sent = new ArrayList<ReportTableModel.Row>();
        var review = new ArrayList<ReportTableModel.Row>();
        BigDecimal outstandingTotal = BigDecimal.ZERO;
        BigDecimal sentTotal = BigDecimal.ZERO;
        for (var payment : inScope)
        {
            boolean inPeriod = !payment.paymentDate().isBefore(request.startDate());
            if (!payment.exception().isBlank())
            {
                if (inPeriod || payment.status() == PaymentStatus.OUTSTANDING || payment.status() == PaymentStatus.REVIEW)
                    review.add(detail(payment, payment.exception(), ReportTableModel.RowStyle.STATUS_WARNING));
                continue;
            }
            var row = detail(payment, switch (payment.status())
            {
                case OUTSTANDING -> "Outstanding";
                case CLEARED -> "Cleared";
                case REVERSED -> "Reversed";
                case REVIEW -> "Review";
            }, ReportTableModel.RowStyle.DETAIL);
            if (payment.status() == PaymentStatus.OUTSTANDING)
            {
                outstanding.add(row);
                outstandingTotal = outstandingTotal.add(payment.amount());
            }
            if (inPeriod)
            {
                sent.add(row);
                if (payment.status() != PaymentStatus.REVERSED) sentTotal = sentTotal.add(payment.amount());
            }
        }
        outstanding.add(total("Total outstanding", outstandingTotal));
        sent.add(total("Total sent excluding reversals", sentTotal));
        var sections = new ArrayList<ReportTableModel>();
        sections.add(section("outstanding", "Outstanding at the report date", outstanding));
        sections.add(section("sent", "Checks written and transfers sent during the reporting period", sent));
        if (!review.isEmpty()) sections.add(section("review", "Payments to review before relying on totals", review));

        var account = (ReportDomainFilter.AccountSelection) request.domainFilter();
        String accountScope = account.accountId() == null ? "All bank accounts" : "Ledger account #" + account.accountId();
        var form = new ReportForm("Checks and Transfers", metadata.companyHeading(),
                format.formatDate(request.startDate()) + " through " + format.formatDate(request.endDate())
                        + "  •  " + accountScope, metadata.currency(), true, sections,
                List.of("Open payments from earlier periods appear in Outstanding. The two section totals cover different sets.",
                        "A Journal date appears when no separate issue date was recorded. Review items are excluded from the totals."), false);
        return new ReportResult(request, ReportFormText.render(form, format, false),
                ReportFormText.render(form, format, true), null, null, null, form);
    }

    private static ReportTableModel.Row detail(OutgoingPayment payment, String status, ReportTableModel.RowStyle style)
    {
        var cells = new java.util.LinkedHashMap<String, Object>();
        cells.put("bank", payment.bankAccount());
        String reference = payment.method() == null ? "" : payment.method();
        if (payment.reference() != null) reference += " " + payment.reference();
        cells.put("reference", reference.strip());
        cells.put("issued", payment.paymentDate());
        cells.put("cleared", payment.clearedOn());
        cells.put("description", payment.description() + " [Journal #" + payment.transactionId() + "]");
        cells.put("status", status);
        cells.put("amount", payment.amount());
        return new ReportTableModel.Row(style, cells);
    }

    private static ReportTableModel.Row total(String label, BigDecimal value)
    {
        return new ReportTableModel.Row(ReportTableModel.RowStyle.TOTAL, Map.of("bank", label, "amount", value));
    }

    private static ReportTableModel section(String id, String title, List<ReportTableModel.Row> rows)
    {
        return new ReportTableModel("checks-and-transfers-" + id, title, "", COLUMNS, rows);
    }
}
