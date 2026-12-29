package org.nonprofitbookkeeping.ui;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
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
import org.nonprofitbookkeeping.service.ChartCommand;
import org.nonprofitbookkeeping.service.CompanyAdminService;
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
            String adminPassword = "Sample-admin-password";
            var security = new SecurityAdminService(jpa);
            security.setPassword(admin, "DEFAULT", manager, testPassword.toCharArray());
            security.setPassword(admin, "DEFAULT", admin, adminPassword.toCharArray());
            FxTestSupport.onFx(() ->
            {
                var loginSession = new UiSessionState();
                var setupSession = new AtomicReference<AuthenticatedUserSession>();
                var managementSession = new AtomicReference<AuthenticatedUserSession>();
                var controller = new CompanySessionController(loginSession,
                        new FileAppStateStore(directory.resolve("login-state.json")),
                        () -> new CompanyAdminService(jpa), () -> authentication);
                var login = new AuthenticationPane(loginSession, () -> authentication, controller,
                        () -> {}, setupSession::set, managementSession::set);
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
                loginSession.clearAuthenticatedUser();
                var manage = (Button) root.lookup("#authenticationManageCompaniesButton");
                assertTrue(manage.isDisabled());
                selectLoginAccount(root, "ADMIN");
                assertFalse(manage.isDisabled());
                password.setText("Incorrect admin password");
                manage.fire();
                assertNull(managementSession.get());
                assertFalse(loginSession.isAuthenticated());
                password.setText(adminPassword);
                manage.fire();
                assertTrue(managementSession.get().effectiveRoles().contains(ReservedSecurityRole.ADMIN));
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
                var bankWorkspace = host.activeRoot().getScene().getRoot();
                bankWorkspace.applyCss();
                bankWorkspace.layout();
                var bankChecks = (javafx.scene.control.TableView<?>) host.activeRoot().lookup("#openingBalancesChecks");
                assertTrue(CompanyTableStateBinder.isCompanyStateOwned(bankChecks));
                assertEquals(date, ((DatePicker) host.activeRoot().lookup("#openingBalancesCutover")).getValue());
                assertTrue(host.activeCommandCapabilities().isEmpty());
                return null;
            });
            awaitPreviousPreview(host);
            FxTestSupport.onFx(() ->
            {
                var body = host.activeRoot().getScene().getRoot();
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
    void companyLifecycleCreatesEditsAndDeletesTheSameCompanyThroughTheDesktop() throws Exception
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
                    ((TextField) root.lookup("#companySetupCode")).setText("DEFAULT");
                    ((TextField) root.lookup("#companySetupName")).setText("Wizard company");
                    next.fire();
                    ((Button) root.lookup("#companySetupNext")).fire();
                    assertTrue(root.lookup("#companySetupStatus").getPseudoClassStates()
                            .contains(WorkspaceTextContrastEnforcer.ERROR_TEXT));
                    ((javafx.scene.control.Hyperlink) root.lookup("#companySetupRepairProfile")).fire();
                    assertEquals("Wizard company", ((TextField) root.lookup("#companySetupName")).getText());
                    ((TextField) root.lookup("#companySetupCode")).setText("WIZARD");
                    next.fire();
                    assertTrue(controller.listCompanies().stream().noneMatch(company -> company.code().equals("WIZARD")));
                    var finish = (Button) root.lookup("#companySetupNext");
                    assertFalse(finish.isDisabled());
                    finish.fire();
                    assertEquals("Saved WIZARD.", ((Label) root.lookup("#companySetupStatus")).getText());
                    var created = controller.listCompanies().stream()
                            .filter(company -> company.code().equals("WIZARD")).findFirst().orElseThrow();
                    assertEquals("Wizard company", created.displayName());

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
                        var destination = host.activeRoot().getScene().getRoot();
                        if (index > 0)
                        {
                            var importButton = (Button) destination.lookup("#setupImportJson");
                            assertEquals("Import SCLX…", importButton.getText());
                            assertEquals("Export SCLX…", ((Button) destination.lookup("#setupExportJson")).getText());
                            var section = destinations.get(index);
                            assertEquals(section == AppPanelId.ACTIVITIES, hasResizableHeader(importButton));
                            if (section == AppPanelId.FUNDS) assertSame(destination.lookup("#fundsActions"), importButton.getParent());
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
                    assertFalse(host.activeRoot().lookup("#returnToWizard").isVisible());
                    root.workspaceWindow().openPanel(AppPanelId.OPENING_CONVERSION);
                    host.applyCss();
                    host.layout();
                    assertNotNull(host.activeRoot().lookup("#companyOpeningBalanceReview"));
                    assertNull(host.activeRoot().lookup("#companySetupMode"));
                    editAndDeleteCompany(root, host, session, created);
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

    private static void editAndDeleteCompany(AuthenticatedWorkspaceRoot root, PanelHost host, UiSessionState session, CompanyView created)
    {
        var companies = UiServiceRegistry.companyAdmin();
        UiServiceRegistry.chartAdmin().save(new ChartCommand(null, "Wizard chart", "1", false, null));
        var administration = (TabPane) host.activeRoot().lookup("#administrationTabs");
        var companyTab = administration.getTabs().stream()
                .filter(tab -> tab.getText().equals("Company Admin")).findFirst().orElseThrow();
        administration.getSelectionModel().select(companyTab);
        host.applyCss();
        host.layout();
        assertNull(companyTab.getContent().lookup("#companyManagementTable"));
        assertNull(companyTab.getContent().lookup("#companyManagementDelete"));
        var displayName = (TextField) companyTab.getContent().lookup("#companyAdminDisplayName");
        var ein = (TextField) companyTab.getContent().lookup("#companyAdminEin");
        ein.setText("12-3456789");
        displayName.setText("Renamed wizard company");
        ((Button) companyTab.getContent().lookup("#companyAdminSave")).fire();
        var edited = companies.findCompany(created.code()).orElseThrow();
        assertEquals(created.id(), edited.id());
        assertEquals("Renamed wizard company", edited.displayName());
        assertEquals("12-3456789", edited.ein());

        root.logout();
        root.applyCss();
        selectLoginAccount(root, "MANAGER");
        var manage = (Button) root.lookup("#authenticationManageCompaniesButton");
        assertTrue(manage.isDisabled(), "Manager can create companies through Setup");
        manage.fire();
        assertFalse(session.isAuthenticated());
        selectLoginAccount(root, "ADMIN");
        assertFalse(manage.isDisabled());
        manage.fire();
        root.applyCss();
        root.layout();
        assertNull(root.lookup("#productionPanelHost"));
        assertEquals("companyManagement", root.getCenter().getId());
        assertFalse(root.executeCommand(AppCommand.SAVE_ACTIVE).handled());

        @SuppressWarnings("unchecked")
        var table = (TableView<CompanyView>) root.lookup("#companyManagementTable");
        var change = (Button) root.lookup("#companyManagementChangeActive");
        var delete = (Button) root.lookup("#companyManagementDelete");
        var status = (Label) root.lookup("#companyManagementStatus");
        assertTrue(table.getItems().contains(edited));
        table.getSelectionModel().select(edited);
        assertTrue(change.isDisabled());
        assertTrue(delete.isDisabled());
        assertTrue(status.getText().contains("Return to sign-in and choose another active company"));
        ((Button) root.lookup("#authenticationLogoutButton")).fire();
        root.applyCss();
        assertFalse(session.isAuthenticated());
        assertNull(root.lookup("#companyManagementTable"));
        @SuppressWarnings("unchecked")
        var companySelector = (ComboBox<CompanyView>) root.lookup("#authenticationCompanySelector");
        companySelector.setValue(companySelector.getItems().stream().filter(item -> item.code().equals("DEFAULT"))
                .findFirst().orElseThrow());
        assertEquals("DEFAULT", session.multiCompany().activeCompanyCode());
        selectLoginAccount(root, "ADMIN");
        ((Button) root.lookup("#authenticationManageCompaniesButton")).fire();
        root.applyCss();
        root.layout();
        @SuppressWarnings("unchecked")
        var reopened = (TableView<CompanyView>) root.lookup("#companyManagementTable");
        assertTrue(reopened.getItems().contains(edited));
        reopened.getSelectionModel().select(edited);
        var reopenedChange = (Button) root.lookup("#companyManagementChangeActive");
        var reopenedStatus = (Label) root.lookup("#companyManagementStatus");
        var reopenedDelete = (Button) root.lookup("#companyManagementDelete");
        reopenedDelete.fire();
        assertTrue(reopenedStatus.getText().contains("Choose Deactivate Company"));
        reopenedChange.fire();
        assertEquals("Deactivated WIZARD.", reopenedStatus.getText());
        assertFalse(reopened.getSelectionModel().getSelectedItem().active());
        assertFalse(companies.findCompany(created.code()).orElseThrow().active());
        assertFalse(session.multiCompany().recentCompanyCodes().contains(created.code()));
        reopenedChange.fire();
        assertEquals("Reactivated WIZARD.", reopenedStatus.getText());
        assertTrue(reopened.getSelectionModel().getSelectedItem().active());
        reopenedChange.fire();
        assertFalse(reopened.getSelectionModel().getSelectedItem().active());
        var cancellationReview = chooseDeleteConfirmation("Cancel");
        reopenedDelete.fire();
        assertTrue(cancellationReview.get().contains("Charts of accounts: 1"));
        assertEquals(created.id(), companies.findCompany(created.code()).orElseThrow().id());
        assertEquals("Deletion cancelled for WIZARD.", reopenedStatus.getText());
        chooseDeleteConfirmation("Delete Company");
        reopenedDelete.fire();
        assertTrue(companies.findCompany(created.code()).isEmpty());
        assertTrue(reopened.getItems().stream().noneMatch(row -> row.id().equals(created.id())));
        assertEquals("Deleted company WIZARD.", reopenedStatus.getText());
        ((Button) root.lookup("#authenticationLogoutButton")).fire();
        assertFalse(session.isAuthenticated());
        assertTrue(companySelector.getItems().stream().noneMatch(row -> row.id().equals(created.id())));
        assertEquals("DEFAULT", companySelector.getValue().code());
    }

    private static AtomicReference<String> chooseDeleteConfirmation(String text)
    {
        var contents = new AtomicReference<String>();
        Platform.runLater(() ->
        {
            for (Window window : List.copyOf(Window.getWindows()))
            {
                if (window.getScene() == null || !(window.getScene().getRoot() instanceof DialogPane dialog)) continue;
                for (var type : dialog.getButtonTypes())
                {
                    if (type.getText().equals(text))
                    {
                        contents.set(dialog.getContentText());
                        ((Button) dialog.lookupButton(type)).fire();
                    }
                }
            }
        });
        return contents;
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
                        org.nonprofitbookkeeping.interchange.sclx.SetupDataTransfer.Section.FUNDS, panel, frame, panel.root());
                frame.setTop(actions.root());
                return new SetupImportFixture(panel, frame, actions);
            });
            FxTestSupport.onFx(() -> {
                workspace.actions().preview(Path.of("doc/data-exchange/samples/payees.sclx"));
                return null;
            });
            awaitSetupImport(() -> {
                var recovery = workspace.actions().root().lookup("#setupImportChooseAnother");
                return recovery != null && recovery.isVisible() && !recovery.isDisabled();
            });
            FxTestSupport.onFx(() -> {
                assertTrue(workspace.actions().root().lookup("#setupImportStatus").getPseudoClassStates()
                        .contains(WorkspaceTextContrastEnforcer.ERROR_TEXT));
                assertFalse(workspace.actions().root().lookup("#setupImportCommit").isVisible());
                return null;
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
