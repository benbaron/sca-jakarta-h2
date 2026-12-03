package org.nonprofitbookkeeping.service;

import jakarta.persistence.EntityManager;
import org.nonprofitbookkeeping.model.AuditEvent;
import org.nonprofitbookkeeping.model.ClosedPeriodPolicy;
import org.nonprofitbookkeeping.model.Company;
import org.nonprofitbookkeeping.persistence.Jpa;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Authoritative service for company-scoped closed date ranges and factual
 * close/reopen history.
 */
public class PeriodCloseRangeService
{
    private static final String RANGE_COLUMNS = """
            CAST(id AS VARCHAR), company_code, start_date, end_date, range_kind, status,
            closed_at, closed_by, close_reason, reopened_at, reopened_by, reopen_reason, company_id
            """;

    private final Jpa jpa;
    private final AuthorizationGuard authorizationGuard;
    private final java.util.function.Consumer<AccountingReadiness> beforeClose;
    private final Runnable afterClosePersist;

    public PeriodCloseRangeService(Jpa jpa)
    {
        this(jpa, null);
    }

    public PeriodCloseRangeService(Jpa jpa, AuthorizationGuard authorizationGuard)
    {
        this(jpa, authorizationGuard, assessed -> { });
    }

    PeriodCloseRangeService(Jpa jpa, AuthorizationGuard authorizationGuard, java.util.function.Consumer<AccountingReadiness> beforeClose)
    {
        this(jpa, authorizationGuard, beforeClose, () -> { });
    }

    PeriodCloseRangeService(Jpa jpa, AuthorizationGuard authorizationGuard, java.util.function.Consumer<AccountingReadiness> beforeClose, Runnable afterClosePersist)
    {
        this.jpa = Objects.requireNonNull(jpa, "jpa");
        this.authorizationGuard = authorizationGuard;
        this.beforeClose = Objects.requireNonNull(beforeClose);
        this.afterClosePersist = Objects.requireNonNull(afterClosePersist);
    }

    /**
     * Restores already-authoritative period-close facts inside a caller-owned
     * interchange transaction without replaying interactive close/reopen policy
     * or synthesizing another audit history.
     */
    public ImportedPeriodClose importForInterchange(
            EntityManager em,
            Company company,
            List<RangeImport> ranges,
            List<EventImport> events,
            Map<String, UUID> existingRanges,
            Map<String, UUID> existingEvents)
    {
        Objects.requireNonNull(em, "em");
        Company owner = Objects.requireNonNull(company, "company");
        List<RangeImport> sourceRanges = List.copyOf(Objects.requireNonNull(ranges, "ranges"));
        List<EventImport> sourceEvents = List.copyOf(Objects.requireNonNull(events, "events"));
        Objects.requireNonNull(existingRanges, "existingRanges");
        Objects.requireNonNull(existingEvents, "existingEvents");
        if (!em.getTransaction().isActive())
        {
            throw new IllegalStateException("Period-close interchange import requires an active transaction");
        }
        AccountingWriteGuard.lock(em);
        if (owner.getId() == null)
        {
            throw new IllegalArgumentException("Period-close interchange company must be persisted");
        }
        Map<String, UUID> rangeIds = new LinkedHashMap<>(existingRanges);
        for (RangeImport range : sourceRanges)
        {
            if (rangeIds.put(range.externalId(), range.id()) != null)
            {
                throw new IllegalArgumentException("Duplicate period-close range identity: " + range.externalId());
            }
        }
        Map<String, UUID> eventIds = new LinkedHashMap<>(existingEvents);
        for (EventImport event : sourceEvents)
        {
            if (eventIds.put(event.externalId(), event.id()) != null)
            {
                throw new IllegalArgumentException("Duplicate period-close event identity: " + event.externalId());
            }
            if (!rangeIds.containsKey(event.rangeExternalId()))
            {
                throw new IllegalArgumentException(
                        "Period-close event references an unknown imported range: " + event.rangeExternalId());
            }
        }
        requireCompleteFactualHistory(sourceRanges, sourceEvents);
        requireNoClosedOverlap(sourceRanges);

        for (RangeImport range : sourceRanges)
        {
            if (!"CLOSED".equals(range.status()))
            {
                continue;
            }
            long overlapping = ((Number) em.createNativeQuery("""
                            SELECT COUNT(*) FROM period_close_range
                            WHERE company_id = ? AND status = 'CLOSED'
                              AND start_date <= ? AND end_date >= ?
                            """)
                    .setParameter(1, owner.getId())
                    .setParameter(2, Date.valueOf(range.endDate()))
                    .setParameter(3, Date.valueOf(range.startDate()))
                    .getSingleResult()).longValue();
            if (overlapping != 0L)
            {
                throw new IllegalStateException(
                        "Imported period-close range overlaps existing target history: "
                                + range.startDate() + " through " + range.endDate());
            }
        }

        String companyCode = normalizeCompanyCode(owner.getCode());
        for (RangeImport range : sourceRanges)
        {
            Instant updatedAt = range.reopenedAt() == null ? range.closedAt() : range.reopenedAt();
            em.createNativeQuery("""
                    INSERT INTO period_close_range
                        (id, company_id, company_code, start_date, end_date, range_kind, status,
                         closed_at, closed_by, close_reason, reopened_at, reopened_by, reopen_reason,
                         created_at, updated_at)
                    VALUES (CAST(? AS UUID), ?, ?, ?, ?, ?, ?, ?, ?, NULLIF(?, ''), ?, ?,
                            NULLIF(?, ''), ?, ?)
                    """)
                    .setParameter(1, range.id().toString())
                    .setParameter(2, owner.getId())
                    .setParameter(3, companyCode)
                    .setParameter(4, Date.valueOf(range.startDate()))
                    .setParameter(5, Date.valueOf(range.endDate()))
                    .setParameter(6, range.rangeKind())
                    .setParameter(7, range.status())
                    .setParameter(8, Timestamp.from(range.closedAt()))
                    .setParameter(9, range.closedBy())
                    .setParameter(10, range.closeReason() == null ? "" : range.closeReason())
                    .setParameter(11, range.reopenedAt() == null ? null : Timestamp.from(range.reopenedAt()))
                    .setParameter(12, range.reopenedBy())
                    .setParameter(13, range.reopenReason() == null ? "" : range.reopenReason())
                    .setParameter(14, Timestamp.from(range.closedAt()))
                    .setParameter(15, Timestamp.from(updatedAt))
                    .executeUpdate();
        }
        for (EventImport event : sourceEvents)
        {
            insertEvent(
                    em,
                    event.id(),
                    rangeIds.get(event.rangeExternalId()),
                    owner.getId(),
                    companyCode,
                    event.eventType(),
                    event.actor(),
                    event.reason(),
                    event.eventAt());
        }
        return new ImportedPeriodClose(rangeIds, eventIds);
    }

    public PeriodCloseRangeView closeRange(
            String companyCode,
            LocalDate startDate,
            LocalDate endDate,
            String rangeKind,
            String actor,
            String reason)
    {
        return closeRange(companyCode, startDate, endDate, rangeKind, actor, reason, null);
    }

    public static final class CloseBlocker extends IllegalStateException
    {
        public enum Remedy { READINESS, EVIDENCE, WARNING }
        private final Remedy remedy;
        private final String findingId;

        CloseBlocker(String message, Remedy remedy, String findingId)
        {
            super(message);
            this.remedy = remedy;
            this.findingId = findingId;
        }

        public Remedy remedy() { return remedy; }
        public String findingId() { return findingId; }
    }

    /** Revalidates authoritative content and a factual review under the same transaction guard as every source write. */
    public PeriodCloseRangeView closeRange(
            String companyCode, LocalDate startDate, LocalDate endDate, String rangeKind,
            String actor, String reason, UUID selectedReviewId)
    {
        String requestedCompany = companyCode == null
                ? "" : companyCode.trim().toUpperCase(Locale.ROOT);
        String cleanActor = requireText(ServiceAuthorization.actor(
                authorizationGuard,
                ApplicationPermission.BOOKKEEPING_WRITE,
                requestedCompany,
                "close accounting period",
                actor), "actor");
        String company = normalizeCompanyCode(companyCode);
        LocalDate start = requireDate(startDate, "startDate");
        LocalDate end = requireDate(endDate, "endDate");
        if (end.isBefore(start))
        {
            throw new IllegalArgumentException("endDate must be on or after startDate");
        }

        String kind = normalizeKind(rangeKind);
        String cleanReason = blankToNull(reason);
        UUID id;
        UUID eventId = UUID.randomUUID();

        try (EntityManager em = jpa.em())
        {
            em.getTransaction().begin();
            try
            {
                AccountingWriteGuard.lock(em);
                Company companyEntity = requireCompany(em, company);
                var reviews = CloseReviewEvidenceService.readHistory(jpa, company, start, end, CoreAccountingPacketService.MAX_LEDGER_ROWS);
                var review = reviews.stream().filter(value -> selectedReviewId == null || value.id().equals(selectedReviewId))
                        .findFirst().orElseThrow(() -> new IllegalArgumentException("Record a factual review for these exact dates before closing"));
                id = review.id();
                var existing = singleRangeRow(em, id).map(PeriodCloseRangeService::mapRange).orElse(null);
                if (existing != null)
                {
                    if (!existing.companyCode().equals(company) || !existing.startDate().equals(start) || !existing.endDate().equals(end)
                            || !existing.rangeKind().equals(kind) || !Objects.equals(existing.closeReason(), cleanReason))
                    {
                        throw new IllegalStateException("This review was already used for a different close request");
                    }
                    if (!existing.closed())
                    {
                        throw new IllegalStateException("Record a new review before reclosing a reopened range");
                    }
                    ServiceAuthorization.require(authorizationGuard, ApplicationPermission.BOOKKEEPING_WRITE, company, "return closed range");
                    em.getTransaction().commit();
                    return existing;
                }
                if ("CALCULATED".equals(kind))
                {
                    FiscalPeriodRange calculated = FiscalPeriodRange.of(
                            companyEntity.getFiscalYearStartMonth(),
                            companyEntity.getFiscalYearStartDay(), start);
                    if (!end.equals(calculated.periodEnd()))
                    {
                        throw new IllegalArgumentException(
                                "Calculated period ends on " + calculated.periodEnd()
                                        + "; use CUSTOM and review the exact dates for a different range");
                    }
                }
                AccountingReadiness assessed = CoreAccountingPacketService.assessLocked(jpa, em, company, start, end);
                if (assessed.blockers() != 0) throw new CloseBlocker("Readiness has blocking findings; correct them before closing", CloseBlocker.Remedy.READINESS, null);
                if (!review.payload().dataRevision().equals(assessed.dataRevision())) throw new CloseBlocker("Recorded review is stale; preview and record a new review", CloseBlocker.Remedy.EVIDENCE, null);
                if (!review.payload().attested() || review.payload().references().isEmpty())
                {
                    throw new CloseBlocker("Review lacks factual evidence attestation", CloseBlocker.Remedy.EVIDENCE, null);
                }
                for (var finding : assessed.findings())
                {
                    if (finding.severity() == AccountingReadiness.Severity.WARNING
                            && (review.payload().warningReasons().get(finding.id()) == null || review.payload().warningReasons().get(finding.id()).isBlank()))
                    {
                        throw new CloseBlocker("Record a reason for every warning before closing: " + finding.area(),
                                CloseBlocker.Remedy.WARNING, finding.id());
                    }
                }
                beforeClose.accept(assessed);
                if (!cleanActor.equals(ServiceAuthorization.actor(authorizationGuard, ApplicationPermission.BOOKKEEPING_WRITE, company, "commit reviewed period close", actor)))
                {
                    throw new AuthorizationException(ApplicationPermission.BOOKKEEPING_WRITE, "Authenticated actor changed during close validation");
                }
                Number overlaps = (Number) em.createNativeQuery("""
                        SELECT COUNT(*)
                        FROM period_close_range
                        WHERE company_id = ?
                          AND status = 'CLOSED'
                          AND start_date <= ?
                          AND end_date >= ?
                        """)
                        .setParameter(1, companyEntity.getId())
                        .setParameter(2, Date.valueOf(end))
                        .setParameter(3, Date.valueOf(start))
                        .getSingleResult();
                if (overlaps.longValue() > 0)
                {
                    throw new IllegalArgumentException(
                            "The requested close range overlaps an existing closed range for " + company);
                }

                Instant now = Instant.now();
                em.createNativeQuery("""
                        INSERT INTO period_close_range
                            (id, company_id, company_code, start_date, end_date, range_kind, status,
                             closed_at, closed_by, close_reason, created_at, updated_at)
                        VALUES (CAST(? AS UUID), ?, ?, ?, ?, ?, 'CLOSED', ?, ?, NULLIF(?, ''), ?, ?)
                        """)
                        .setParameter(1, id.toString())
                        .setParameter(2, companyEntity.getId())
                        .setParameter(3, company)
                        .setParameter(4, Date.valueOf(start))
                        .setParameter(5, Date.valueOf(end))
                        .setParameter(6, kind)
                        .setParameter(7, Timestamp.from(now))
                        .setParameter(8, cleanActor)
                        .setParameter(9, cleanReason == null ? "" : cleanReason)
                        .setParameter(10, Timestamp.from(now))
                        .setParameter(11, Timestamp.from(now))
                        .executeUpdate();

                insertEvent(em, eventId, id, companyEntity.getId(), company, "CLOSED", cleanActor, cleanReason, now);
                AuditEvent closeAudit = audit(
                        companyEntity,
                        cleanActor,
                        "PERIOD_RANGE_CLOSED",
                        id,
                        "Closed " + start + " through " + end + " for " + company,
                        cleanReason);
                closeAudit.setAfterValue("reviewId=" + review.id() + ";dataRevision=" + assessed.dataRevision()
                        + ";assessedAt=" + assessed.capturedAt()
                        + ";warningReasons=" + review.payload().warningReasons().keySet()
                        + ";basis=transaction-guarded canonical revalidation; external evidence is self-attested");
                em.persist(closeAudit);
                em.flush();
                afterClosePersist.run();
                em.getTransaction().commit();
            }
            catch (RuntimeException ex)
            {
                rollback(em);
                throw ex;
            }
        }
        return loadRange(id);
    }

    public PeriodCloseRangeView reopenRange(
            UUID rangeId,
            String actor,
            String reason,
            ClosedPeriodPolicy policy,
            boolean requireReason)
    {
        UUID id = Objects.requireNonNull(rangeId, "rangeId");
        String cleanActor = requireText(ServiceAuthorization.actor(
                authorizationGuard,
                ApplicationPermission.BOOKKEEPING_WRITE,
                companyCodeForRange(id),
                "reopen accounting period",
                actor), "actor");
        ClosedPeriodPolicy effectivePolicy = Objects.requireNonNull(policy, "policy");
        String cleanReason = blankToNull(reason);

        if (effectivePolicy == ClosedPeriodPolicy.REQUIRE_FORMAL_ADJUSTMENT)
        {
            throw new IllegalStateException(
                    "Close range " + id + " requires a formal adjustment workflow and cannot be reopened directly");
        }
        if ((requireReason || effectivePolicy == ClosedPeriodPolicy.REQUIRE_REASON) && cleanReason == null)
        {
            throw new IllegalArgumentException("A reopening reason is required");
        }

        UUID eventId = UUID.randomUUID();
        try (EntityManager em = jpa.em())
        {
            em.getTransaction().begin();
            try
            {
                AccountingWriteGuard.lock(em);
                Object[] current = singleRangeRow(em, id)
                        .orElseThrow(() -> new IllegalArgumentException("Unknown close range: " + id));
                String company = String.valueOf(current[1]);
                Long companyId = ((Number) current[12]).longValue();
                Company companyEntity = em.find(Company.class, companyId);
                if (companyEntity == null)
                {
                    throw new IllegalStateException("Close range " + id + " has no valid company owner");
                }
                String status = String.valueOf(current[5]);
                if (!"CLOSED".equals(status))
                {
                    throw new IllegalStateException("Close range " + id + " is already reopened");
                }

                Instant now = Instant.now();
                int updated = em.createNativeQuery("""
                        UPDATE period_close_range
                        SET status = 'REOPENED', reopened_at = ?, reopened_by = ?,
                            reopen_reason = NULLIF(?, ''), updated_at = ?
                        WHERE id = CAST(? AS UUID) AND status = 'CLOSED'
                        """)
                        .setParameter(1, Timestamp.from(now))
                        .setParameter(2, cleanActor)
                        .setParameter(3, cleanReason == null ? "" : cleanReason)
                        .setParameter(4, Timestamp.from(now))
                        .setParameter(5, id.toString())
                        .executeUpdate();
                if (updated != 1)
                {
                    throw new IllegalStateException("Close range " + id + " could not be reopened");
                }

                insertEvent(em, eventId, id, companyId, company, "REOPENED", cleanActor, cleanReason, now);
                em.persist(audit(
                        companyEntity,
                        cleanActor,
                        "PERIOD_RANGE_REOPENED",
                        id,
                        "Reopened close range " + id + " for " + company,
                        cleanReason));
                em.getTransaction().commit();
            }
            catch (RuntimeException ex)
            {
                rollback(em);
                throw ex;
            }
        }
        return loadRange(id);
    }

    public List<PeriodCloseRangeView> listRanges(String companyCode)
    {
        String company = normalizeCompanyCode(companyCode);
        try (EntityManager em = jpa.em())
        {
            Company companyEntity = requireCompany(em, company);
            @SuppressWarnings("unchecked")
            List<Object[]> rows = em.createNativeQuery("SELECT " + RANGE_COLUMNS + """
                    FROM period_close_range
                    WHERE company_id = ?
                    ORDER BY start_date DESC, end_date DESC, closed_at DESC
                    """)
                    .setParameter(1, companyEntity.getId())
                    .getResultList();
            return mapRanges(rows);
        }
    }

    public List<PeriodCloseEventView> listEvents(String companyCode)
    {
        String company = normalizeCompanyCode(companyCode);
        try (EntityManager em = jpa.em())
        {
            Company companyEntity = requireCompany(em, company);
            @SuppressWarnings("unchecked")
            List<Object[]> rows = em.createNativeQuery("""
                    SELECT CAST(id AS VARCHAR), CAST(close_range_id AS VARCHAR),
                           company_code, event_type, actor, reason, event_at
                    FROM period_close_event
                    WHERE company_id = ?
                    ORDER BY event_at DESC, id DESC
                    """)
                    .setParameter(1, companyEntity.getId())
                    .getResultList();
            List<PeriodCloseEventView> result = new ArrayList<>();
            for (Object[] row : rows)
            {
                result.add(new PeriodCloseEventView(
                        UUID.fromString(String.valueOf(row[0])),
                        UUID.fromString(String.valueOf(row[1])),
                        String.valueOf(row[2]),
                        String.valueOf(row[3]),
                        String.valueOf(row[4]),
                        nullableString(row[5]),
                        toInstant(row[6])));
            }
            return result;
        }
    }

    public Optional<PeriodCloseRangeView> findClosedRange(String companyCode, LocalDate date)
    {
        String company = normalizeCompanyCode(companyCode);
        LocalDate target = requireDate(date, "date");
        try (EntityManager em = jpa.em())
        {
            return findClosedRange(em, company, target);
        }
    }

    /** Shared company-scoped coverage projection; never changes close state. */
    public static PeriodCloseCoverage coverage(EntityManager em, String companyCode, LocalDate start, LocalDate end)
    {
        Long companyId = requireCompanyId(em, normalizeCompanyCode(companyCode));
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("SELECT " + RANGE_COLUMNS + """
                FROM period_close_range
                WHERE company_id = ? AND status = 'CLOSED'
                  AND start_date <= ? AND end_date >= ?
                ORDER BY start_date, end_date, id
                """)
                .setParameter(1, companyId)
                .setParameter(2, Date.valueOf(end))
                .setParameter(3, Date.valueOf(start))
                .getResultList();
        return PeriodCloseCoverage.of(start, end, rows.stream().map(PeriodCloseRangeService::mapRange).toList());
    }

    public PeriodCloseRangeView loadRange(UUID rangeId)
    {
        UUID id = Objects.requireNonNull(rangeId, "rangeId");
        try (EntityManager em = jpa.em())
        {
            return singleRangeRow(em, id)
                    .map(PeriodCloseRangeService::mapRange)
                    .orElseThrow(() -> new IllegalArgumentException("Unknown close range: " + id));
        }
    }

    public static void requireOpen(
            EntityManager em,
            String companyCode,
            LocalDate date,
            String operation)
    {
        String company = normalizeCompanyCode(companyCode);
        LocalDate target = requireDate(date, "date");
        if (em.getTransaction().isActive())
        {
            AccountingWriteGuard.lock(em);
        }
        Optional<PeriodCloseRangeView> closed = findClosedRange(em, company, target);
        if (closed.isPresent())
        {
            throw new ClosedPeriodRangeException(closed.get().id(), company, target, operation);
        }
    }

    private static Optional<PeriodCloseRangeView> findClosedRange(
            EntityManager em,
            String company,
            LocalDate date)
    {
        Long companyId = requireCompanyId(em, company);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("SELECT " + RANGE_COLUMNS + """
                FROM period_close_range
                WHERE company_id = ?
                  AND status = 'CLOSED'
                  AND start_date <= ?
                  AND end_date >= ?
                ORDER BY start_date, end_date, id
                """)
                .setParameter(1, companyId)
                .setParameter(2, Date.valueOf(date))
                .setParameter(3, Date.valueOf(date))
                .setMaxResults(2)
                .getResultList();
        if (rows.size() > 1)
        {
            throw new IllegalStateException(
                    "Multiple active close ranges contain " + date + " for company " + company);
        }
        return rows.stream().findFirst().map(PeriodCloseRangeService::mapRange);
    }

    private String companyCodeForRange(UUID rangeId)
    {
        try (EntityManager em = jpa.em())
        {
            Object[] current = singleRangeRow(em, rangeId)
                    .orElseThrow(() -> new IllegalArgumentException("Unknown close range: " + rangeId));
            return String.valueOf(current[1]);
        }
    }

    private static Optional<Object[]> singleRangeRow(EntityManager em, UUID id)
    {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("SELECT " + RANGE_COLUMNS + """
                FROM period_close_range
                WHERE id = CAST(? AS UUID)
                """)
                .setParameter(1, id.toString())
                .setMaxResults(1)
                .getResultList();
        return rows.stream().findFirst();
    }

    private static List<PeriodCloseRangeView> mapRanges(List<Object[]> rows)
    {
        List<PeriodCloseRangeView> result = new ArrayList<>();
        for (Object[] row : rows)
        {
            result.add(mapRange(row));
        }
        return result;
    }

    private static PeriodCloseRangeView mapRange(Object[] row)
    {
        return new PeriodCloseRangeView(
                UUID.fromString(String.valueOf(row[0])),
                String.valueOf(row[1]),
                toLocalDate(row[2]),
                toLocalDate(row[3]),
                String.valueOf(row[4]),
                String.valueOf(row[5]),
                toInstant(row[6]),
                String.valueOf(row[7]),
                nullableString(row[8]),
                toInstant(row[9]),
                nullableString(row[10]),
                nullableString(row[11]));
    }

    private static void insertEvent(
            EntityManager em,
            UUID eventId,
            UUID rangeId,
            Long companyId,
            String company,
            String eventType,
            String actor,
            String reason,
            Instant eventAt)
    {
        em.createNativeQuery("""
                INSERT INTO period_close_event
                    (id, close_range_id, company_id, company_code, event_type, actor, reason, event_at)
                VALUES (CAST(? AS UUID), CAST(? AS UUID), ?, ?, ?, ?, NULLIF(?, ''), ?)
                """)
                .setParameter(1, eventId.toString())
                .setParameter(2, rangeId.toString())
                .setParameter(3, companyId)
                .setParameter(4, company)
                .setParameter(5, eventType)
                .setParameter(6, actor)
                .setParameter(7, reason == null ? "" : reason)
                .setParameter(8, Timestamp.from(eventAt))
                .executeUpdate();
    }

    private static AuditEvent audit(
            Company company,
            String actor,
            String action,
            UUID rangeId,
            String summary,
            String reason)
    {
        AuditEvent event = new AuditEvent();
        event.setCompany(company);
        event.setActor(actor);
        event.setActionType(action);
        event.setEntityType("PeriodCloseRange");
        event.setEntityId(rangeId.toString());
        event.setSummary(summary);
        event.setReason(reason);
        return event;
    }

    private static Company requireCompany(EntityManager em, String companyCode)
    {
        return em.createQuery("from Company c where upper(c.code) = :code", Company.class)
                .setParameter("code", normalizeCompanyCode(companyCode))
                .getResultStream()
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Company does not exist: " + companyCode));
    }

    private static Long requireCompanyId(EntityManager em, String companyCode)
    {
        return requireCompany(em, companyCode).getId();
    }

    private static String normalizeCompanyCode(String value)
    {
        String clean = requireText(value, "companyCode").toUpperCase(Locale.ROOT);
        if (clean.length() > 80)
        {
            throw new IllegalArgumentException("companyCode must not exceed 80 characters");
        }
        return clean;
    }

    private static String normalizeKind(String value)
    {
        String clean = requireText(value, "rangeKind").toUpperCase(Locale.ROOT);
        if (!"CALCULATED".equals(clean) && !"CUSTOM".equals(clean))
        {
            throw new IllegalArgumentException("rangeKind must be CALCULATED or CUSTOM");
        }
        return clean;
    }

    private static LocalDate requireDate(LocalDate value, String label)
    {
        if (value == null)
        {
            throw new IllegalArgumentException(label + " is required");
        }
        return value;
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

    private static void requireCompleteFactualHistory(
            List<RangeImport> ranges,
            List<EventImport> events)
    {
        Map<String, List<EventImport>> byRange = new LinkedHashMap<>();
        for (EventImport event : events)
        {
            byRange.computeIfAbsent(event.rangeExternalId(), ignored -> new ArrayList<>()).add(event);
        }
        for (RangeImport range : ranges)
        {
            List<EventImport> history = byRange.getOrDefault(range.externalId(), List.of());
            EventImport closed = singleImportedEvent(history, "CLOSED", range.externalId());
            requireMatchingEvent(range.closedAt(), range.closedBy(), range.closeReason(), closed,
                    "close", range.externalId());
            if ("REOPENED".equals(range.status()))
            {
                EventImport reopened = singleImportedEvent(history, "REOPENED", range.externalId());
                requireMatchingEvent(range.reopenedAt(), range.reopenedBy(), range.reopenReason(), reopened,
                        "reopen", range.externalId());
                if (history.size() != 2)
                {
                    throw new IllegalArgumentException(
                            "Reopened period-close range requires exactly two factual events: "
                                    + range.externalId());
                }
            }
            else if (history.size() != 1)
            {
                throw new IllegalArgumentException(
                        "Closed period-close range requires exactly one factual event: "
                                + range.externalId());
            }
        }
    }

    private static EventImport singleImportedEvent(
            List<EventImport> events,
            String type,
            String rangeExternalId)
    {
        List<EventImport> matching = events.stream()
                .filter(event -> type.equals(event.eventType()))
                .toList();
        if (matching.size() != 1)
        {
            throw new IllegalArgumentException(
                    "Period-close range requires exactly one " + type + " event: " + rangeExternalId);
        }
        return matching.get(0);
    }

    private static void requireMatchingEvent(
            Instant expectedAt,
            String expectedActor,
            String expectedReason,
            EventImport actual,
            String label,
            String rangeExternalId)
    {
        if (!expectedAt.equals(actual.eventAt())
                || !expectedActor.equals(actual.actor())
                || !Objects.equals(expectedReason, actual.reason()))
        {
            throw new IllegalArgumentException(
                    "Period-close " + label + " event does not match range facts: " + rangeExternalId);
        }
    }

    private static void requireNoClosedOverlap(List<RangeImport> ranges)
    {
        List<RangeImport> closed = ranges.stream()
                .filter(range -> "CLOSED".equals(range.status()))
                .sorted(java.util.Comparator.comparing(RangeImport::startDate)
                        .thenComparing(RangeImport::endDate))
                .toList();
        for (int index = 1; index < closed.size(); index++)
        {
            RangeImport previous = closed.get(index - 1);
            RangeImport current = closed.get(index);
            if (!current.startDate().isAfter(previous.endDate()))
            {
                throw new IllegalArgumentException(
                        "Imported closed period ranges overlap: " + previous.externalId()
                                + " and " + current.externalId());
            }
        }
    }

    private static String boundedText(String value, String label, int limit)
    {
        String clean = requireText(value, label);
        if (clean.length() > limit)
        {
            throw new IllegalArgumentException(label + " must not exceed " + limit + " characters");
        }
        return clean;
    }

    private static String optionalBoundedText(String value, String label, int limit)
    {
        String clean = blankToNull(value);
        if (clean != null && clean.length() > limit)
        {
            throw new IllegalArgumentException(label + " must not exceed " + limit + " characters");
        }
        return clean;
    }

    private static String nullableString(Object value)
    {
        return value == null ? null : String.valueOf(value);
    }

    private static LocalDate toLocalDate(Object value)
    {
        if (value instanceof LocalDate date)
        {
            return date;
        }
        if (value instanceof Date date)
        {
            return date.toLocalDate();
        }
        String text = String.valueOf(value);
        return LocalDate.parse(text.length() > 10 ? text.substring(0, 10) : text);
    }

    private static Instant toInstant(Object value)
    {
        if (value == null)
        {
            return null;
        }
        if (value instanceof Instant instant)
        {
            return instant;
        }
        if (value instanceof Timestamp timestamp)
        {
            return timestamp.toInstant();
        }
        if (value instanceof OffsetDateTime offsetDateTime)
        {
            return offsetDateTime.toInstant();
        }
        if (value instanceof LocalDateTime localDateTime)
        {
            return localDateTime.toInstant(ZoneOffset.UTC);
        }

        String text = String.valueOf(value).trim();
        try
        {
            return Instant.parse(text);
        }
        catch (RuntimeException ignored)
        {
            String iso = text.replace(' ', 'T');
            try
            {
                return OffsetDateTime.parse(iso).toInstant();
            }
            catch (RuntimeException ignoredOffset)
            {
                return LocalDateTime.parse(iso).toInstant(ZoneOffset.UTC);
            }
        }
    }

    public record RangeImport(
            String externalId,
            UUID id,
            LocalDate startDate,
            LocalDate endDate,
            String rangeKind,
            String status,
            Instant closedAt,
            String closedBy,
            String closeReason,
            Instant reopenedAt,
            String reopenedBy,
            String reopenReason)
    {
        public RangeImport
        {
            externalId = requireText(externalId, "externalId");
            id = Objects.requireNonNull(id, "id");
            startDate = requireDate(startDate, "startDate");
            endDate = requireDate(endDate, "endDate");
            if (endDate.isBefore(startDate))
            {
                throw new IllegalArgumentException("endDate must be on or after startDate");
            }
            rangeKind = normalizeKind(rangeKind);
            status = requireText(status, "status").toUpperCase(Locale.ROOT);
            if (!Set.of("CLOSED", "REOPENED").contains(status))
            {
                throw new IllegalArgumentException("status must be CLOSED or REOPENED");
            }
            closedAt = Objects.requireNonNull(closedAt, "closedAt");
            closedBy = boundedText(closedBy, "closedBy", 200);
            closeReason = optionalBoundedText(closeReason, "closeReason", 1000);
            reopenedBy = optionalBoundedText(reopenedBy, "reopenedBy", 200);
            reopenReason = optionalBoundedText(reopenReason, "reopenReason", 1000);
            if ("CLOSED".equals(status)
                    && (reopenedAt != null || reopenedBy != null || reopenReason != null))
            {
                throw new IllegalArgumentException("A CLOSED range cannot contain reopen facts");
            }
            if ("REOPENED".equals(status) && (reopenedAt == null || reopenedBy == null))
            {
                throw new IllegalArgumentException("A REOPENED range requires reopenedAt and reopenedBy");
            }
            if (reopenedAt != null && reopenedAt.isBefore(closedAt))
            {
                throw new IllegalArgumentException("reopenedAt must not precede closedAt");
            }
        }
    }

    public record EventImport(
            String externalId,
            UUID id,
            String rangeExternalId,
            String eventType,
            String actor,
            String reason,
            Instant eventAt)
    {
        public EventImport
        {
            externalId = requireText(externalId, "externalId");
            id = Objects.requireNonNull(id, "id");
            rangeExternalId = requireText(rangeExternalId, "rangeExternalId");
            eventType = requireText(eventType, "eventType").toUpperCase(Locale.ROOT);
            if (!Set.of("CLOSED", "REOPENED").contains(eventType))
            {
                throw new IllegalArgumentException("eventType must be CLOSED or REOPENED");
            }
            actor = boundedText(actor, "actor", 200);
            reason = optionalBoundedText(reason, "reason", 1000);
            eventAt = Objects.requireNonNull(eventAt, "eventAt");
        }
    }

    public record ImportedPeriodClose(Map<String, UUID> ranges, Map<String, UUID> events)
    {
        public ImportedPeriodClose
        {
            ranges = Map.copyOf(Objects.requireNonNull(ranges, "ranges"));
            events = Map.copyOf(Objects.requireNonNull(events, "events"));
        }
    }

    private static void rollback(EntityManager em)
    {
        if (em.getTransaction().isActive())
        {
            em.getTransaction().rollback();
        }
    }
}
