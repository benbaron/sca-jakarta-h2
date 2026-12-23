package org.nonprofitbookkeeping.report;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import jakarta.persistence.EntityManager;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nonprofitbookkeeping.model.Account;
import org.nonprofitbookkeeping.model.AccountSubtype;
import org.nonprofitbookkeeping.model.BudgetCategory;
import org.nonprofitbookkeeping.model.Fund;
import org.nonprofitbookkeeping.model.Txn;
import org.nonprofitbookkeeping.model.TxnSplit;
import org.nonprofitbookkeeping.persistence.Jpa;
import org.nonprofitbookkeeping.service.ExchequerPdfFormRenderer;
import org.nonprofitbookkeeping.service.FinancialReportDisplayFormat;
import org.nonprofitbookkeeping.service.FinancialReportService;
import org.nonprofitbookkeeping.service.FundTransferTestFixture;
import org.nonprofitbookkeeping.service.PoiXlsxFinancialReportAdapter;
import org.nonprofitbookkeeping.service.SupplementalOpenItemQueryService;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ExchequerReportFormsTest
{
    private static final LocalDate START = LocalDate.of(2026, 1, 1);
    private static final LocalDate END = LocalDate.of(2026, 3, 31);
    private static final FinancialReportDisplayFormat FORMAT = FinancialReportDisplayFormat.plain();
    private static final ReportPresentationMetadata METADATA =
            new ReportPresentationMetadata("", "Example Branch", "", "", "USD", 1, 1);

    @Test
    void workbookStatementsReuseCanonicalTotalsAndPrintPortrait(@TempDir Path directory) throws Exception
    {
        try (var jpa = new Jpa(directory.resolve("statements")))
        {
            var fixture = FundTransferTestFixture.seed(jpa);
            try (var em = jpa.em())
            {
                em.getTransaction().begin();
                em.find(Account.class, fixture.bank()).setSubtype(AccountSubtype.CASH);
                em.getTransaction().commit();
            }
            var service = service(jpa);
            var balance = service.execute(request(ReportDefinition.BALANCE_SHEET));
            var income = service.execute(request(ReportDefinition.INCOME_STATEMENT));
            assertEquals("Cash breakout", balance.form().sections().get(0).title());
            assertEquals("Reconciliation to Income Statement", balance.form().sections().get(4).title());
            assertEquals("Expenses", income.form().sections().get(1).title());
            assertAmount("0.00", last(balance.form().sections().get(4)).value("ending"));
            assertAmount("0.00", last(income.form().sections().get(2)).value("total"));
            assertAmount("200.00", last(income.form().sections().get(0)).value("total"));
            assertTrue(balance.tabular());
            assertTrue(income.csv().contains("200.00"));
            assertPdf(balance.form(), "Balance Statement", "CASH BREAKOUT", false);
            assertPdf(income.form(), "Income Statement", "EXPENSES", false);
        }
    }

    @Test
    void bankFormGroupsAllocationsAndUsesCutoffAndDatedReversals(@TempDir Path directory) throws Exception
    {
        try (var jpa = new Jpa(directory.resolve("bank")))
        {
            var fixture = FundTransferTestFixture.seed(jpa);
            try (var em = jpa.em())
            {
                em.getTransaction().begin();
                payment(em, fixture, START.minusDays(5), "Prior year", "CHECK", "101", null, "10", "5");
                payment(em, fixture, START.plusDays(5), "Clears later", "CHECK", "102", END.plusDays(2), "20", "6");
                payment(em, fixture, START.plusDays(6), "Cleared EFT", "EFT", "E21", START.plusDays(8), "12", "2");
                var reversed = payment(em, fixture, START.plusDays(9), "Reversed", "CHECK", "103", null, "7", "1");
                var reversal = payment(em, fixture, START.plusDays(11), "Reversal", null, null, null, "-7", "-1");
                reversal.setReversalOf(reversed);
                payment(em, fixture, START.plusDays(13), "Missing method", null, null, null, "9", "1");
                payment(em, fixture, END.plusDays(1), "Future", "CHECK", "104", null, "2", "1");
                em.getTransaction().commit();
            }
            var result = service(jpa).execute(request(ReportDefinition.CHECKS_AND_TRANSFERS));
            var sections = result.form().sections();
            assertEquals(3, sections.size());
            assertEquals(3, sections.get(0).rows().size()); // Two instruments and the subtotal.
            assertAmount("41.00", last(sections.get(0)).value("amount"));
            assertAmount("40.00", last(sections.get(1)).value("amount"));
            assertEquals("Reversed", sections.get(1).rows().get(2).value("status"));
            assertEquals(1, sections.get(2).rows().size());
            assertFalse(result.csv().contains("Future"));
            assertPdf(result.form(), "Checks and Transfers", "OUTSTANDING AT THE REPORT DATE", true);

            var earlier = new ReportRequest(ReportDefinition.CHECKS_AND_TRANSFERS, START, START.plusDays(10),
                    ReportFundOption.ALL_FUNDS, 400, new ReportDomainFilter.AccountSelection(fixture.bank()));
            assertAmount("49.00", last(service(jpa).execute(earlier).form().sections().get(0)).value("amount"));
        }
    }

    @Test
    void everyReportUsesTheSameCompanyAndScopeParameters(@TempDir Path directory) throws Exception
    {
        try (var jpa = new Jpa(directory.resolve("catalog")))
        {
            FundTransferTestFixture.seed(jpa);
            var execution = new ReportExecutionService(new FinancialReportService(jpa, () -> "DEFAULT"), FORMAT,
                    new SemanticAccountingReportQueryService(jpa, () -> "DEFAULT"),
                    new AssetInventoryReportQueryService(jpa, () -> "DEFAULT"),
                    new SupplementalOpenItemQueryService(jpa, () -> "DEFAULT"), METADATA);
            for (var definition : ReportDefinition.catalog())
            {
                var options = new ReportHeaderOptions("Example Foundation", List.of("Quarterly review", "Finance committee"));
                var request = new ReportRequest(definition, START, END, ReportFundOption.ALL_FUNDS, 400,
                        ReportDomainFilter.NONE, options);
                var result = execution.execute(request);
                var heading = result.headerLines().stream().map(ReportTableModel.HeaderLine::text).toList();
                String expectedScope = definition.dateMode() == ReportDefinition.DateMode.AS_OF
                        ? "As of " + END : START + " through " + END;
                assertEquals(List.of("Example Foundation", "Quarterly review", "Finance committee"),
                        heading.subList(0, 3), definition.id());
                assertTrue(heading.get(3).startsWith(expectedScope), definition.id());
                assertTrue(result.text().startsWith(String.join("\n", heading)), definition.id());
                assertFalse(definition.displayName().contains("SCA"), definition.id());
                if (result.semantic())
                {
                    assertFalse(result.semanticTemplate().path("title").asText().contains("SCA"), definition.id());
                }
            }
        }
    }

    @Test
    void workbookTablesUseSeparateSchedulesAndRetainTheRecordedAccountAndCategory(@TempDir Path directory) throws Exception
    {
        try (var jpa = new Jpa(directory.resolve("schedules")))
        {
            var fixture = FundTransferTestFixture.seed(jpa);
            try (var em = jpa.em())
            {
                em.getTransaction().begin();
                var paid = payment(em, fixture, START.plusDays(5), "Printed programs", "CHECK", "001",
                        null, "25", "5");
                payment(em, fixture, END.plusDays(1), "Future purchase", null, null, null, "30", "5");
                var category = new BudgetCategory();
                category.setCompany(paid.getCompany());
                category.setCode("PRINT");
                category.setName("Printing");
                em.persist(category);
                em.createQuery("from TxnSplit s where s.txn = :txn and s.account.id = :account", TxnSplit.class)
                        .setParameter("txn", paid).setParameter("account", fixture.expense())
                        .getResultList().forEach(split -> split.setBudgetCategory(category));
                em.getTransaction().commit();
            }
            var financial = new FinancialReportService(jpa, () -> "DEFAULT");
            var execution = new ReportExecutionService(financial, FORMAT,
                    new SemanticAccountingReportQueryService(jpa, () -> "DEFAULT"),
                    new AssetInventoryReportQueryService(jpa, () -> "DEFAULT"),
                    new SupplementalOpenItemQueryService(jpa, () -> "DEFAULT"), METADATA);
            var defaultResult = execution.execute(request(ReportDefinition.WORKBOOK_TABLES));
            var custom = new ReportHeaderOptions("Example Branch — Reports", List.of("Treasurer's packet", "Review copy"));
            var result = execution.execute(new ReportRequest(ReportDefinition.WORKBOOK_TABLES, START, END,
                    ReportFundOption.ALL_FUNDS, 400, ReportDomainFilter.NONE, custom));
            var form = result.form();
            assertTrue(form.separateSections());
            assertEquals("Schedules", form.sections().get(0).title());
            var expense = form.sections().stream().filter(section -> section.title().equals("Expense Detail"))
                    .findFirst().orElseThrow();
            assertEquals(0, financial.incomeStatement(START, END, null).totalExpense()
                    .compareTo((BigDecimal) last(expense).value("amount")));
            assertAmount("30.00", last(expense).value("amount"));
            assertTrue(expense.rows().get(0).value("dimensions").toString().contains("Printing"));
            assertTrue(result.csv().startsWith("Company,Scope,Currency,Schedule,Basis,Row,Field,Value"));
            assertEquals(defaultResult.csv(), result.csv());
            assertTrue(result.csv().contains("Transfers Between Funds"));
            assertFalse(result.csv().contains("Future purchase"));
            assertTrue(result.text().contains("Cost of sales"));
            assertTrue(result.text().contains("As of " + FORMAT.formatDate(END)));
            assertTrue(result.text().startsWith("Example Branch — Reports\nTreasurer's packet\nReview copy\n"));

            var pdf = new PdfReader(new ExchequerPdfFormRenderer(FORMAT).render(form));
            try
            {
                var text = new PdfTextExtractor(pdf);
                assertTrue(pdf.getNumberOfPages() >= form.sections().size());
                assertTrue(text.getTextFromPage(1).contains("SCHEDULES"));
                boolean receivablesStart = false;
                for (int page = 2; page <= pdf.getNumberOfPages(); page++)
                {
                    String content = text.getTextFromPage(page);
                    if (content.contains("ACCOUNTS RECEIVABLE"))
                    {
                        receivablesStart = content.contains("Example Branch") && content.contains("As of")
                                && content.contains("Treasurer's packet") && content.contains("Review copy");
                        break;
                    }
                }
                assertTrue(receivablesStart, "Receivables must start on a new page with the company and cutoff.");
            }
            finally
            {
                pdf.close();
            }
            try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(new PoiXlsxFinancialReportAdapter().render(form))))
            {
                assertEquals(form.sections().size(), workbook.getNumberOfSheets());
                var sheet = workbook.getSheet("Expense Detail");
                assertEquals("Example Branch — Reports", sheet.getRow(0).getCell(0).getStringCellValue());
                assertEquals("Treasurer's packet", sheet.getRow(1).getCell(0).getStringCellValue());
                assertEquals("Review copy", sheet.getRow(2).getCell(0).getStringCellValue());
                assertEquals("Expense Detail", sheet.getRow(4).getCell(0).getStringCellValue());
                assertEquals("Date", sheet.getRow(6).getCell(1).getStringCellValue());
                assertEquals(CellType.NUMERIC, sheet.getRow(7).getCell(1).getCellType());
                assertEquals(START.plusDays(5), sheet.getRow(7).getCell(1).getLocalDateTimeCellValue().toLocalDate());
                assertEquals("Printed programs", sheet.getRow(7).getCell(4).getStringCellValue());
                assertEquals(30.0, sheet.getRow(sheet.getLastRowNum()).getCell(5).getNumericCellValue());
                assertNotNull(workbook.getSheet("NMR Movements"));
            }
        }
    }

    private static ReportExecutionService service(Jpa jpa)
    {
        return new ReportExecutionService(new FinancialReportService(jpa), FORMAT,
                new SemanticAccountingReportQueryService(jpa, () -> "DEFAULT"), null, METADATA);
    }

    private static ReportRequest request(ReportDefinition definition)
    {
        return new ReportRequest(definition, START, END, ReportFundOption.ALL_FUNDS, 400);
    }

    private static Txn payment(EntityManager em, FundTransferTestFixture fixture, LocalDate date, String memo,
            String method, String reference, LocalDate cleared, String general, String designated)
    {
        Account bank = em.find(Account.class, fixture.bank());
        Account expense = em.find(Account.class, fixture.expense());
        var txn = new Txn();
        txn.setCompany(bank.getChart().getCompany());
        txn.setTxnDate(date);
        txn.setMemo(memo);
        txn.setStatus("ENTERED");
        em.persist(txn);
        List<Long> fundIds = List.of(fixture.source(), fixture.destination());
        List<BigDecimal> amounts = List.of(new BigDecimal(general), new BigDecimal(designated));
        for (int i = 0; i < fundIds.size(); i++)
        {
            Fund fund = em.find(Fund.class, fundIds.get(i));
            var split = split(txn, bank, fund, amounts.get(i).negate());
            split.setPaymentMethod(method);
            split.setPaymentReference(reference);
            split.setPaymentIssuedOn(method == null ? null : date);
            if (cleared != null)
            {
                split.setBankCleared(true);
                split.setBankClearedOn(cleared);
            }
            em.persist(split);
            em.persist(split(txn, expense, fund, amounts.get(i)));
        }
        return txn;
    }

    private static TxnSplit split(Txn txn, Account account, Fund fund, BigDecimal amount)
    {
        var split = new TxnSplit();
        split.setTxn(txn);
        split.setAccount(account);
        split.setFund(fund);
        split.setAmountSigned(amount);
        return split;
    }

    private static ReportTableModel.Row last(ReportTableModel section)
    {
        return section.rows().get(section.rows().size()-1);
    }

    private static void assertAmount(String expected, Object actual)
    {
        assertInstanceOf(BigDecimal.class, actual);
        assertEquals(0, new BigDecimal(expected).compareTo((BigDecimal) actual));
    }

    private static void assertPdf(ReportForm form, String title, String heading, boolean landscape) throws Exception
    {
        var reader = new PdfReader(new ExchequerPdfFormRenderer(FORMAT).render(form));
        try
        {
            var page = reader.getPageSizeWithRotation(1);
            assertEquals(landscape, page.getWidth() > page.getHeight());
            String text = new PdfTextExtractor(reader).getTextFromPage(1);
            assertTrue(text.contains(title), text);
            assertTrue(text.contains(heading), text);
        }
        finally
        {
            reader.close();
        }
    }
}
