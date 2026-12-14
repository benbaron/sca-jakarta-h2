package org.nonprofitbookkeeping.ui;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.nonprofitbookkeeping.model.ChartOfAccounts;
import org.nonprofitbookkeeping.model.ChartStatus;
import org.nonprofitbookkeeping.model.Company;
import org.nonprofitbookkeeping.model.DatabaseSelectionState;
import org.nonprofitbookkeeping.model.MultiCompanyState;
import org.nonprofitbookkeeping.persistence.Jpa;
import org.nonprofitbookkeeping.service.AuthenticatedUserSession;
import org.nonprofitbookkeeping.service.AuthenticationService;
import org.nonprofitbookkeeping.service.CompanyView;
import org.nonprofitbookkeeping.service.LoginAccountView;
import org.nonprofitbookkeeping.service.ReservedSecurityRole;
import org.nonprofitbookkeeping.service.SecurityAdminService;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@ResourceLock("ui-service-registry")
class CompanySetupWizardTest
{
    @TempDir Path directory;

    @Test
    void freshDatabaseLoginIdentifiesDefaultCompanyAndSetupAccounts()
    {
        FxTestSupport.initToolkitOrSkip();
        try (Jpa jpa = new Jpa(directory.resolve("fresh-login")))
        {
            var authentication = new AuthenticationService(jpa);
            authentication.initializeSecurityIfUnambiguous();
            var accounts = authentication.loginAccounts("DEFAULT");
            long admin = accounts.stream().filter(item -> "ADMIN".equals(item.username())).findFirst().orElseThrow().userId();
            long manager = accounts.stream().filter(item -> "MANAGER".equals(item.username())).findFirst().orElseThrow().userId();
            String testPassword = "Sample-setup-password";
            new SecurityAdminService(jpa).setPassword(admin, "DEFAULT", manager, testPassword.toCharArray());
            FxTestSupport.onFx(() ->
            {
                var loginSession = new UiSessionState();
                var setupSession = new AtomicReference<AuthenticatedUserSession>();
                var login = new AuthenticationPane(loginSession, () -> authentication, () -> {}, setupSession::set);
                var root = login.root();
                var help = (Label) root.lookup("#authenticationCompanySetupHelp");
                assertTrue(help.getText().contains("(ADMIN, MANAGER)"), help::getText);
                assertTrue(help.getText().contains("select Company Setup"));
                assertEquals("Sign in to Default Company (DEFAULT).",
                        ((Label) root.lookup("#authenticationCompanyMessage")).getText());
                var setup = (Button) root.lookup("#authenticationCompanySetupButton");
                selectLoginAccount(root, "ACCOUNTANT");
                assertTrue(setup.isDisabled());
                setup.fire();
                assertNull(setupSession.get());
                selectLoginAccount(root, "MANAGER");
                assertFalse(setup.isDisabled());
                var password = (TextField) root.lookup("#authenticationPassword");
                password.setText("Incorrect sample password");
                setup.fire();
                assertNull(setupSession.get());
                assertFalse(loginSession.isAuthenticated());
                assertEquals("", password.getText());
                password.setText(testPassword);
                setup.fire();
                assertEquals("DEFAULT", setupSession.get().companyCode());
                assertTrue(setupSession.get().effectiveRoles().contains(ReservedSecurityRole.MANAGER));
                assertFalse(loginSession.isAuthenticated());
                password.setText(testPassword);
                ((Button) root.lookup("#authenticationLoginButton")).fire();
                var signedIn = loginSession.authenticatedUser().orElseThrow();
                assertEquals("DEFAULT", signedIn.companyCode());
                assertTrue(signedIn.effectiveRoles().contains(ReservedSecurityRole.MANAGER));
                return null;
            });
        }
    }

    @Test
    void existingCompanyReviewOpensBankChecksAtCutoverAndReturnsToRefreshedReview() throws Exception
    {
        FxTestSupport.initToolkitOrSkip();
        var session = MainWindow.sharedSessionState();
        var oldDatabase = session.databaseSelection();
        var oldCompany = session.multiCompany();
        var oldUser = session.authenticatedUser();
        Path database = directory.resolve("opening-setup");
        try (Jpa jpa = new Jpa(database); var em = jpa.em())
        {
            em.getTransaction().begin();
            var company = em.createQuery("from Company where code = 'DEFAULT'", Company.class).getSingleResult();
            var chart = new ChartOfAccounts();
            chart.setCompany(company);
            chart.setName("Opening balances");
            chart.setVersion("1");
            chart.setStatus(ChartStatus.ACTIVE);
            em.persist(chart);
            company.setActiveChartOfAccounts(chart);
            em.getTransaction().commit();
        }
        UiServiceRegistry.reconnectToDatabase(database);
        Stage stage = FxTestSupport.onFx(() ->
        {
            Platform.setImplicitExit(false);
            session.setDatabaseSelection(new DatabaseSelectionState(database.toString(), List.of(database.toString())));
            session.setMultiCompany(new MultiCompanyState("DEFAULT", List.of("DEFAULT")));
            session.setAuthenticatedUser(UiPermissionTestSessions.manager());
            var host = new PanelHost();
            DrillThroughCoordinator.configureOpener(host::show);
            Stage window = new Stage();
            window.setScene(new Scene(host, 1000, 740));
            window.show();
            host.show(AppPanelId.OPENING_CONVERSION);
            return window;
        });
        var host = (PanelHost) stage.getScene().getRoot();
        var date = LocalDate.of(2026, 1, 31);
        try
        {
            FxTestSupport.onFx(() ->
            {
                host.applyCss();
                host.layout();
                assertNull(host.activeRoot().lookup("#companySetupMode"));
                var wizardChecks = (javafx.scene.control.TableView<?>) host.activeRoot().lookup("#openingBalancesChecks");
                assertTrue(CompanyTableStateBinder.isCompanyStateOwned(wizardChecks));
                ((DatePicker) host.activeRoot().lookup("#openingBalancesCutover")).setValue(date);
                ((Button) host.activeRoot().lookup("#openingBalancesOpenBANK")).fire();
                host.applyCss();
                host.layout();
                assertEquals(AppPanelId.BANKING, host.activePanelId());
                assertEquals("workspaceOpeningBalanceChecks", host.activeRoot().getId());
                var bankChecks = (javafx.scene.control.TableView<?>) host.activeRoot().lookup("#openingBalancesChecks");
                assertTrue(CompanyTableStateBinder.isCompanyStateOwned(bankChecks));
                assertEquals(date, ((DatePicker) host.activeRoot().lookup("#openingBalancesCutover")).getValue());
                assertTrue(host.activeCommandCapabilities().isEmpty());
                return null;
            });
            awaitPreviousPreview(host);
            FxTestSupport.onFx(() ->
            {
                var body = host.getSelectionModel().getSelectedItem().getContent();
                var toggle = (Button) body.lookup("#openingBalanceChecksToggle");
                assertEquals("Back to Banking", toggle.getText());
                toggle.fire();
                assertTrue(host.activeRoot() instanceof javafx.scene.layout.BorderPane);
                var back = (Button) body.lookup("#returnToWizard");
                assertTrue(back.isVisible());
                back.fire();
                assertEquals(AppPanelId.SETTINGS, host.activePanelId());
                assertEquals(date, ((DatePicker) host.activeRoot().lookup("#openingBalancesCutover")).getValue());
                return null;
            });
            awaitPreviousPreview(host);
            FxTestSupport.onFx(() ->
            {
                var root = host.activeRoot();
                var status = (Label) root.lookup("#openingBalancesStatus");
                var checks = (javafx.scene.control.TableView<?>) root.lookup("#openingBalancesChecks");
                assertFalse(checks.getItems().isEmpty(), status::getText);
                assertTrue(checks.getItems().stream()
                        .map(org.nonprofitbookkeeping.service.OpeningConversionService.Check.class::cast)
                        .anyMatch(check -> check.area().equals("Opening trial balance")));
                return null;
            });
        }
        finally
        {
            FxTestSupport.onFx(() ->
            {
                stage.close();
                DrillThroughCoordinator.configureOpener(null);
                session.setDatabaseSelection(oldDatabase);
                session.setMultiCompany(oldCompany);
                oldUser.ifPresentOrElse(session::setAuthenticatedUser, session::clearAuthenticatedUser);
                return null;
            });
            UiServiceRegistry.reconnectToDatabase(Path.of(oldDatabase.activeDatabasePath()));
        }
    }

    private static void awaitPreviousPreview(PanelHost host) throws InterruptedException
    {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (FxTestSupport.onFx(() -> host.activeRoot().lookup("#openingBalancesPreview").isDisabled()))
        {
            if (System.nanoTime() > deadline) fail("Opening balance preview did not finish");
            Thread.sleep(25);
        }
    }

    @Test
    void signInWizardReviewsBeforeSavingAndEachEditorReturnsToTheSameSetup() throws Exception
    {
        FxTestSupport.initToolkitOrSkip();
        var session = MainWindow.sharedSessionState();
        var oldDatabase = session.databaseSelection();
        var oldCompany = session.multiCompany();
        var oldUser = session.authenticatedUser();
        Path database = directory.resolve("setup");
        try (Jpa ignored = new Jpa(database))
        {
            UiServiceRegistry.reconnectToDatabase(database);
            var store = new FileAppStateStore(directory.resolve("state.json"));
            store.saveDatabaseSelection(new DatabaseSelectionState(database.toString(), List.of(database.toString())));
            store.saveMultiCompany(new MultiCompanyState("DEFAULT", List.of("DEFAULT")));
            FxTestSupport.onFx(() ->
            {
                Platform.setImplicitExit(false);
                session.clearAuthenticatedUser();
                var root = new AuthenticatedWorkspaceRoot(store, UiServiceRegistry::prepareDatabaseConnection);
                var controller = root.workspaceWindow().companySessionController();
                var stage = new Stage();
                try
                {
                    stage.setScene(new Scene(root, 820, 530));
                    stage.show();
                    selectLoginAccount(root, "MANAGER");
                    ((Button) root.lookup("#authenticationCompanySetupButton")).fire();
                    root.applyCss();
                    assertEquals("companySetupWizard", root.getCenter().getId());
                    assertNull(root.lookup("#productionPanelHost"));
                    assertEquals("MANAGER", session.authenticatedUser().orElseThrow().username());

                    ((Button) root.lookup("#companySetupCancel")).fire();
                    assertFalse(session.isAuthenticated());
                    assertNotNull(root.lookup("#authenticationCompanySetupButton"));
                    selectLoginAccount(root, "MANAGER");
                    ((Button) root.lookup("#authenticationCompanySetupButton")).fire();
                    root.applyCss();

                    var modes = (ComboBox<?>) root.lookup("#companySetupMode");
                    assertEquals(List.of("Create from scratch", "Clone an existing company"), modes.getItems());
                    var next = (Button) root.lookup("#companySetupNext");
                    assertFalse(root.lookup("#companySetupPermissionMessage").isVisible());
                    modes.getSelectionModel().select(1);
                    assertFalse(next.isDisabled());
                    next.fire();
                    assertTrue(((Label) root.lookup("#companySetupStatus")).getText().contains("Select a source"));
                    assertFalse(((ComboBox<?>) root.lookup("#companySetupSource")).getItems().isEmpty());

                    modes.getSelectionModel().selectFirst();
                    assertFalse(next.isDisabled());
                    next.fire();
                    ((TextField) root.lookup("#companySetupCode")).setText("WIZARD");
                    ((TextField) root.lookup("#companySetupName")).setText("Wizard company");
                    next.fire();
                    assertTrue(controller.listCompanies().stream().noneMatch(company -> company.code().equals("WIZARD")));
                    var finish = (Button) root.lookup("#companySetupNext");
                    assertFalse(finish.isDisabled());
                    finish.fire();
                    assertEquals("Saved WIZARD.", ((Label) root.lookup("#companySetupStatus")).getText());
                    assertTrue(controller.listCompanies().stream().anyMatch(company -> company.code().equals("WIZARD")));

                    var wizard = root.getCenter();
                    ((Button) wizard.lookup("#companySetupSelectCompany")).fire();
                    assertEquals("WIZARD", session.multiCompany().activeCompanyCode());
                    assertSame(wizard, root.getCenter());
                    var destinations = List.of(AppPanelId.CHART_OF_ACCOUNTS, AppPanelId.FUNDS,
                            AppPanelId.COUNTERPARTIES, AppPanelId.MERCHANTS, AppPanelId.BANKING,
                            AppPanelId.ACTIVITIES, AppPanelId.BUDGET_CATEGORIES);
                    assertFalse(wizard.lookup("#companySetupBack").isVisible());
                    for (int index = 0; index < destinations.size(); index++)
                    {
                        ((Button) wizard.lookup("#companySetupOpenDestination")).fire();
                        assertSame(root.workspaceWindow(), root.getCenter());
                        root.applyCss();
                        root.layout();
                        var host = (PanelHost) root.lookup("#productionPanelHost");
                        assertEquals(destinations.get(index), host.activePanelId());
                        host.applyCss();
                        host.layout();
                        var destination = host.getSelectionModel().getSelectedItem().getContent();
                        if (index > 0)
                        {
                            var importButton = (Button) destination.lookup("#setupImportJson");
                            assertEquals("Import SCLX…", importButton.getText());
                            assertEquals("Export SCLX…", ((Button) destination.lookup("#setupExportJson")).getText());
                            assertEquals(destinations.get(index) != AppPanelId.BANKING, hasResizableHeader(importButton));
                        }
                        var returnButton = (Button) destination.lookup("#returnToWizard");
                        assertTrue(returnButton.isVisible());
                        returnButton.fire();
                        assertSame(wizard, root.getCenter());
                        root.applyCss();
                        assertTrue(wizard.lookup("#companySetupOpenDestination").isVisible());
                        ((Button) wizard.lookup("#companySetupNext")).fire();
                    }
                    assertFalse(wizard.lookup("#companySetupNext").isVisible());
                    assertNotNull(wizard.lookup("#companyOpeningBalanceReview"));
                    ((Button) wizard.lookup("#companySetupFinish")).fire();
                    assertSame(root.workspaceWindow(), root.getCenter());
                    root.applyCss();
                    root.layout();
                    var host = (PanelHost) root.lookup("#productionPanelHost");
                    assertEquals(AppPanelId.DASHBOARD, host.activePanelId());
                    host.show(AppPanelId.FUNDS);
                    assertFalse(host.getSelectionModel().getSelectedItem().getContent().lookup("#returnToWizard").isVisible());
                    root.workspaceWindow().openPanel(AppPanelId.OPENING_CONVERSION);
                    host.applyCss();
                    host.layout();
                    assertNotNull(host.activeRoot().lookup("#companyOpeningBalanceReview"));
                    assertNull(host.activeRoot().lookup("#companySetupMode"));
                    verifyDeleteCompanyAction(host, session);
                    return null;
                }
                finally
                {
                    DrillThroughCoordinator.configureOpener(null);
                    stage.close();
                }
            });
        }
        finally
        {
            FxTestSupport.onFx(() ->
            {
                session.setDatabaseSelection(oldDatabase);
                session.setMultiCompany(oldCompany);
                oldUser.ifPresentOrElse(session::setAuthenticatedUser, session::clearAuthenticatedUser);
                return null;
            });
            UiServiceRegistry.reconnectToDatabase(Path.of(oldDatabase.activeDatabasePath()));
        }
    }

    private static void verifyDeleteCompanyAction(PanelHost host, UiSessionState session)
    {
        var companies = UiServiceRegistry.companyAdmin();
        CompanyView temporary = companies.createCompany("TEMPORARY", "Temporary company");
        var administration = (TabPane) host.activeRoot().lookup("#administrationTabs");
        var companyTab = administration.getTabs().stream()
                .filter(tab -> tab.getText().equals("Company Admin")).findFirst().orElseThrow();
        administration.getSelectionModel().select(companyTab);
        ((AppPanel) companyTab.getUserData()).onPanelShown();
        host.applyCss();
        host.layout();
        @SuppressWarnings("unchecked")
        var table = (TableView<CompanyView>) host.activeRoot().lookup("#companyAdminTable");
        assertTrue(table.getItems().contains(temporary));
        table.getSelectionModel().select(temporary);
        var delete = (Button) host.activeRoot().lookup("#companyAdminDelete");
        var feedback = (Label) host.activeRoot().lookup("#companyAdminDeleteFeedback");
        var active = (CheckBox) host.activeRoot().lookup("#companyAdminActive");
        var save = (Button) host.activeRoot().lookup("#companyAdminSave");
        var discard = (Button) host.activeRoot().lookup("#companyAdminDiscard");
        var companyStatus = (Label) host.activeRoot().lookup("#companyAdminStatus");
        assertTrue(delete.isDisabled(), "Manager can create but cannot delete companies");
        assertTrue(active.isDisabled(), "Manager cannot change another company’s active status");
        assertTrue(feedback.isVisible());
        assertTrue(feedback.getText().contains("ADMIN role"), feedback::getText);
        assertTrue(feedback.getPseudoClassStates().contains(WorkspaceTextContrastEnforcer.ERROR_TEXT));

        var auth = UiServiceRegistry.authentication();
        long adminId = auth.loginAccounts("WIZARD").stream().filter(account -> account.username().equals("ADMIN"))
                .findFirst().orElseThrow().userId();
        session.setAuthenticatedUser(auth.authenticate("WIZARD", adminId, new char[0]));
        assertFalse(delete.isDisabled());
        assertFalse(feedback.isVisible());
        assertFalse(active.isDisabled());

        var currentCompany = table.getItems().stream().filter(row -> row.code().equals("WIZARD"))
                .findFirst().orElseThrow();
        table.getSelectionModel().select(currentCompany);
        assertTrue(active.isDisabled(), "The workspace company is protected");
        delete.fire();
        assertTrue(feedback.isVisible());
        assertTrue(feedback.getText().startsWith("Cannot delete WIZARD."), feedback::getText);
        assertTrue(feedback.getText().contains("Select another active company"), feedback::getText);
        assertTrue(feedback.getPseudoClassStates().contains(WorkspaceTextContrastEnforcer.ERROR_TEXT));
        assertTrue(companies.findCompany("WIZARD").isPresent());

        table.getSelectionModel().select(temporary);
        assertFalse(feedback.isVisible());
        active.fire();
        assertTrue(delete.isDisabled(), "The pending Active edit prevents deletion review");
        discard.fire();
        assertTrue(active.isSelected(), "Discard restores the saved Active value");
        assertFalse(delete.isDisabled());

        active.fire();
        save.fire();
        assertEquals("Deactivated TEMPORARY.", companyStatus.getText());
        assertFalse(companies.findCompany("TEMPORARY").orElseThrow().active());
        assertFalse(table.getSelectionModel().getSelectedItem().active());
        assertFalse(session.multiCompany().recentCompanyCodes().contains("TEMPORARY"));
        active.fire();
        save.fire();
        assertEquals("Reactivated TEMPORARY.", companyStatus.getText());
        assertTrue(table.getSelectionModel().getSelectedItem().active());
        assertTrue(session.multiCompany().recentCompanyCodes().contains("TEMPORARY"));

        chooseDeleteConfirmation("Cancel");
        delete.fire();
        assertTrue(companies.findCompany("TEMPORARY").isPresent());
        assertEquals("Deletion cancelled for TEMPORARY.", feedback.getText());
        assertFalse(feedback.getPseudoClassStates().contains(WorkspaceTextContrastEnforcer.ERROR_TEXT));
        chooseDeleteConfirmation("Delete Company");
        delete.fire();
        assertTrue(companies.findCompany("TEMPORARY").isEmpty());
        assertFalse(table.getItems().contains(temporary));
        assertEquals("Deleted company TEMPORARY.", feedback.getText());
        assertFalse(feedback.getPseudoClassStates().contains(WorkspaceTextContrastEnforcer.ERROR_TEXT));
        assertEquals("WIZARD", session.multiCompany().activeCompanyCode());
    }

    private static void chooseDeleteConfirmation(String text)
    {
        Platform.runLater(() ->
        {
            for (Window window : List.copyOf(Window.getWindows()))
            {
                if (window.getScene() == null || !(window.getScene().getRoot() instanceof DialogPane dialog)) continue;
                for (var type : dialog.getButtonTypes())
                {
                    if (type.getText().equals(text)) ((Button) dialog.lookupButton(type)).fire();
                }
            }
        });
    }

    private static void selectLoginAccount(javafx.scene.Node root, String username)
    {
        var accounts = (ComboBox<?>) root.lookup("#authenticationAccountSelector");
        var selected = accounts.getItems().stream().map(LoginAccountView.class::cast)
                .filter(item -> username.equals(item.username())).findFirst().orElseThrow();
        accounts.getSelectionModel().select(accounts.getItems().indexOf(selected));
    }

    private static boolean hasResizableHeader(javafx.scene.Node node)
    {
        for (var parent = node.getParent(); parent != null; parent = parent.getParent())
        {
            if (parent instanceof javafx.scene.control.SplitPane split && ResizablePanelHeader.isHeaderSplit(split))
                return true;
        }
        return false;
    }

    @Test
    void workspaceImportReplacesEditorUntilCancelledOrCommitted() throws Exception
    {
        FxTestSupport.initToolkitOrSkip();
        var session = MainWindow.sharedSessionState();
        var oldDatabase = session.databaseSelection();
        var oldCompany = session.multiCompany();
        var oldUser = session.authenticatedUser();
        Path database = directory.resolve("setup-import");
        Path source = Path.of("doc/data-exchange/samples/funds.sclx");
        try (Jpa ignored = new Jpa(database))
        {
            UiServiceRegistry.reconnectToDatabase(database);
            var workspace = FxTestSupport.onFx(() -> {
                session.setDatabaseSelection(new DatabaseSelectionState(database.toString(), List.of(database.toString())));
                session.setMultiCompany(new MultiCompanyState("DEFAULT", List.of("DEFAULT")));
                session.setAuthenticatedUser(UiPermissionTestSessions.manager());
                AppPanel panel = new PanelFactory().create(AppPanelId.FUNDS);
                var frame = new BorderPane(panel.root());
                var actions = new SetupDataActions(new FlowPane(),
                        org.nonprofitbookkeeping.interchange.sclx.SetupDataTransfer.Section.FUNDS, panel, frame);
                frame.setTop(actions.root());
                return new SetupImportFixture(panel, frame, actions);
            });
            for (boolean commit : List.of(false, true))
            {
                FxTestSupport.onFx(() -> {
                    workspace.actions().preview(source);
                    assertNotSame(workspace.panel().root(), workspace.frame().getCenter());
                    assertSame(workspace.actions().visibleReview(), workspace.frame().getCenter());
                    return null;
                });
                Button apply = (Button) workspace.actions().root().lookup("#setupImportCommit");
                awaitSetupImport(() -> apply.isVisible() && !apply.isDisabled());
                FxTestSupport.onFx(() -> {
                    ((Button) workspace.actions().root().lookup(commit ? "#setupImportCommit" : "#setupImportCancel")).fire();
                    return null;
                });
                awaitSetupImport(() -> workspace.frame().getCenter() == workspace.panel().root());
                try (var em = ignored.em())
                {
                    assertEquals(commit ? 1L : 0L,
                            em.createQuery("select count(f) from Fund f where f.company.code = 'DEFAULT'", Long.class)
                                    .getSingleResult());
                }
            }
        }
        finally
        {
            FxTestSupport.onFx(() -> {
                session.setDatabaseSelection(oldDatabase);
                session.setMultiCompany(oldCompany);
                oldUser.ifPresentOrElse(session::setAuthenticatedUser, session::clearAuthenticatedUser);
                return null;
            });
            UiServiceRegistry.reconnectToDatabase(Path.of(oldDatabase.activeDatabasePath()));
        }
    }

    private record SetupImportFixture(AppPanel panel, BorderPane frame, SetupDataActions actions) {}

    private static void awaitSetupImport(java.util.function.BooleanSupplier condition) throws Exception
    {
        for (int attempt = 0; attempt < 100; attempt++)
        {
            if (FxTestSupport.onFx(condition::getAsBoolean)) return;
            Thread.sleep(100);
        }
        fail("The SCLX import view did not reach the expected state.");
    }
}
