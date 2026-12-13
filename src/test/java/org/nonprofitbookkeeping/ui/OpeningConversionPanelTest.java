package org.nonprofitbookkeeping.ui;

import jakarta.persistence.EntityManager;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.DatePicker;
import javafx.scene.control.TabPane;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.nonprofitbookkeeping.model.Account;
import org.nonprofitbookkeeping.model.AccountFunction;
import org.nonprofitbookkeeping.model.AccountType;
import org.nonprofitbookkeeping.model.ChartOfAccounts;
import org.nonprofitbookkeeping.model.ChartStatus;
import org.nonprofitbookkeeping.model.Company;
import org.nonprofitbookkeeping.model.CompanyBankAccount;
import org.nonprofitbookkeeping.model.NormalBalance;
import org.nonprofitbookkeeping.persistence.Jpa;
import org.nonprofitbookkeeping.service.AuthorizationGuard;
import org.nonprofitbookkeeping.service.OpeningConversionService;
import org.nonprofitbookkeeping.ui.OpeningBalancesReview.Area;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ResourceLock("ui-service-registry")
class OpeningConversionPanelTest
{
    private static final LocalDate CUTOFF = LocalDate.of(2026, 1, 31);
    @TempDir Path directory;
    private Jpa jpa;
    private Stage stage;
    private OpeningConversionService service;
    private Optional<org.nonprofitbookkeeping.service.AuthenticatedUserSession> previousUser;

    @BeforeEach
    void setup()
    {
        FxTestSupport.initToolkitOrSkip();
        previousUser = MainWindow.sharedSessionState().authenticatedUser();
        jpa = new Jpa(directory.resolve("opening-balances-ui"));
        seed();
        var guard = new AuthorizationGuard(jpa, MainWindow.sharedSessionState()::authenticatedUser);
        service = new OpeningConversionService(jpa, () -> "DEFAULT", guard);
        FxTestSupport.onFx(() ->
        {
            Platform.setImplicitExit(false);
            MainWindow.sharedSessionState().setAuthenticatedUser(UiPermissionTestSessions.manager());
            stage = new Stage();
            return null;
        });
    }

    @AfterEach
    void cleanup()
    {
        if (jpa == null) return;
        FxTestSupport.onFx(() ->
        {
            if (stage != null) stage.close();
            previousUser.ifPresentOrElse(MainWindow.sharedSessionState()::setAuthenticatedUser,
                    MainWindow.sharedSessionState()::clearAuthenticatedUser);
            return null;
        });
        jpa.close();
    }

    @Test
    void combinedReviewRequiresAcknowledgementAndWritePermissionAndRecordsOneSignOff() throws Exception
    {
        var opened = new java.util.concurrent.atomic.AtomicReference<AppPanelId>();
        OpeningBalancesReview review = FxTestSupport.onFx(() -> view(Area.SETUP, (panel, context) -> opened.set(panel), CUTOFF));
        await(review);
        FxTestSupport.onFx(() ->
        {
            var sign = button(review, "openingBalancesSignOff");
            assertTrue(sign.isVisible());
            assertTrue(sign.isDisabled());
            assertFalse(((TableView<?>) review.root().lookup("#openingBalancesChecks")).getItems().isEmpty());
            button(review, "openingBalancesOpenBANK").fire();
            assertEquals(AppPanelId.BANKING, opened.get());
            assertEquals(CUTOFF, review.date());
            ((CheckBox) review.root().lookup("#openingBalancesAttested")).setSelected(true);
            assertFalse(sign.isDisabled());
            MainWindow.sharedSessionState().setAuthenticatedUser(UiPermissionTestSessions.viewer());
            assertTrue(sign.isDisabled());
            MainWindow.sharedSessionState().setAuthenticatedUser(UiPermissionTestSessions.manager());
            assertFalse(sign.isDisabled());
            sign.fire();
            assertTrue(sign.isDisabled());
            return null;
        });
        await(review);
        assertEquals(1L, auditCount());
        FxTestSupport.onFx(() ->
        {
            assertFalse(button(review, "openingBalancesSignOff").isVisible());
            assertFalse(review.hasUnsavedChanges());
            assertTrue(((Label) review.root().lookup("#openingBalancesStatus")).getText().contains("signed off by"));
            button(review, "openingBalancesPreview").fire();
            return null;
        });
        await(review);
        assertFalse(FxTestSupport.onFx(() -> button(review, "openingBalancesSignOff").isVisible()));
        assertEquals(1L, auditCount());
    }

    @Test
    void ownerViewsShowOnlyTheirChecksAndCarryTheSameCutover() throws Exception
    {
        for (Area area : java.util.List.of(Area.ACCOUNTS, Area.BANK, Area.FIXED_ASSET, Area.INVENTORY, Area.JOURNAL))
        {
            OpeningBalancesReview review = FxTestSupport.onFx(() -> view(area, (panel, context) -> {}, CUTOFF));
            await(review);
            FxTestSupport.onFx(() ->
            {
                assertEquals(CUTOFF, ((DatePicker) review.root().lookup("#openingBalancesCutover")).getValue());
                assertTrue(review.root().lookup("#openingBalancesSignOff") == null);
                var tabs = (TabPane) review.root().lookup("#openingBalancesDetails");
                var checkTable = (TableView<?>) tabs.getTabs().get(0).getContent();
                assertFalse(checkTable.getItems().isEmpty());
                assertTrue(checkTable.getItems().stream().map(OpeningConversionService.Check.class::cast)
                        .allMatch(row -> OpeningBalancesReview.checkArea(row) == area));
                assertEquals(TableView.UNCONSTRAINED_RESIZE_POLICY, checkTable.getColumnResizePolicy());
                if (area == Area.BANK)
                {
                    tabs.getSelectionModel().select(1);
                    tabs.applyCss();
                    tabs.layout();
                    var banks = (TableView<?>) tabs.lookup("#openingBalancesBankRows");
                    assertEquals(1, banks.getItems().size());
                    var bank = (OpeningConversionService.BankOpening) banks.getItems().get(0);
                    assertEquals("Operating", bank.bankAccountName());
                    var openSource = (Button) tabs.lookup("#openingBalancesBankRowsOpenSource");
                    assertTrue(openSource.isDisabled());
                    banks.getSelectionModel().selectFirst();
                    assertFalse(openSource.isDisabled());
                    var request = new java.util.concurrent.atomic.AtomicReference<String>();
                    DrillThroughCoordinator.configureOpener(destination ->
                    {
                        assertEquals(AppPanelId.BANKING, destination);
                        request.set(DrillThroughCoordinator.consumeContext(destination));
                    });
                    try
                    {
                        openSource.fire();
                        assertEquals("banking:review-account=" + bank.bankAccountId(), request.get());
                    }
                    finally
                    {
                        DrillThroughCoordinator.configureOpener(null);
                    }
                }
                return null;
            });
        }
        assertEquals(0L, auditCount());
    }

    @Test
    void aBlockedReviewMustBePreviewedAgainAfterTheCutoverChanges() throws Exception
    {
        var destination = new java.util.concurrent.atomic.AtomicReference<AppPanelId>();
        var recordContext = new java.util.concurrent.atomic.AtomicReference<String>();
        OpeningBalancesReview review = FxTestSupport.onFx(() -> view(Area.SETUP, (panel, context) ->
        {
            destination.set(panel);
            recordContext.set(context);
        }, CUTOFF.minusDays(31)));
        await(review);
        long configuredBankId;
        try (var em = jpa.em())
        {
            configuredBankId = em.createQuery("select b.id from CompanyBankAccount b", Long.class).getSingleResult();
        }
        FxTestSupport.onFx(() ->
        {
            assertFalse(button(review, "openingBalancesSignOff").isVisible());
            @SuppressWarnings("unchecked")
            var checks = (TableView<OpeningConversionService.Check>) review.root().lookup("#openingBalancesChecks");
            var blocker = checks.getItems().stream()
                    .filter(check -> check.remedy() == OpeningConversionService.Remedy.BANKS && check.blocking())
                    .findFirst().orElseThrow();
            checks.getSelectionModel().select(blocker);
            button(review, "openingBalancesReviewSelected").fire();
            assertEquals(AppPanelId.BANKING, destination.get());
            assertEquals("banking:review-account=" + configuredBankId, recordContext.get());
            ((DatePicker) review.root().lookup("#openingBalancesCutover")).setValue(CUTOFF);
            assertFalse(button(review, "openingBalancesSignOff").isVisible());
            button(review, "openingBalancesPreview").fire();
            return null;
        });
        await(review);
        assertTrue(FxTestSupport.onFx(() -> button(review, "openingBalancesSignOff").isVisible()));
        assertEquals(0L, auditCount());
    }

    private OpeningBalancesReview view(Area area, java.util.function.BiConsumer<AppPanelId, String> owner, LocalDate cutoff)
    {
        var review = new OpeningBalancesReview(area, owner, () -> service);
        stage.setScene(new Scene((VBox) review.root(), 900, 700));
        stage.show();
        review.enter(cutoff);
        review.preview();
        return review;
    }

    private static void await(OpeningBalancesReview review) throws Exception
    {
        FxTestSupport.onFx(review::completion).get(30, TimeUnit.SECONDS);
    }

    private static Button button(OpeningBalancesReview review, String id)
    {
        return (Button) review.root().lookup("#" + id);
    }

    private void seed()
    {
        try (EntityManager em = jpa.em())
        {
            em.getTransaction().begin();
            Company company = em.createQuery(
                    "from Company c where c.code = 'DEFAULT'", Company.class).getSingleResult();
            ChartOfAccounts chart = new ChartOfAccounts();
            chart.setCompany(company);
            chart.setName("Opening UI chart");
            chart.setVersion("1");
            chart.setStatus(ChartStatus.ACTIVE);
            em.persist(chart);
            company.setActiveChartOfAccounts(chart);
            Account bank = account(em, chart, "1000", AccountType.ASSET, NormalBalance.DEBIT, "100");
            bank.setAccountFunction(AccountFunction.BANK);
            account(em, chart, "3000", AccountType.EQUITY, NormalBalance.CREDIT, "100");
            CompanyBankAccount configured = new CompanyBankAccount();
            configured.setCompany(company);
            configured.setAccount(bank);
            configured.setName("Operating");
            configured.setOpeningDate(CUTOFF.minusDays(30));
            configured.setOpeningBalance(new BigDecimal("100"));
            em.persist(configured);
            em.getTransaction().commit();
        }
    }

    private static Account account(EntityManager em, ChartOfAccounts chart, String code,
            AccountType type, NormalBalance normal, String opening)
    {
        Account account = new Account();
        account.setChart(chart);
        account.setCode(code);
        account.setName(code);
        account.setAccountType(type);
        account.setNormalBalance(normal);
        account.setOpeningBalance(new BigDecimal(opening));
        account.setPosting(true);
        account.setActive(true);
        em.persist(account);
        return account;
    }

    private long auditCount()
    {
        try (EntityManager em = jpa.em())
        {
            return em.createQuery("select count(e) from AuditEvent e where e.actionType = 'OPENING_CONVERSION_ACCEPTED'", Long.class)
                    .getSingleResult();
        }
    }
}
