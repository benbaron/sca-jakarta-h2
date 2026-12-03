package org.nonprofitbookkeeping.ui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nonprofitbookkeeping.model.MultiCompanyState;
import org.nonprofitbookkeeping.persistence.Jpa;
import org.nonprofitbookkeeping.service.CompanyAdminService;
import org.nonprofitbookkeeping.service.CompanyCommand;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class DatabaseCompanyRoundTripIntegrationTest
{
    @Test
    void companyObserversCanSavePreferencesAsReboundManager(@TempDir Path tempDir)
    {
        try (Jpa jpa = new Jpa(tempDir.resolve("manager-switch")))
        {
            var manager = new org.nonprofitbookkeeping.service.AuthenticationService(jpa);
            manager.initializeSecurityIfUnambiguous();
            long managerId = manager.loginAccounts("DEFAULT").stream()
                    .filter(row -> row.username().equals("MANAGER")).findFirst().orElseThrow().userId();
            var companies = new CompanyAdminService(jpa);
            companies.createCompany("NEW", "New company");
            var session = new UiSessionState();
            session.setAuthenticatedUser(manager.authenticate("DEFAULT", managerId, new char[0]));
            var controller = new CompanySessionController(session,
                    new FileAppStateStore(tempDir.resolve("ui.properties")), () -> companies, () -> manager);
            session.onMultiCompanyChanged(change ->
            {
                assertEquals(change.activeCompanyCode(), session.authenticatedUser().orElseThrow().companyCode());
                var guard = new org.nonprofitbookkeeping.service.AuthorizationGuard(jpa, session::authenticatedUser);
                guard.require(org.nonprofitbookkeeping.service.ApplicationPermission.UI_PREFERENCE_WRITE,
                        change.activeCompanyCode(), "save company UI state");
            });
            org.junit.jupiter.api.Assertions.assertTrue(controller.select("NEW").selected());
        }
    }

    @Test
    void recentCompanyStateNeverCreatesOrSelectsAFictionalCompany(@TempDir Path tempDir)
    {
        Path database = tempDir.resolve("company-round-trip");
        Path stateFile = tempDir.resolve("ui-state.properties");
        FileAppStateStore store = new FileAppStateStore(stateFile);

        try (Jpa jpa = new Jpa(database))
        {
            CompanyAdminService service = new CompanyAdminService(jpa);
            UiSessionState session = new UiSessionState();
            CompanySessionController controller = new CompanySessionController(session, store, () -> service);

            controller.createAndSelect(new CompanyCommand(
                    null, "COMPANY-A", "Company A", "Company A", null, null, true, 1, 1, "USD"));
            assertEquals("COMPANY-A", session.multiCompany().activeCompanyCode());
            assertEquals("COMPANY-A", store.loadMultiCompany().orElseThrow().activeCompanyCode());

            controller.setChangeGuard((current, requested) -> false);
            CompanySessionController.SelectionResult guardedCreate = controller.createAndSelect(new CompanyCommand(
                    null, "COMPANY-B", "Company B", "Company B", null, null, true, 1, 1, "USD"));
            assertFalse(guardedCreate.selected());
            assertEquals("COMPANY-A", session.multiCompany().activeCompanyCode());
            assertEquals("COMPANY-B", service.requireActiveCompany("COMPANY-B").code());
        }

        store.saveMultiCompany(new MultiCompanyState(
                "FICTIONAL",
                List.of("FICTIONAL", "COMPANY-A", "ALSO-FICTIONAL")));

        try (Jpa jpa = new Jpa(database))
        {
            CompanyAdminService service = new CompanyAdminService(jpa);
            UiSessionState restartedSession = new UiSessionState();
            CompanySessionController restarted = new CompanySessionController(
                    restartedSession,
                    store,
                    () -> service);

            restarted.restoreAuthoritativeSelection();

            String selected = restartedSession.multiCompany().activeCompanyCode();
            service.requireActiveCompany(selected);
            assertFalse(restartedSession.multiCompany().recentCompanyCodes().contains("FICTIONAL"));
            assertFalse(restartedSession.multiCompany().recentCompanyCodes().contains("ALSO-FICTIONAL"));
        }
    }
}
