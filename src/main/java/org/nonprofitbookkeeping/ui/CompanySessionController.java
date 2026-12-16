package org.nonprofitbookkeeping.ui;

import org.nonprofitbookkeeping.model.MultiCompanyState;
import org.nonprofitbookkeeping.service.AuthenticatedUserSession;
import org.nonprofitbookkeeping.service.AuthenticationService;
import org.nonprofitbookkeeping.service.CompanyAdminService;
import org.nonprofitbookkeeping.service.CompanyCommand;
import org.nonprofitbookkeeping.service.CompanyView;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/** Coordinates authoritative H2 company selection with authenticated company-role state. */
final class CompanySessionController
{
    @FunctionalInterface
    interface CompanyChangeGuard
    {
        boolean allow(String currentCompanyCode, String requestedCompanyCode);
    }

    record SelectionResult(boolean selected, String message, CompanyView company)
    {
    }

    private final UiSessionState sessionState;
    private final AppStateStore stateStore;
    private final Supplier<CompanyAdminService> serviceSupplier;
    private final Supplier<AuthenticationService> authenticationSupplier;
    private CompanyChangeGuard changeGuard = (current, requested) -> true;

    CompanySessionController(
            UiSessionState sessionState,
            AppStateStore stateStore,
            Supplier<CompanyAdminService> serviceSupplier)
    {
        this(sessionState, stateStore, serviceSupplier, UiServiceRegistry::authentication);
    }

    CompanySessionController(
            UiSessionState sessionState,
            AppStateStore stateStore,
            Supplier<CompanyAdminService> serviceSupplier,
            Supplier<AuthenticationService> authenticationSupplier)
    {
        this.sessionState = Objects.requireNonNull(sessionState, "sessionState");
        this.stateStore = Objects.requireNonNull(stateStore, "stateStore");
        this.serviceSupplier = Objects.requireNonNull(serviceSupplier, "serviceSupplier");
        this.authenticationSupplier = Objects.requireNonNull(authenticationSupplier, "authenticationSupplier");
    }

    void setChangeGuard(CompanyChangeGuard changeGuard)
    {
        this.changeGuard = Objects.requireNonNull(changeGuard, "changeGuard");
    }

    CompanyView restoreAuthoritativeSelection()
    {
        stateStore.loadMultiCompany().ifPresent(sessionState::setMultiCompany);
        CompanyView resolved = service().resolveActiveCompany(
                sessionState.multiCompany().activeCompanyCode());
        applySelectionState(resolved.code(), null);
        return resolved;
    }

    SelectionResult select(String companyCode)
    {
        try
        {
            CompanyView requested = service().requireActiveCompany(companyCode);
            AuthenticatedUserSession rebound = rebindIfAuthenticated(requested.code());
            String current = sessionState.multiCompany().activeCompanyCode();
            if (requested.code().equalsIgnoreCase(current))
            {
                applySelectionState(requested.code(), rebound);
                return new SelectionResult(true, "Company " + requested.code() + " is already active.", requested);
            }
            if (!changeGuard.allow(current, requested.code()))
            {
                return new SelectionResult(false, "Company change cancelled; unsaved edits remain open.", requested);
            }
            applySelectionState(requested.code(), rebound);
            return new SelectionResult(true, "Selected active company " + requested.code() + ".", requested);
        }
        catch (RuntimeException ex)
        {
            return new SelectionResult(false, UiErrors.safeMessage(ex), null);
        }
    }

    CompanyView save(CompanyCommand command)
    {
        CompanyView current = service().resolveActiveCompany(
                sessionState.multiCompany().activeCompanyCode());
        boolean editingCurrent = command.id() != null && Objects.equals(command.id(), current.id());
        CompanyView saved = service().save(command, current.code());
        if (editingCurrent)
        {
            AuthenticatedUserSession rebound = rebindIfAuthenticated(saved.code());
            applySelectionState(saved.code(), rebound);
        }
        return saved;
    }

    SelectionResult createAndSelect(CompanyCommand command)
    {
        try
        {
            if (command.id() != null)
            {
                throw new IllegalArgumentException("A new company command must not contain an ID.");
            }
            CompanyView saved = service().save(
                    command,
                    sessionState.multiCompany().activeCompanyCode());
            String current = sessionState.multiCompany().activeCompanyCode();
            if (!saved.code().equalsIgnoreCase(current) && !changeGuard.allow(current, saved.code()))
            {
                return new SelectionResult(
                        false,
                        "Created company " + saved.code()
                                + ", but selection was cancelled because unsaved edits remain open.",
                        saved);
            }
            AuthenticatedUserSession rebound = rebindIfAuthenticated(saved.code());
            applySelectionState(saved.code(), rebound);
            return new SelectionResult(true, "Created and selected company " + saved.code() + ".", saved);
        }
        catch (RuntimeException ex)
        {
            return new SelectionResult(false, UiErrors.safeMessage(ex), null);
        }
    }

    List<CompanyView> listCompanies()
    {
        return service().listCompanyViews();
    }

    CompanyView currentCompany()
    {
        return service().requireActiveCompany(sessionState.multiCompany().activeCompanyCode());
    }

    CompanyView setCompanyActive(CompanyView reviewed, boolean active)
    {
        CompanyView company = service().setCompanyActive(reviewed, active);
        applySelectionState(sessionState.multiCompany().activeCompanyCode(), null);
        return company;
    }

    CompanyAdminService.DeletionReview reviewDeletion(long id)
    {
        return service().reviewDeletion(id);
    }

    void delete(CompanyAdminService.DeletionReview reviewed)
    {
        service().deleteCompany(reviewed);
        var state = sessionState.multiCompany();
        var remaining = state.recentCompanyCodes().stream()
                .filter(code -> !reviewed.company().code().equalsIgnoreCase(code)).toList();
        sessionState.setMultiCompany(new MultiCompanyState(state.activeCompanyCode(), remaining));
    }

    List<CompanyView> listActiveCompanies()
    {
        return service().listActiveCompanyViews();
    }

    private CompanyAdminService service()
    {
        return serviceSupplier.get();
    }

    private AuthenticatedUserSession rebindIfAuthenticated(String companyCode)
    {
        return sessionState.authenticatedUser()
                .map(current -> authenticationSupplier.get().rebind(current, companyCode))
                .orElse(null);
    }

    private void applySelectionState(String selectedCode, AuthenticatedUserSession rebound)
    {
        List<String> activeCodes = service().listActiveCompanyViews().stream()
                .map(CompanyView::code)
                .toList();
        List<String> recents = new ArrayList<>();
        recents.add(selectedCode);
        for (String recent : sessionState.multiCompany().recentCompanyCodes())
        {
            if (recent == null || recent.equalsIgnoreCase(selectedCode))
            {
                continue;
            }
            activeCodes.stream()
                    .filter(code -> code.equalsIgnoreCase(recent))
                    .findFirst()
                    .filter(code -> !recents.contains(code))
                    .ifPresent(recents::add);
        }
        for (String activeCode : activeCodes)
        {
            if (!recents.contains(activeCode))
            {
                recents.add(activeCode);
            }
        }
        MultiCompanyState next = new MultiCompanyState(selectedCode, List.copyOf(recents));
        sessionState.selectAuthenticatedCompany(next, rebound);
        stateStore.saveMultiCompany(next);
    }
}
