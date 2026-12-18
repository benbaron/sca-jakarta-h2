package org.nonprofitbookkeeping.service;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.nonprofitbookkeeping.model.AuditEvent;
import org.nonprofitbookkeeping.model.Company;
import org.nonprofitbookkeeping.model.NormalBalance;
import org.nonprofitbookkeeping.model.Txn;
import org.nonprofitbookkeeping.model.TxnSplit;
import org.nonprofitbookkeeping.model.TxnSupplementalLine;
import org.nonprofitbookkeeping.persistence.Jpa;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Applies direct edits, deletions, reversals, and replacement transactions.
 */
@ApplicationScoped
public class TransactionCorrectionService
{
    private final Jpa jpa;
    private final Supplier<String> companyCodeSupplier;
    private final AuthorizationGuard authorizationGuard;

    @Inject
    public TransactionCorrectionService(Jpa jpa)
    {
        this(jpa, () -> "DEFAULT", null);
    }

    public TransactionCorrectionService(Jpa jpa, Supplier<String> companyCodeSupplier)
    {
        this(jpa, companyCodeSupplier, null);
    }

    public TransactionCorrectionService(
            Jpa jpa,
            Supplier<String> companyCodeSupplier,
            AuthorizationGuard authorizationGuard)
    {
        this.jpa = Objects.requireNonNull(jpa, "jpa");
        this.companyCodeSupplier = Objects.requireNonNull(companyCodeSupplier, "companyCodeSupplier");
        this.authorizationGuard = authorizationGuard;
    }

    public Txn directEdit(long transactionId, LocalDate transactionDate, String memo, String correctionNote, String actor)
    {
        String auditActor = requireText(ServiceAuthorization.actor(
                authorizationGuard,
                ApplicationPermission.BOOKKEEPING_WRITE,
                companyCodeSupplier.get(),
                "edit journal transaction",
                actor), "actor");
        if (transactionDate == null)
        {
            throw new IllegalArgumentException("transactionDate is required");
        }

        try (EntityManager em = jpa.em())
        {
            em.getTransaction().begin();
            try
            {
                Company company = selectedCompany(em);
                SupplementalIntegrityService.lock(em, company);
                Txn txn = requireTransaction(em, transactionId);
                ownership().ensureOwnedBy(em, company, txn, "Transaction");
                requireEntered(txn);
                requireNotFixedAssetLifecycleTransaction(em, transactionId, "edit transaction");
                FundTransferIntegrityService.requireUnlinked(em, transactionId, "edit");
                PaymentReferences.requireUnlinked(em, txn, "edit");
                requireNotReconciled(em, transactionId, "edit transaction");
                requireOpenRange(em, txn.getTxnDate(), "edit transaction");
                requireOpenRange(em, transactionDate, "move transaction");

                String before = snapshot(em, txn);
                txn.setTxnDate(transactionDate);
                txn.setMemo(blankToNull(memo));
                txn.setCorrectionNote(blankToNull(correctionNote));
                txn.touchUpdatedAt();
                if (txn.getReversalOf() == null)
                {
                    SupplementalIntegrityService.requireComplete(em, em.createQuery(
                            "from TxnSplit s where s.txn = :txn order by s.id", TxnSplit.class)
                            .setParameter("txn", txn).getResultList());
                }
                SupplementalIntegrityService.requireAvailable(em, company, SupplementalIntegrityService.items(em, txn));
                em.persist(audit(company, auditActor, "TRANSACTION_EDITED", txn, before, snapshot(em, txn), correctionNote));
                em.getTransaction().commit();
                return txn;
            }
            catch (RuntimeException ex)
            {
                rollback(em);
                throw ex;
            }
        }
    }

    public void delete(long transactionId, String actor, String reason)
    {
        String auditActor = requireText(ServiceAuthorization.actor(
                authorizationGuard,
                ApplicationPermission.BOOKKEEPING_WRITE,
                companyCodeSupplier.get(),
                "delete journal transaction",
                actor), "actor");
        try (EntityManager em = jpa.em())
        {
            em.getTransaction().begin();
            try
            {
                Company company = selectedCompany(em);
                SupplementalIntegrityService.lock(em, company);
                Txn txn = requireTransaction(em, transactionId);
                ownership().ensureOwnedBy(em, company, txn, "Transaction");
                requireEntered(txn);
                requireNotFixedAssetLifecycleTransaction(em, transactionId, "delete transaction");
                FundTransferIntegrityService.requireUnlinked(em, transactionId, "delete");
                PaymentReferences.requireUnlinked(em, txn, "delete");
                requireNotReconciled(em, transactionId, "delete transaction");
                requireOpenRange(em, txn.getTxnDate(), "delete transaction");

                var affectedItems = SupplementalIntegrityService.items(em, txn);
                AuditEvent event = audit(company, auditActor, "TRANSACTION_DELETED", txn, snapshot(em, txn), null, reason);
                event.setEntityId(Long.toString(transactionId));
                em.persist(event);
                em.flush();
                em.createQuery("delete from TxnSupplementalLine l where l.txn = :txn")
                        .setParameter("txn", txn)
                        .executeUpdate();
                em.remove(txn);
                SupplementalIntegrityService.requireAvailable(em, company, affectedItems);
                em.getTransaction().commit();
            }
            catch (RuntimeException ex)
            {
                rollback(em);
                throw ex;
            }
        }
    }

    public CorrectionResult reverse(long transactionId, LocalDate reversalDate, String actor, String reason, boolean createReplacement)
    {
        return reverse(transactionId, reversalDate, actor, reason, createReplacement, null);
    }

    /** Atomically voids one issued check and creates a linked new instrument without double expense. */
    public CorrectionResult reissueCheck(long transactionId, LocalDate date, String actor, String reason,
            PaymentReference newInstrument)
    {
        Objects.requireNonNull(newInstrument, "New check facts are required");
        requireText(reason, "Cancellation and reissue reason");
        if (newInstrument.method() != PaymentReference.Method.CHECK || newInstrument.issuedOn() == null)
        {
            throw new IllegalArgumentException("Reissue requires CHECK, a new number and an issue date.");
        }
        return reverse(transactionId, date, actor, reason, true, newInstrument);
    }

    private CorrectionResult reverse(long transactionId, LocalDate reversalDate, String actor, String reason,
            boolean createReplacement, PaymentReference newInstrument)
    {
        String auditActor = requireText(ServiceAuthorization.actor(
                authorizationGuard,
                ApplicationPermission.BOOKKEEPING_WRITE,
                companyCodeSupplier.get(),
                "reverse journal transaction",
                actor), "actor");
        if (reversalDate == null)
        {
            throw new IllegalArgumentException("reversalDate is required");
        }

        try (EntityManager em = jpa.em())
        {
            em.getTransaction().begin();
            try
            {
                Company company = selectedCompany(em);
                SupplementalIntegrityService.lock(em, company);
                Txn original = requireTransaction(em, transactionId);
                ownership().ensureOwnedBy(em, company, original, "Transaction");
                requireEntered(original);
                requireNotFixedAssetLifecycleTransaction(em, transactionId, "reverse transaction");
                if (createReplacement)
                {
                    FundTransferIntegrityService.requireUnlinked(em, transactionId, "reverse and replace");
                    if (newInstrument == null && !PaymentReferences.snapshot(em, original).isEmpty())
                    {
                        throw new IllegalStateException("Reverse this payment, then enter its replacement with a new reference; automatic replacement cannot issue the same instrument twice.");
                    }
                }
                requireNotReconciled(em, transactionId, "reverse transaction");
                requireOpenRange(em, reversalDate, "create reversal");

                List<TxnSplit> originalSplits = em.createQuery(
                                "from TxnSplit s where s.txn.id = :id order by s.id",
                                TxnSplit.class)
                        .setParameter("id", transactionId)
                        .getResultList();
                validateBalanced(originalSplits);
                if (newInstrument != null)
                {
                    requireSingleCheck(originalSplits, newInstrument);
                }

                validateSplitOwnership(em, company, originalSplits);
                String before = snapshot(em, original);
                Txn reversal = copyHeader(original, reversalDate);
                reversal.setReversalOf(original);
                reversal.setCorrectionNote(blankToNull(reason));
                em.persist(reversal);
                for (TxnSplit split : originalSplits)
                {
                    em.persist(copySplit(split, reversal, split.getAmountSigned().negate()));
                }

                FundTransferIntegrityService.reverseLinked(em, company, original, reversal, auditActor);
                original.setStatus("REVERSED");
                original.touchUpdatedAt();

                Txn replacement = null;
                if (createReplacement)
                {
                    replacement = copyHeader(original, reversalDate);
                    replacement.setReplacementFor(original);
                    replacement.setStatus("ENTERED");
                    replacement.setCorrectionNote(blankToNull(reason));
                    em.persist(replacement);
                    Map<Long, TxnSplit> replacementSplits = new LinkedHashMap<>();
                    for (TxnSplit split : originalSplits)
                    {
                        TxnSplit replacementSplit = copySplit(split, replacement, split.getAmountSigned());
                        em.persist(replacementSplit);
                        if (newInstrument != null && split.getPaymentMethod() != null)
                        {
                            PaymentReferences.apply(em, replacementSplit, newInstrument);
                        }
                        replacementSplits.put(split.getId(), replacementSplit);
                    }
                    copySupplementalLines(em, original, replacement, replacementSplits);
                    SupplementalIntegrityService.requireComplete(em, new java.util.ArrayList<>(replacementSplits.values()));
                    if (newInstrument != null)
                    {
                        em.persist(audit(company, auditActor, "CHECK_REISSUED", replacement, before,
                                snapshot(em, replacement), reason));
                    }
                }

                SupplementalIntegrityService.requireAvailable(em, company, SupplementalIntegrityService.items(em, original));
                em.persist(audit(company, auditActor, "TRANSACTION_REVERSED", original, before, snapshot(em, reversal), reason));
                em.getTransaction().commit();
                return new CorrectionResult(reversal.getId(), replacement == null ? null : replacement.getId());
            }
            catch (RuntimeException ex)
            {
                rollback(em);
                throw ex;
            }
        }
    }

    /**
     * Creates one canonical reversal inside a caller-owned transaction.
     * The caller may atomically attach a domain correction fact before committing.
     */
    public Txn reverse(
            EntityManager em,
            Company company,
            Txn original,
            LocalDate reversalDate,
            String actor,
            String reason,
            UUID reversalPortableId)
    {
        Objects.requireNonNull(em, "em");
        Objects.requireNonNull(company, "company");
        Objects.requireNonNull(original, "original");
        Objects.requireNonNull(reversalPortableId, "reversalPortableId");
        String normalizedActor = requireText(actor, "actor");
        if (reversalDate == null)
        {
            throw new IllegalArgumentException("reversalDate is required");
        }
        if (!em.getTransaction().isActive())
        {
            throw new IllegalStateException("Caller-owned transaction is required.");
        }
        if (!em.contains(company) || !em.contains(original))
        {
            throw new IllegalArgumentException("Company and original transaction must be managed by the caller.");
        }

        SupplementalIntegrityService.lock(em, company);
        ownership().ensureOwnedBy(em, company, original, "Transaction");
        requireEntered(original);
        requireNotReconciled(em, original.getId(), "reverse transaction");
        PeriodCloseRangeService.requireOpen(em, company.getCode(), reversalDate, "create reversal");
        Long identityCount = em.createQuery(
                        "select count(t) from Txn t where t.portableId = :portableId", Long.class)
                .setParameter("portableId", reversalPortableId)
                .getSingleResult();
        if (identityCount > 0)
        {
            throw new IllegalStateException(
                    "Reversal transaction portable identity is already in use: " + reversalPortableId);
        }

        List<TxnSplit> originalSplits = em.createQuery(
                        "from TxnSplit s where s.txn = :txn order by s.id", TxnSplit.class)
                .setParameter("txn", original)
                .getResultList();
        validateBalanced(originalSplits);
        validateSplitOwnership(em, company, originalSplits);
        String before = snapshot(em, original);

        Txn reversal = copyHeader(original, reversalDate);
        reversal.setPortableId(reversalPortableId);
        reversal.setReversalOf(original);
        reversal.setCorrectionNote(blankToNull(reason));
        em.persist(reversal);
        for (TxnSplit split : originalSplits)
        {
            em.persist(copySplit(split, reversal, split.getAmountSigned().negate()));
        }
        FundTransferIntegrityService.reverseLinked(em, company, original, reversal, normalizedActor);
        original.setStatus("REVERSED");
        original.touchUpdatedAt();
        em.persist(audit(
                company, normalizedActor, "TRANSACTION_REVERSED", original, before, snapshot(em, reversal), reason));
        SupplementalIntegrityService.requireAvailable(em, company, SupplementalIntegrityService.items(em, original));
        return reversal;
    }

    /**
     * Restores one already-authoritative correction relationship during a caller-owned import
     * transaction. This does not replay a correction command, create transactions, or synthesize
     * audit history.
     */
    public void restoreRelationshipForImport(
            EntityManager em,
            Company company,
            Txn correction,
            String correctionType,
            Txn correctedTransaction)
    {
        Objects.requireNonNull(em, "em");
        Objects.requireNonNull(company, "company");
        Objects.requireNonNull(correction, "correction");
        Objects.requireNonNull(correctedTransaction, "correctedTransaction");
        if (!em.getTransaction().isActive())
        {
            throw new IllegalStateException("Caller-owned transaction is required.");
        }
        ownership().ensureOwnedBy(em, company, correction, "Correction transaction");
        ownership().ensureOwnedBy(em, company, correctedTransaction, "Corrected transaction");
        if (correction == correctedTransaction)
        {
            throw new IllegalArgumentException("A transaction cannot correct itself.");
        }
        if (correction.getReversalOf() != null || correction.getReplacementFor() != null)
        {
            throw new IllegalStateException("Correction transaction already has a correction relationship.");
        }
        if ("REVERSAL".equals(correctionType))
        {
            correction.setReversalOf(correctedTransaction);
        }
        else if ("REPLACEMENT".equals(correctionType))
        {
            correction.setReplacementFor(correctedTransaction);
        }
        else
        {
            throw new IllegalArgumentException("Unsupported correctionType: " + correctionType);
        }
    }

    private void validateSplitOwnership(EntityManager em, Company company, List<TxnSplit> splits)
    {
        for (TxnSplit split : splits)
        {
            ownership().ensureOwnedBy(em, company, split.getAccount(), "Transaction line account");
            ownership().ensureOwnedBy(em, company, split.getFund(), "Transaction line fund");
            ownership().ensureOwnedBy(em, company, split.getBudgetCategory(), "Transaction line budget category");
            ownership().ensureOwnedBy(em, company, split.getActivity(), "Transaction line activity");
            ownership().ensureOwnedBy(em, company, split.getMerchant(), "Transaction line merchant");
        }
    }

    private Company selectedCompany(EntityManager em)
    {
        return ownership().requireCompany(em, companyCodeSupplier.get());
    }

    private CompanyOwnershipService ownership()
    {
        return new CompanyOwnershipService(jpa);
    }

    public static final class ReconciliationProtection extends IllegalStateException
    {
        private final long transactionId;
        private final Long sessionId;
        private final UUID legacyRunId;

        ReconciliationProtection(long transactionId, String operation, Long sessionId, UUID legacyRunId)
        {
            super("Cannot " + operation + " because transaction " + transactionId + " is protected by a "
                    + (legacyRunId == null ? "finalized reconciliation #" + sessionId
                            : "completed reconciliation " + legacyRunId) + ".");
            this.transactionId = transactionId;
            this.sessionId = sessionId;
            this.legacyRunId = legacyRunId;
        }

        public long transactionId() { return transactionId; }
        public Long sessionId() { return sessionId; }
        public UUID legacyRunId() { return legacyRunId; }
    }

    public record LegacyReconciliationEvidence(UUID id, long transactionId, LocalDate statementEnd, String format) {}

    public LegacyReconciliationEvidence legacyEvidence(long transactionId, UUID runId)
    {
        try (EntityManager em = jpa.em())
        {
            Company company = selectedCompany(em);
            ownership().ensureOwnedBy(em, company, requireTransaction(em, transactionId), "Transaction");
            var rows = em.createNativeQuery("""
                    SELECT r.statement_ending_on, r.bank_format
                    FROM txn_reconciliation_protection p
                    JOIN reconciliation_run r ON r.id = p.reconciliation_run_id
                    WHERE p.txn_id = ? AND r.id = ? AND r.status = 'COMPLETED'
                    """).setParameter(1, transactionId).setParameter(2, runId).getResultList();
            if (rows.isEmpty()) throw new IllegalArgumentException("The reconciliation no longer protects this transaction.");
            Object[] row = (Object[]) rows.get(0);
            return new LegacyReconciliationEvidence(runId, transactionId, LocalDate.parse(row[0].toString()), row[1].toString());
        }
    }

    static void requireNotReconciled(EntityManager em, long transactionId, String operation)
    {
        var sessions = em.createNativeQuery("""
                SELECT s.id
                FROM bank_reconciliation_session s
                JOIN bank_reconciliation_match m ON m.session_id = s.id
                JOIN txn_split ts ON ts.id = m.txn_split_id
                WHERE ts.txn_id = ? AND s.status = 'FINALIZED'
                ORDER BY s.id
                """).setParameter(1, transactionId).setMaxResults(1).getResultList();
        if (!sessions.isEmpty())
        {
            throw new ReconciliationProtection(transactionId, operation, ((Number) sessions.get(0)).longValue(), null);
        }
        requireNotLegacyReconciled(em, transactionId, operation);
    }

    static void requireNotLegacyReconciled(EntityManager em, long transactionId, String operation)
    {
        var runs = em.createNativeQuery("""
                SELECT CAST(r.id AS VARCHAR)
                FROM txn_reconciliation_protection p
                JOIN reconciliation_run r ON r.id = p.reconciliation_run_id
                WHERE p.txn_id = ? AND r.status = 'COMPLETED'
                ORDER BY r.id
                """).setParameter(1, transactionId).setMaxResults(1).getResultList();
        if (!runs.isEmpty())
        {
            throw new ReconciliationProtection(transactionId, operation, null, UUID.fromString(runs.get(0).toString()));
        }
    }

    private static void requireNotFixedAssetLifecycleTransaction(
            EntityManager em,
            long transactionId,
            String operation)
    {
        FixedAssetAcquisitions.requireTransactionUnclaimed(em, transactionId);
        Number linked = (Number) em.createNativeQuery("""
                select count(*)
                  from fixed_asset_lifecycle_event
                 where transaction_id = ? or reversal_transaction_id = ?
                """)
                .setParameter(1, transactionId)
                .setParameter(2, transactionId)
                .getSingleResult();
        if (linked.longValue() > 0)
        {
            throw new IllegalStateException(
                    "Cannot " + operation + " because transaction " + transactionId
                            + " belongs to fixed-asset lifecycle accounting; use the Asset Register reversal workflow");
        }
    }

    private void requireOpenRange(EntityManager em, LocalDate date, String operation)
    {
        PeriodCloseRangeService.requireOpen(em, companyCodeSupplier.get(), date, operation);
    }

    private static Txn copyHeader(Txn source, LocalDate date)
    {
        Txn target = new Txn();
        target.setCompany(source.getCompany());
        target.setTxnDate(date);
        target.setPayee(source.getPayee());
        target.setMemo(source.getMemo());
        target.setBankAccount(source.getBankAccount());
        return target;
    }

    private static void copySupplementalLines(
            EntityManager em,
            Txn original,
            Txn replacement,
            Map<Long, TxnSplit> replacementSplits)
    {
        List<TxnSupplementalLine> details = em.createQuery("""
                select l from TxnSupplementalLine l
                left join fetch l.txnSplit
                where l.txn = :txn
                order by l.lineOrder, l.id
                """, TxnSupplementalLine.class)
                .setParameter("txn", original)
                .getResultList();
        for (TxnSupplementalLine source : details)
        {
            TxnSupplementalLine copy = new TxnSupplementalLine();
            copy.setTxn(replacement);
            copy.setLineOrder(source.getLineOrder());
            copy.setKind(source.getKind());
            copy.setEntryRef(source.getEntryRef());
            copy.setCounterparty(source.getCounterparty());
            copy.setMerchantRole(source.getMerchantRole());
            copy.setMerchantWithheldUnconfirmed(source.getMerchantWithheldUnconfirmed());
            copy.setMerchantEvidenceReference(source.getMerchantEvidenceReference());
            source.getMerchantComponents().forEach((split, kind) -> {
                TxnSplit linked = replacementSplits.get(split.getId());
                if (linked == null)
                {
                    throw new IllegalStateException("Replacement cannot preserve merchant component linkage.");
                }
                copy.getMerchantComponents().put(linked, kind);
            });
            copy.setNmrRecipient(source.getNmrRecipient());
            copy.setNmrMovement(source.getNmrMovement());
            copy.setNmrEvidenceReference(source.getNmrEvidenceReference());
            copy.setDescription(source.getDescription());
            copy.setReference(source.getReference());
            copy.setAmount(source.getAmount());
            copy.setDueDate(source.getDueDate());
            copy.setStartDate(source.getStartDate());
            copy.setEndDate(source.getEndDate());
            copy.setNotes(source.getNotes());
            copy.setItemId(source.getItemId());
            copy.setItemEffect(source.getItemEffect());
            if (source.getTxnSplit() != null)
            {
                TxnSplit linked = replacementSplits.get(source.getTxnSplit().getId());
                if (linked == null)
                {
                    throw new IllegalStateException(
                            "Replacement transaction cannot preserve supplemental split linkage.");
                }
                copy.setTxnSplit(linked);
            }
            em.persist(copy);
        }
    }

    private static TxnSplit copySplit(TxnSplit source, Txn target, BigDecimal amount)
    {
        if (amount.stripTrailingZeros().scale() > 2)
        {
            throw new IllegalStateException("Correction amounts require at most two decimal places; fractional cents are not rounded.");
        }
        TxnSplit copy = new TxnSplit();
        copy.setTxn(target);
        copy.setAccount(source.getAccount());
        copy.setFund(source.getFund());
        copy.setBudgetCategory(source.getBudgetCategory());
        copy.setActivity(source.getActivity());
        copy.setMerchant(source.getMerchant());
        copy.setNmr(source.isNmr());
        copy.setExpenseFunction(source.getExpenseFunction());
        copy.setNotes(source.getNotes());
        copy.setAmountSigned(amount);
        copy.setPaymentMethod(source.getPaymentMethod());
        copy.setPaymentReference(source.getPaymentReference());
        copy.setPaymentIssuedOn(source.getPaymentIssuedOn());
        copy.setPaymentDeliveredOn(source.getPaymentDeliveredOn());
        // Reversal is historical evidence of the same instrument, never another issued check.
        copy.setPaymentCheckKey(null);
        copy.setPaymentEvidenceReference(source.getPaymentEvidenceReference());
        copy.setPaymentReviewedOn(source.getPaymentReviewedOn());
        copy.setPaymentReviewNote(source.getPaymentReviewNote());
        return copy;
    }

    private static void requireSingleCheck(List<TxnSplit> splits, PaymentReference replacement)
    {
        Long bank = null;
        String reference = null;
        for (TxnSplit split : splits)
        {
            if (!org.nonprofitbookkeeping.model.AccountClassification.isBank(split.getAccount()))
            {
                continue;
            }
            if (split.isBankCleared() || split.getMatchedBankStatementLine() != null)
            {
                throw new IllegalStateException("A cleared or matched check must be reviewed in reconciliation before reissue.");
            }
            if (!"CHECK".equals(split.getPaymentMethod()) || split.getAmountSigned().signum() >= 0)
            {
                throw new IllegalArgumentException("Reissue requires one outgoing check instrument; use Journal correction for mixed payments.");
            }
            if (bank != null && (!bank.equals(split.getAccount().getId())
                    || !reference.equals(split.getPaymentReference())))
            {
                throw new IllegalArgumentException("Reissue requires one check instrument; multiple fund allocations are supported.");
            }
            bank = split.getAccount().getId();
            reference = split.getPaymentReference();
        }
        if (reference == null || reference.equals(replacement.reference()))
        {
            throw new IllegalArgumentException("Reissue requires an existing check and a different new check number.");
        }
    }

    private static void validateBalanced(List<TxnSplit> splits)
    {
        if (splits.size() < 2)
        {
            throw new IllegalStateException("An entered transaction requires at least two lines");
        }
        BigDecimal debits = BigDecimal.ZERO;
        BigDecimal credits = BigDecimal.ZERO;
        for (TxnSplit split : splits)
        {
            BigDecimal amount = split.getAmountSigned();
            boolean debit = split.getAccount().getNormalBalance() == NormalBalance.DEBIT
                    ? amount.signum() >= 0
                    : amount.signum() < 0;
            if (debit)
            {
                debits = debits.add(amount.abs());
            }
            else
            {
                credits = credits.add(amount.abs());
            }
        }
        if (debits.compareTo(credits) != 0)
        {
            throw new IllegalStateException("Transaction is not balanced");
        }
    }

    private static Txn requireTransaction(EntityManager em, long id)
    {
        Txn txn = em.find(Txn.class, id);
        if (txn == null)
        {
            throw new IllegalArgumentException("Unknown transaction: " + id);
        }
        return txn;
    }

    private static void requireEntered(Txn txn)
    {
        if (!"ENTERED".equals(txn.getStatus()))
        {
            throw new IllegalStateException("Only entered transactions may be corrected");
        }
    }

    private static AuditEvent audit(Company company, String actor, String action, Txn txn, String before, String after, String reason)
    {
        AuditEvent event = new AuditEvent();
        event.setCompany(company);
        event.setActor(requireText(actor, "actor"));
        event.setActionType(action);
        event.setEntityType("Txn");
        event.setEntityId(txn.getId() == null ? null : Long.toString(txn.getId()));
        event.setSummary(action.replace('_', ' ').toLowerCase());
        event.setBeforeValue(before);
        event.setAfterValue(after);
        event.setReason(blankToNull(reason));
        return event;
    }

    private static String snapshot(EntityManager em, Txn txn)
    {
        return "id=" + txn.getId() + ",date=" + txn.getTxnDate() + ",status=" + txn.getStatus()
                + ",memo=" + (txn.getMemo() == null ? "" : txn.getMemo())
                + (txn.getInformation().isEmpty() ? "" : ",information=" + txn.getInformation()) + ",payments=" + PaymentReferences.snapshot(em, txn)
                + ",merchantReceivables=" + MerchantSettlementFacts.snapshot(em, txn)
                + ",expenseFunctions=" + ExpenseFunctions.snapshot(em, txn)
                + ",nmrItems=" + SupplementalIntegrityService.nmrSnapshot(em, txn);
    }

    private static String requireText(String value, String label)
    {
        if (value == null || value.isBlank())
        {
            throw new IllegalArgumentException(label + " is required");
        }
        return value.trim();
    }

    private static String blankToNull(String value)
    {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static void rollback(EntityManager em)
    {
        if (em.getTransaction().isActive())
        {
            em.getTransaction().rollback();
        }
    }

    public record CorrectionResult(Long reversalTransactionId, Long replacementTransactionId)
    {
    }
}
