package org.nonprofitbookkeeping.interchange.sclx;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nonprofitbookkeeping.model.Activity;
import org.nonprofitbookkeeping.model.BudgetCategory;
import org.nonprofitbookkeeping.model.Company;
import org.nonprofitbookkeeping.model.Counterparty;
import org.nonprofitbookkeeping.model.CounterpartyKind;
import org.nonprofitbookkeeping.model.Merchant;
import org.nonprofitbookkeeping.persistence.Jpa;
import org.nonprofitbookkeeping.service.AuthenticatedUserSession;
import org.nonprofitbookkeeping.service.AuthorizationGuard;
import org.nonprofitbookkeeping.service.ReservedSecurityRole;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SetupDataTransferTest
{
    @TempDir Path directory;

    @Test
    void sixSectionsRoundTripWithoutHistoryOrProfileChanges() throws IOException
    {
        Path sourcePath = directory.resolve("source");
        Path targetPath = directory.resolve("target");
        try (Jpa source = new Jpa(sourcePath); Jpa target = new Jpa(targetPath))
        {
            try (var em = source.em())
            {
                em.getTransaction().begin();
                SclxBankingSnapshotQueryServiceTest.seedCompany(em,
                        "SOURCE", "Bank", "Checking", "sample.ofx", "REF", true);
                Company company = em.createQuery("from Company where code='SOURCE'", Company.class).getSingleResult();
                var event = new Activity();
                event.setCompany(company);
                event.setCode("EVENT");
                event.setName("Event");
                em.persist(event);
                var party = new Counterparty();
                party.setCompany(company);
                party.setDisplayName("Payee");
                party.setKind(CounterpartyKind.ORG);
                em.persist(party);
                var merchant = new Merchant();
                merchant.setCompany(company);
                merchant.setName("Merchant");
                em.persist(merchant);
                var category = new BudgetCategory();
                category.setCompany(company);
                category.setCode("CATEGORY");
                category.setName("Category");
                em.persist(category);
                em.getTransaction().commit();
            }
            var exporter = transfer(source, "SOURCE", sourcePath);
            var importer = transfer(target, "DEFAULT", targetPath);
            for (var section : SetupDataTransfer.Section.values())
            {
                Path file = exporter.export(section, directory.resolve(section.name() + ".sclx"));
                var review = importer.preview(section, file);
                assertFalse(review.hasBlockingErrors(), () -> section + " " + review.operation().messages());
                assertTrue(review.operation().counts().created() > 0, section::name);
                var result = importer.commit(section, file, review);
                assertTrue(result.committed(), () -> section + " " + result.messages());
                assertThrows(IllegalArgumentException.class, () -> importer.preview(
                        section == SetupDataTransfer.Section.FUNDS ? SetupDataTransfer.Section.MERCHANTS
                                : SetupDataTransfer.Section.FUNDS, file));
            }
            Path bankFile = Files.copy(directory.resolve("BANKING.sclx"), directory.resolve("BANKING.json"));
            var localImporter = transfer(source, "DEFAULT", sourcePath);
            var localReview = localImporter.preview(SetupDataTransfer.Section.BANKING, bankFile);
            assertFalse(localReview.hasBlockingErrors(), () -> localReview.operation().messages().toString());
            var localResult = localImporter.commit(SetupDataTransfer.Section.BANKING, bankFile, localReview);
            assertTrue(localResult.committed(), () -> localResult.messages().toString());
            var sourceSnapshot = new SclxCoreSnapshotQueryService(source, () -> "SOURCE").query(Instant.now());
            assertEquals(1, sourceSnapshot.transactions().size());

            var snapshot = new SclxCoreSnapshotQueryService(target, () -> "DEFAULT").query(Instant.now());
            assertEquals("DEFAULT", snapshot.organization().code());
            assertEquals("Default Company", snapshot.organization().name());
            assertTrue(snapshot.transactions().isEmpty());
            assertEquals(1, snapshot.funds().size());
            assertEquals(1, SclxPartyExtension.data(snapshot.extensions()).counterparties().size());
            assertEquals(1, SclxPartyExtension.data(snapshot.extensions()).merchants().size());
            assertEquals(1, SclxBankConfigurationExtension.data(snapshot.extensions()).accounts().size());
            assertEquals(1, snapshot.chartOfAccounts().size(), "Only bank-linked ledger definitions are copied");
            assertTrue(SclxBankStatementFactsExtension.data(snapshot.extensions()).statementLines().isEmpty());
        }
    }

    private static SetupDataTransfer transfer(Jpa jpa, String company, Path database)
    {
        var identity = new AuthenticatedUserSession(1, "tester", "Tester", company,
                Set.of(ReservedSecurityRole.MANAGER), Instant.now(), Instant.now());
        return new SetupDataTransfer(jpa, new AuthorizationGuard(jpa, () -> Optional.of(identity)), company, database);
    }
}
