package org.nonprofitbookkeeping.interchange.sclx;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nonprofitbookkeeping.model.Company;
import org.nonprofitbookkeeping.model.Txn;
import org.nonprofitbookkeeping.persistence.Jpa;
import org.nonprofitbookkeeping.service.AuthenticatedUserSession;
import org.nonprofitbookkeeping.service.AuthenticationService;
import org.nonprofitbookkeeping.service.AuthorizationGuard;
import org.nonprofitbookkeeping.service.CompanyAdminService;
import org.nonprofitbookkeeping.service.CompanyCommand;
import org.nonprofitbookkeeping.service.FundTransferTestFixture;
import org.nonprofitbookkeeping.service.ReservedSecurityRole;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.nonprofitbookkeeping.interchange.sclx.CompanyCloneService.Part.*;

class CompanyCloneServiceTest
{
    @TempDir Path directory;

    @Test
    void journalCloneCreatesDistinctCompanyAndPreservesSourceHistory()
    {
        try (Jpa jpa = new Jpa(directory.resolve("journal")))
        {
            FundTransferTestFixture.seed(jpa);
            var service = service(jpa, ReservedSecurityRole.ADMIN);
            var draft = service.review("DEFAULT", company("HISTORY"), Set.of(JOURNAL), "DEFAULT");
            assertTrue(draft.included().containsAll(Set.of(ACCOUNTS, FUNDS, JOURNAL)));
            assertFalse(draft.included().contains(RECONCILIATION));
            assertFalse(draft.preview().hasBlockingErrors(), () -> draft.preview().operation().messages().toString());
            assertEquals(0, transactionCount(jpa, "HISTORY"));
            var result = service.finish(draft);
            assertTrue(result.committed(), () -> result.messages().toString());
            assertEquals(1, transactionCount(jpa, "HISTORY"));
            assertEquals(1, transactionCount(jpa, "DEFAULT"));
            try (var em = jpa.em())
            {
                Txn original = em.createQuery("from Txn t where t.company.code='DEFAULT'", Txn.class).getSingleResult();
                Txn clone = em.createQuery("from Txn t where t.company.code='HISTORY'", Txn.class).getSingleResult();
                assertNotEquals(original.getPortableId(), clone.getPortableId());
                assertEquals(original.getTxnDate(), clone.getTxnDate());
                Company company = clone.getCompany();
                assertEquals("New HISTORY", company.getDisplayName());
                assertNotNull(company.getActiveChartOfAccounts());
                assertEquals(company.getId(), company.getActiveChartOfAccounts().getCompany().getId());
            }
            var admin = deletionAdmin(jpa);
            var inactive = admin.setCompanyActive(admin.requireActiveCompany("HISTORY"), false);
            var review = admin.reviewDeletion(inactive.id());
            assertTrue(review.blockers().stream().anyMatch(text -> text.contains("Journal entries")));
            assertThrows(IllegalStateException.class, () -> admin.deleteCompany(review));
            assertEquals(1, transactionCount(jpa, "HISTORY"));
        }
    }

    @Test
    void inactiveChartOnlyCloneCanBeDeletedWithSetupAuditRetained()
    {
        try (Jpa jpa = new Jpa(directory.resolve("delete-chart-setup")))
        {
            FundTransferTestFixture.seed(jpa);
            var clone = service(jpa, ReservedSecurityRole.ADMIN);
            var result = clone.finish(clone.review("DEFAULT", company("WIZARD 1"), Set.of(ACCOUNTS), "DEFAULT"));
            assertTrue(result.committed(), () -> result.messages().toString());
            var admin = deletionAdmin(jpa);
            var target = admin.requireActiveCompany("WIZARD 1");
            assertTrue(admin.reviewDeletion(target.id()).blockers().stream()
                    .anyMatch(text -> text.contains("Deactivate Company")));
            admin.setCompanyActive(target, false);
            var review = admin.reviewDeletion(target.id());
            assertTrue(review.blockers().isEmpty(), review.blockers()::toString);
            assertFalse(review.charts().isEmpty());
            assertTrue(review.charts().get(0).accounts() > 0);
            assertTrue(review.setupMappings() > 0);
            assertEquals(1L, review.setupAuditEvents());
            admin.deleteCompany(review);
            assertTrue(admin.findCompany("WIZARD 1").isEmpty());
            assertEquals(1, transactionCount(jpa, "DEFAULT"));
            try (var em = jpa.em())
            {
                assertEquals(0L, ((Number) em.createNativeQuery("select count(*) from interchange_identity where company_id = :id")
                        .setParameter("id", target.id()).getSingleResult()).longValue());
                assertEquals("COMPANY_CLONED", em.createNativeQuery("""
                        select action_type from audit_event where company_id is null
                        and deleted_company_id = :id and deleted_company_code = 'WIZARD 1'
                        """).setParameter("id", target.id()).getSingleResult());
            }
        }
    }

    @Test
    void setupCloneOmitsJournalAndRejectsDuplicateTargetsAndUnauthorizedRequests()
    {
        try (Jpa jpa = new Jpa(directory.resolve("setup")))
        {
            FundTransferTestFixture.seed(jpa);
            var service = service(jpa, ReservedSecurityRole.ADMIN);
            var draft = service.review("DEFAULT", company("SETUP"), Set.of(ACCOUNTS, FUNDS), "DEFAULT");
            assertFalse(draft.preview().hasBlockingErrors(), () -> draft.preview().operation().messages().toString());
            var result = service.finish(draft);
            assertTrue(result.committed(), () -> result.messages().toString());
            assertEquals(0, transactionCount(jpa, "SETUP"));
            assertEquals(1, transactionCount(jpa, "DEFAULT"));
            assertThrows(IllegalArgumentException.class,
                    () -> service.review("DEFAULT", company("SETUP"), Set.of(ACCOUNTS), "DEFAULT"));
            assertThrows(org.nonprofitbookkeeping.service.AuthorizationException.class,
                    () -> service(jpa, ReservedSecurityRole.ACCOUNTANT)
                            .review("DEFAULT", company("DENIED"), Set.of(ACCOUNTS), "DEFAULT"));
        }
    }

    @Test
    void statementHistoryAndReconciliationCanBeCopiedSeparately()
    {
        try (Jpa jpa = new Jpa(directory.resolve("banking")))
        {
            try (var em = jpa.em())
            {
                em.getTransaction().begin();
                SclxBankingSnapshotQueryServiceTest.seedCompany(em, "SOURCE", "Bank", "Checking", "sample.ofx", "REF", true);
                em.getTransaction().commit();
            }
            var service = service(jpa, ReservedSecurityRole.ADMIN, "SOURCE");
            var setup = service.finish(service.review("SOURCE", company("BANK_SETUP"), Set.of(BANKS), "SOURCE"));
            assertTrue(setup.committed(), () -> setup.messages().toString());
            assertEquals(0, transactionCount(jpa, "BANK_SETUP"));
            var setupSnapshot = new SclxCoreSnapshotQueryService(jpa, () -> "BANK_SETUP").query(Instant.now());
            var setupBank = SclxBankConfigurationExtension.data(setupSnapshot.extensions()).accounts().get(0);
            assertEquals(0, setupBank.openingBalance().signum());
            assertNull(setupBank.openingDate());
            for (var selection : java.util.Map.of("STATEMENTS", STATEMENTS, "RECONCILED", RECONCILIATION).entrySet())
            {
                var draft = service.review("SOURCE", company(selection.getKey()), Set.of(selection.getValue()), "SOURCE");
                assertTrue(draft.included().containsAll(Set.of(BANKS, JOURNAL, STATEMENTS)));
                assertFalse(draft.preview().hasBlockingErrors(), () -> draft.preview().operation().messages().toString());
                var result = service.finish(draft);
                assertTrue(result.committed(), () -> result.messages().toString());
                var snapshot = new SclxCoreSnapshotQueryService(jpa, selection::getKey).query(Instant.now());
                assertEquals(1, SclxBankStatementFactsExtension.data(snapshot.extensions()).statementLines().size());
                assertEquals(selection.getValue() == RECONCILIATION ? 1 : 0,
                        SclxReconciliationExtension.data(snapshot.extensions()).sessions().size());
            }
        }
    }

    private static CompanyCloneService service(Jpa jpa, ReservedSecurityRole role)
    {
        return service(jpa, role, "DEFAULT");
    }

    private static CompanyAdminService deletionAdmin(Jpa jpa)
    {
        var authentication = new AuthenticationService(jpa);
        authentication.initializeSecurityIfUnambiguous();
        long adminId = authentication.loginAccounts("DEFAULT").stream().filter(account -> account.username().equals("ADMIN"))
                .findFirst().orElseThrow().userId();
        var admin = authentication.authenticate("DEFAULT", adminId, new char[0]);
        return new CompanyAdminService(jpa, new AuthorizationGuard(jpa, () -> Optional.of(admin)));
    }

    private static CompanyCloneService service(Jpa jpa, ReservedSecurityRole role, String company)
    {
        var admin = new AuthenticatedUserSession(1, "tester", "Tester", company, Set.of(role), Instant.now(), Instant.now());
        return new CompanyCloneService(jpa, new AuthorizationGuard(jpa, () -> Optional.of(admin)));
    }

    private static CompanyCommand company(String code)
    {
        return new CompanyCommand(null, code, "New " + code, null, null, null, true, 1, 1, "USD");
    }

    private static long transactionCount(Jpa jpa, String company)
    {
        try (var em = jpa.em())
        {
            return em.createQuery("select count(t) from Txn t where t.company.code=:code", Long.class)
                    .setParameter("code", company).getSingleResult();
        }
    }
}
