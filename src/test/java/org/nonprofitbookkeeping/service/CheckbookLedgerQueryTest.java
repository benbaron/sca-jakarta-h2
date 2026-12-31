package org.nonprofitbookkeeping.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nonprofitbookkeeping.model.Account;
import org.nonprofitbookkeeping.model.AccountType;
import org.nonprofitbookkeeping.model.Counterparty;
import org.nonprofitbookkeeping.model.NormalBalance;
import org.nonprofitbookkeeping.model.TransactionInformation;
import org.nonprofitbookkeeping.persistence.Jpa;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.nonprofitbookkeeping.service.FundTransferTestFixture.line;

class CheckbookLedgerQueryTest
{
    private static final LocalDate START = LocalDate.of(2026, 3, 1);
    private static final LocalDate END = LocalDate.of(2026, 3, 31);

    @Test
    void selectedAccountBalancesUseLedgerOpeningsAndReconciliationDates(@TempDir Path directory)
    {
        try (var jpa = new Jpa(directory.resolve("checkbook")))
        {
            BankReconciliationMutationIntegrityTest.seed(jpa);
            long vendorId;
            long offsetId;
            try (var em = jpa.em())
            {
                em.getTransaction().begin();
                var checking = em.find(Account.class, 1001L);
                checking.setOpeningBalance(new BigDecimal("100.00"));
                var vendor = new Counterparty();
                vendor.setCompany(checking.getChart().getCompany());
                vendor.setDisplayName("Summit Print");
                em.persist(vendor);
                var offset = new Account();
                offset.setChart(checking.getChart());
                offset.setCode("3000");
                offset.setName("Equity");
                offset.setAccountType(AccountType.EQUITY);
                offset.setNormalBalance(NormalBalance.CREDIT);
                offset.setPosting(true);
                offset.setActive(true);
                em.persist(offset);
                em.getTransaction().commit();
                vendorId = vendor.getId();
                offsetId = offset.getId();
            }
            var entry = new TransactionEntryService(jpa, () -> "SCA");
            entry.enter(new TransactionCommand(START.minusDays(1), null, "Prior activity", null,
                    List.of(line(1001, 2001, "20", "0"), line(1002, 2001, "0", "20"))));
            var later = entry.enter(new TransactionCommand(START.plusDays(18), vendorId, "Split equipment", null,
                    List.of(line(1001, 2001, "0", "2"), line(1001, 2001, "0", "3"),
                            line(1002, 2001, "5", "0")), List.of(),
                    new TransactionInformation("CHK-9", START.plusDays(20), null)));
            entry.enter(new TransactionCommand(START.plusDays(19), null, "Bank mentions in header only", 1001L,
                    List.of(line(1002, 2001, "11", "0"), line(offsetId, 2001, "0", "11"))));
            var reconciliation = new BankReconciliationWorkspaceService(jpa);
            long session = reconciliation.start(new BankReconciliationWorkspaceService.StartCommand(
                    "SCA", 3001L, END, new BigDecimal("94.25"), null, null)).sessionId();
            reconciliation.confirmOpening(session, START, new BigDecimal("120"), true);
            reconciliation.matchSelected(session, 7001L, 5001L, true);

            var query = new BankingWorkspaceQuery(jpa);
            var checking = query.checkbook("SCA", 3001, START, END);
            assertMoney("120.00", checking.opening());
            assertMoney("89.25", checking.ending());
            assertEquals(List.of(4001L, later.id()), checking.rows().stream().map(BankingWorkspaceQuery.CheckbookRow::transactionId).toList());
            var cleared = checking.rows().get(0);
            assertMoney("-25.75", cleared.net());
            assertMoney("94.25", cleared.balance());
            assertEquals(LocalDate.of(2026, 3, 16), cleared.statementDate());
            assertEquals(LocalDate.of(2026, 3, 16), cleared.clearedOn());
            var uncleared = checking.rows().get(1);
            assertMoney("-5", uncleared.net());
            assertEquals("Summit Print", uncleared.payee());
            assertEquals("CHK-9", uncleared.reference());
            assertEquals("Unrestricted", uncleared.fund());
            assertEquals(START.plusDays(20), uncleared.statementDate());
            assertNull(uncleared.clearedOn());

            var savings = query.checkbook("SCA", 3002, START, END);
            assertEquals(List.of(4003L), savings.rows().stream().map(BankingWorkspaceQuery.CheckbookRow::transactionId).toList());
            assertMoney("-7", savings.ending());
            assertThrows(IllegalArgumentException.class, () -> query.checkbook("SCA", 3101, START, END));
        }
    }

    private static void assertMoney(String expected, BigDecimal actual)
    {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), actual.toPlainString());
    }
}
