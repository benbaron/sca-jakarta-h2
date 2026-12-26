package org.nonprofitbookkeeping.report;

import jakarta.persistence.EntityManager;
import org.nonprofitbookkeeping.model.AccountFunction;
import org.nonprofitbookkeeping.model.AccountType;
import org.nonprofitbookkeeping.model.FundTransferStatus;
import org.nonprofitbookkeeping.model.NormalBalance;
import org.nonprofitbookkeeping.model.TxnSplit;
import org.nonprofitbookkeeping.persistence.Jpa;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Company-scoped authoritative queries for semantic reports whose predicates
 * cannot be expressed as general-ledger approximations.
 */
public final class SemanticAccountingReportQueryService
{
    private final Jpa jpa;
    private final Supplier<String> companyCodeSupplier;

    public SemanticAccountingReportQueryService(Jpa jpa, Supplier<String> companyCodeSupplier)
    {
        this.jpa = Objects.requireNonNull(jpa, "jpa");
        this.companyCodeSupplier = Objects.requireNonNull(companyCodeSupplier, "companyCodeSupplier");
    }

    /** Activity behind the active-chart Income Statement, with the dimensions stored on each split. */
    public List<StatementActivity> statementActivity(LocalDate start, LocalDate end)
    {
        try (var em = jpa.em())
        {
            return em.createQuery("""
                    select new org.nonprofitbookkeeping.report.SemanticAccountingReportQueryService$StatementActivity(
                        a.accountType, a.code, a.name, t.txnDate, t.id, s.id, f.code,
                        category.name, activity.name, payee.displayName, t.memo, s.amountSigned)
                    from TxnSplit s join s.txn t join s.account a join s.fund f
                    left join s.budgetCategory category left join s.activity activity left join t.payee payee
                    where t.company.code = :company and a.chart = t.company.activeChartOfAccounts
                    and a.active = true and a.posting = true and a.accountType in :types
                    and t.txnDate between :start and :end
                    order by a.code, t.txnDate, t.id, s.id
                    """, StatementActivity.class)
                    .setParameter("company", requireCompanyCode())
                    .setParameter("types", List.of(AccountType.INCOME, AccountType.EXPENSE))
                    .setParameter("start", start)
                    .setParameter("end", end)
                    .getResultList();
        }
    }

    public record StatementActivity(AccountType type, String accountCode, String accountName,
                                    LocalDate date, Long transactionId, Long splitId, String fund,
                                    String budgetCategory, String activity, String payee, String memo,
                                    BigDecimal amount)
    {
    }

    /**
     * Returns only persisted bank-function account splits for the selected company,
     * dates, and optional fund. Totals describe exactly the returned rows.
     */
    public BankActivityResult bankAccountActivity(
            LocalDate start,
            LocalDate end,
            String fundCode,
            int rowLimit)
    {
        LocalDate effectiveStart = Objects.requireNonNull(start, "start");
        LocalDate effectiveEnd = Objects.requireNonNull(end, "end");
        String companyCode = requireCompanyCode();
        String selectedFund = blankToNull(fundCode);

        try (EntityManager em = jpa.em())
        {
            List<Object[]> source = em.createQuery(
                            "select t.txnDate, t.id, coalesce(t.memo, ''), coalesce(p.displayName, ''), " +
                                    "a.code, a.name, f.code, f.name, a.normalBalance, s.amountSigned " +
                                    "from TxnSplit s " +
                                    "join s.txn t " +
                                    "join s.account a " +
                                    "join s.fund f " +
                                    "left join t.payee p " +
                                    "where t.company.code = :companyCode " +
                                    "and a.accountFunction = :bankFunction " +
                                    "and t.txnDate >= :start and t.txnDate <= :end " +
                                    "and (:fundCode is null or f.code = :fundCode) " +
                                    "order by t.txnDate, t.id, s.id", Object[].class)
                    .setParameter("companyCode", companyCode)
                    .setParameter("bankFunction", AccountFunction.BANK)
                    .setParameter("start", effectiveStart)
                    .setParameter("end", effectiveEnd)
                    .setParameter("fundCode", selectedFund)
                    .setMaxResults(normalizeLimit(rowLimit))
                    .getResultList();

            List<BankActivityRow> rows = new ArrayList<>();
            BigDecimal totalDebits = BigDecimal.ZERO;
            BigDecimal totalCredits = BigDecimal.ZERO;
            for (Object[] value : source)
            {
                BigDecimal amount = (BigDecimal) value[9];
                MoneyColumns money = moneyColumns((NormalBalance) value[8], amount);
                totalDebits = totalDebits.add(money.debit());
                totalCredits = totalCredits.add(money.credit());
                rows.add(new BankActivityRow(
                        (LocalDate) value[0],
                        (Long) value[1],
                        (String) value[2],
                        (String) value[3],
                        (String) value[4],
                        (String) value[5],
                        (String) value[6],
                        (String) value[7],
                        money.debit(),
                        money.credit()));
            }
            return new BankActivityResult(List.copyOf(rows), totalDebits, totalCredits);
        }
    }

    /** Outgoing bank instruments and coverage exceptions through the report cutoff. */
    public List<OutgoingPayment> outgoingPayments(LocalDate through, Long accountId)
    {
        try (var em = jpa.em())
        {
            String company = requireCompanyCode();
            var splits = em.createQuery("""
                    select s from TxnSplit s join fetch s.txn t join fetch s.account a left join fetch t.payee
                    where t.company.code = :company and a.chart.company = t.company
                    and a.accountFunction = :bank and a.normalBalance = :debit
                    and t.txnDate <= :through and t.reversalOf is null
                    and (:account is null or a.id = :account)
                    order by t.txnDate, t.id, a.id, s.id
                    """, TxnSplit.class)
                    .setParameter("company", company).setParameter("bank", AccountFunction.BANK)
                    .setParameter("debit", NormalBalance.DEBIT).setParameter("through", through)
                    .setParameter("account", accountId).getResultList();
            Map<BankInstrument, List<TxnSplit>> groups = new LinkedHashMap<>();
            for (var split : splits)
            {
                var key = new BankInstrument(split.getTxn().getId(), split.getAccount().getId(),
                        split.getPaymentMethod(), split.getPaymentReference(), split.getPaymentIssuedOn());
                groups.computeIfAbsent(key, ignored -> new ArrayList<>()).add(split);
            }
            Map<Long, Long> reversalByOriginal = new LinkedHashMap<>();
            for (Object[] row : em.createQuery("""
                    select t.reversalOf.id, t.id from Txn t where t.company.code = :company
                    and t.reversalOf is not null and t.txnDate <= :through order by t.id
                    """, Object[].class).setParameter("company", company).setParameter("through", through).getResultList())
            {
                reversalByOriginal.putIfAbsent((Long) row[0], (Long) row[1]);
            }
            return groups.entrySet().stream().map(entry ->
                    outgoingPayment(entry.getKey(), entry.getValue(), reversalByOriginal, through))
                    .filter(payment -> payment.amount().signum() > 0).toList();
        }
    }

    private static OutgoingPayment outgoingPayment(BankInstrument key, List<TxnSplit> splits,
            Map<Long, Long> reversals, LocalDate through)
    {
        var first = splits.get(0);
        var txn = first.getTxn();
        var account = first.getAccount();
        boolean identified = ("CHECK".equals(key.method()) || "EFT".equals(key.method()))
                && key.reference() != null && !key.reference().isBlank();
        long clearedCount = splits.stream().filter(split -> split.isBankCleared()
                && split.getBankClearedOn() != null && !split.getBankClearedOn().isAfter(through)).count();
        boolean uncertain = splits.stream().anyMatch(split -> split.isBankCleared() != (split.getBankClearedOn() != null))
                || clearedCount > 0 && clearedCount < splits.size();
        LocalDate clearedOn = clearedCount == splits.size() ? splits.stream()
                .map(TxnSplit::getBankClearedOn).max(LocalDate::compareTo).orElse(null) : null;
        boolean reversed = false;
        var chain = new java.util.HashSet<Long>();
        Long correction = reversals.get(txn.getId());
        while (correction != null && chain.add(correction))
        {
            reversed = !reversed;
            correction = reversals.get(correction);
        }
        uncertain |= correction != null;
        String description = txn.getPayee() == null ? "" : txn.getPayee().getDisplayName();
        if (txn.getMemo() != null && !txn.getMemo().isBlank())
            description = description.isBlank() ? txn.getMemo() : description + " — " + txn.getMemo();
        String exception = !identified ? "Payment is not identified as a check or EFT with a reference."
                : uncertain ? "Bank allocations have incomplete or mixed clearing evidence." : "";
        PaymentStatus status = reversed ? PaymentStatus.REVERSED : uncertain ? PaymentStatus.REVIEW
                : clearedOn == null ? PaymentStatus.OUTSTANDING : PaymentStatus.CLEARED;
        return new OutgoingPayment(txn.getId(), account.getCode() + " — " + account.getName(),
                key.method(), key.reference(), txn.getTxnDate(), key.issuedOn(), clearedOn, description,
                splits.stream().map(TxnSplit::getAmountSigned).reduce(BigDecimal.ZERO, BigDecimal::add).negate(),
                status, exception);
    }

    private record BankInstrument(long transactionId, long accountId, String method, String reference, LocalDate issuedOn) {}

    public enum PaymentStatus { OUTSTANDING, CLEARED, REVERSED, REVIEW }

    public record OutgoingPayment(long transactionId, String bankAccount, String method, String reference,
                                  LocalDate journalDate, LocalDate issuedOn, LocalDate clearedOn, String description,
                                  BigDecimal amount, PaymentStatus status, String exception)
    {
        public LocalDate paymentDate() { return issuedOn == null ? journalDate : issuedOn; }
    }

    /**
     * Returns only explicit POSTED fund-transfer records that are linked to a
     * canonical transaction owned by the selected company.
     */
    public List<PostedFundTransferRow> postedFundTransfers(
            LocalDate start,
            LocalDate end,
            int transferLimit)
    {
        LocalDate effectiveStart = Objects.requireNonNull(start, "start");
        LocalDate effectiveEnd = Objects.requireNonNull(end, "end");
        String companyCode = requireCompanyCode();

        try (EntityManager em = jpa.em())
        {
            List<Object[]> source = em.createQuery(
                            "select ft.id, ft.transferDate, t.id, " +
                                    "source.code, source.name, destination.code, destination.name, " +
                                    "ft.amount, coalesce(ft.memo, '') " +
                                    "from FundTransfer ft " +
                                    "join ft.postedTxn t " +
                                    "join ft.fromFund source " +
                                    "join ft.toFund destination " +
                                    "where ft.status = :status " +
                                    "and t.company.code = :companyCode " +
                                    "and source.company = t.company and destination.company = t.company " +
                                    "and ft.transferDate >= :start and ft.transferDate <= :end " +
                                    "order by ft.transferDate, ft.id", Object[].class)
                    .setParameter("status", FundTransferStatus.POSTED)
                    .setParameter("companyCode", companyCode)
                    .setParameter("start", effectiveStart)
                    .setParameter("end", effectiveEnd)
                    .setMaxResults(normalizeLimit(transferLimit))
                    .getResultList();

            List<PostedFundTransferRow> rows = new ArrayList<>();
            for (Object[] value : source)
            {
                rows.add(new PostedFundTransferRow(
                        (Long) value[0],
                        (LocalDate) value[1],
                        (Long) value[2],
                        (String) value[3],
                        (String) value[4],
                        (String) value[5],
                        (String) value[6],
                        (BigDecimal) value[7],
                        (String) value[8]));
            }
            return List.copyOf(rows);
        }
    }

    private String requireCompanyCode()
    {
        String value = companyCodeSupplier.get();
        if (value == null || value.isBlank())
        {
            throw new IllegalStateException("An active company is required to run this report.");
        }
        return value.strip();
    }

    private static int normalizeLimit(int value)
    {
        return value <= 0 ? 500 : value;
    }

    private static String blankToNull(String value)
    {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static MoneyColumns moneyColumns(NormalBalance normalBalance, BigDecimal amount)
    {
        BigDecimal value = amount == null ? BigDecimal.ZERO : amount;
        if (normalBalance == NormalBalance.DEBIT)
        {
            return new MoneyColumns(positive(value), positive(value.negate()));
        }
        return new MoneyColumns(positive(value.negate()), positive(value));
    }

    private static BigDecimal positive(BigDecimal value)
    {
        return value.signum() > 0 ? value : BigDecimal.ZERO;
    }

    private record MoneyColumns(BigDecimal debit, BigDecimal credit)
    {
    }

    public record BankActivityResult(
            List<BankActivityRow> rows,
            BigDecimal totalDebits,
            BigDecimal totalCredits)
    {
        public BankActivityResult
        {
            rows = List.copyOf(rows);
            totalDebits = Objects.requireNonNull(totalDebits, "totalDebits");
            totalCredits = Objects.requireNonNull(totalCredits, "totalCredits");
        }
    }

    public record BankActivityRow(
            LocalDate transactionDate,
            Long transactionId,
            String memo,
            String payee,
            String accountCode,
            String accountName,
            String fundCode,
            String fundName,
            BigDecimal debit,
            BigDecimal credit)
    {
    }

    public record PostedFundTransferRow(
            Long transferId,
            LocalDate transferDate,
            Long transactionId,
            String sourceFundCode,
            String sourceFundName,
            String destinationFundCode,
            String destinationFundName,
            BigDecimal amount,
            String memo)
    {
        public PostedFundTransferRow
        {
            amount = Objects.requireNonNull(amount, "amount");
            if (amount.signum() <= 0)
            {
                throw new IllegalStateException("A posted fund transfer must have a positive amount.");
            }
        }
    }
}
