package org.nonprofitbookkeeping.interchange.coa;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nonprofitbookkeeping.model.Account;
import org.nonprofitbookkeeping.model.AccountFunction;
import org.nonprofitbookkeeping.model.AccountSubtype;
import org.nonprofitbookkeeping.model.ChartStatus;
import org.nonprofitbookkeeping.model.NormalBalance;
import org.nonprofitbookkeeping.persistence.Jpa;
import org.nonprofitbookkeeping.service.FundTransferTestFixture;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SimpleCoaCsvImportTest
{
    @TempDir Path directory;

    @Test
    void approvedCsvCreatesAnInactiveDraftWithBankHierarchyAndContraAsset() throws Exception
    {
        try (Jpa jpa = new Jpa(directory.resolve("create")))
        {
            FundTransferTestFixture.seed(jpa);
            String csv = """
                    code,name,type,normal_balance,parent_code,posting,subtype
                    0010,"Checking, operations",ASSET,DEBIT,0001,true,BANK
                    0001,Cash and Bank,ASSET,DEBIT,,false,
                    1590,Accumulated Depreciation,ASSET,CREDIT,,true,FIXED_ASSET
                    """;
            Path source = Files.writeString(directory.resolve("chart.CSV"), "\uFEFF" + csv.replace("\n", "\r\n"));
            var service = new ChartOfAccountsJsonService(jpa, () -> "DEFAULT");
            var request = new CoaImportRequest(source, CoaImportMode.CREATE_NEW_CHART, "CSV draft", "1", Map.of(), false, null, null, CoaImportRequest.SourceFormat.CSV);
            var preview = service.preview(request);
            assertFalse(preview.hasBlockingErrors(), preview.messages().toString());
            assertEquals(3, preview.counts().created());
            assertEquals(csv.replace("\n", "\r\n"), service.sourceText(preview));
            assertTrue(new ChartOfAccountsJsonImportService(jpa, () -> "DEFAULT").commit(preview).committed());

            Path compatibilitySource = Files.writeString(directory.resolve("donor.csv"), """
                    {"chartOfAccounts":[{"accountNumber":"1000","name":"Checking","accountType":"BANK",
                      "increaseSide":"DEBIT","currency":"USD"}]}
                    """);
            var compatibility = service.preview(new CoaImportRequest(
                    compatibilitySource, CoaImportMode.CREATE_NEW_CHART, "Compatibility", "1", Map.of(), false));
            assertFalse(compatibility.hasBlockingErrors(), compatibility.messages().toString());
            assertEquals(CoaChartData.SourceFamily.DONOR_COMPATIBILITY, compatibility.chart().sourceFamily());

            try (var em = jpa.em())
            {
                var checking = em.createQuery("from Account a where a.chart.name = 'CSV draft' and a.code = '0010'", Account.class)
                        .getSingleResult();
                assertEquals("Checking, operations", checking.getName());
                assertEquals(AccountFunction.BANK, checking.getAccountFunction());
                assertEquals("0001", checking.getParent().getCode());
                assertFalse(checking.getParent().isPosting());
                assertTrue(checking.isActive());
                assertEquals(ChartStatus.DRAFT, checking.getChart().getStatus());
                assertEquals(NormalBalance.CREDIT, em.createQuery("""
                        select a.normalBalance from Account a where a.chart.name = 'CSV draft' and a.code = '1590'
                        """, NormalBalance.class).getSingleResult());
                assertEquals(4L, em.createQuery("""
                        select count(i) from InterchangeIdentity i where i.sourceSystem like 'COA_CSV/SIMPLE_CSV_1_0/%'
                        """, Long.class).getSingleResult());
            }
        }
    }

    @Test
    void mergePreservesUnspecifiedFieldsAndBlocksStaleFilesAndInvalidRows() throws Exception
    {
        try (Jpa jpa = new Jpa(directory.resolve("merge")))
        {
            var fixture = FundTransferTestFixture.seed(jpa);
            String code;
            long chartId;
            try (var em = jpa.em())
            {
                em.getTransaction().begin();
                var account = em.find(Account.class, fixture.bank());
                code = account.getCode();
                chartId = account.getChart().getId();
                account.setActive(false);
                account.setSubtype(AccountSubtype.CASH);
                account.setDescription("Existing definition");
                account.setEffectiveFrom(LocalDate.of(2024, 1, 1));
                account.setOpeningBalance(new BigDecimal("25.00"));
                em.getTransaction().commit();
            }

            String csv = "code,name,type,normal_balance,subtype\n" + code + ",Renamed checking,ASSET,DEBIT,BANK\n";
            Path source = Files.writeString(directory.resolve("changes.csv"), csv);
            var service = new ChartOfAccountsJsonService(jpa, () -> "DEFAULT");
            var commit = new ChartOfAccountsJsonImportService(jpa, () -> "DEFAULT");
            var request = new CoaImportRequest(source, CoaImportMode.MERGE_BY_CODE, "", "", Map.of(), false, null, chartId, CoaImportRequest.SourceFormat.CSV);
            var preview = service.preview(request);
            assertFalse(preview.hasBlockingErrors(), preview.messages().toString());
            assertEquals(CoaPreviewItem.Disposition.UPDATE, preview.items().get(0).disposition());
            assertTrue(preview.confirmationsSatisfied());

            var draft = new CoaImportReviewDraft(preview);
            var rowBeforeSwitch = draft.account(0);
            draft.apply(0, CoaImportReviewDraft.definition(rowBeforeSwitch, code, "Reviewed name",
                    rowBeforeSwitch.type(), rowBeforeSwitch.function(), rowBeforeSwitch.subtype(), rowBeforeSwitch.normalBalance(),
                    rowBeforeSwitch.parentCode(), rowBeforeSwitch.posting(), rowBeforeSwitch.active(),
                    rowBeforeSwitch.effectiveFrom(), rowBeforeSwitch.effectiveTo(), rowBeforeSwitch.openingBalance(),
                    rowBeforeSwitch.description(), null));
            var createTarget = service.preview(new CoaImportRequest(
                    source, CoaImportMode.CREATE_NEW_CHART, "Other chart", "1", Map.of(), false, null, null, CoaImportRequest.SourceFormat.CSV));
            var retargeted = draft.retarget(createTarget).account(0);
            assertEquals("Reviewed name", retargeted.name());
            assertTrue(retargeted.active());
            assertEquals(BigDecimal.ZERO, retargeted.openingBalance());
            assertNull(retargeted.description());

            Files.writeString(source, csv + "8000,New,EXPENSE,DEBIT,\n");
            assertThrows(IllegalStateException.class, () -> commit.commit(preview));
            Files.writeString(source, csv);
            assertTrue(commit.commit(preview).committed());
            try (var em = jpa.em())
            {
                var existing = em.find(Account.class, fixture.bank());
                assertEquals("Renamed checking", existing.getName());
                assertEquals(AccountFunction.BANK, existing.getAccountFunction());
                assertEquals(AccountSubtype.CASH, existing.getSubtype());
                assertFalse(existing.isActive());
                assertEquals(0, new BigDecimal("25.00").compareTo(existing.getOpeningBalance()));
                assertEquals(LocalDate.of(2024, 1, 1), existing.getEffectiveFrom());
                assertEquals("Existing definition", existing.getDescription());
            }
            assertEquals(CoaPreviewItem.Disposition.IDENTICAL, service.preview(request).items().get(0).disposition());

            Files.writeString(source, """
                    code,name,type,normal_balance,parent_code,posting,subtype
                    9010,Incorrect parent,ASSET,DEBIT,9000,true,
                    9010,Duplicate code,ASSET,DEBIT,,true,
                    9020,Unknown subtype,ASSET,DEBIT,,true,UNKNOWN
                    """);
            var invalidPreview = service.preview(request);
            assertTrue(invalidPreview.hasBlockingErrors());
            assertTrue(invalidPreview.messages().stream().anyMatch(m -> m.code().equals("COA_MISSING_PARENT")));
            assertTrue(invalidPreview.messages().stream().anyMatch(m -> m.code().equals("COA_DUPLICATE_TARGET_CODE")));
            assertTrue(invalidPreview.messages().stream().anyMatch(m -> m.message().contains("CSV line 4")));
            var review = new CoaImportReviewDraft(invalidPreview);
            review.remove(List.of(0, 1));
            var row = review.account(2);
            review.apply(2, CoaImportReviewDraft.definition(row, row.code(), row.name(), row.type(), null, null,
                    row.normalBalance(), null, true, true, null, null, BigDecimal.ZERO, null, null));
            var corrected = service.preview(review.request(false));
            assertFalse(corrected.hasBlockingErrors(), corrected.messages().toString());
            assertTrue(commit.commit(corrected).committed());
        }
    }
}
