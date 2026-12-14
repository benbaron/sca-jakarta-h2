package org.nonprofitbookkeeping.service;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.nonprofitbookkeeping.model.ChartOfAccounts;
import org.nonprofitbookkeeping.model.ChartStatus;
import org.nonprofitbookkeeping.model.Company;
import org.nonprofitbookkeeping.model.CompanyBankAccount;
import org.nonprofitbookkeeping.persistence.Jpa;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.MonthDay;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

@ApplicationScoped
public class CompanyAdminService
{
    private record CompanyDependency(String table, String label) { }

    private static final List<CompanyDependency> COMPANY_DEPENDENCIES = List.of(
            new CompanyDependency("txn", "Journal entries"),
            new CompanyDependency("bank_import_batch", "bank statement imports"),
            new CompanyDependency("bank_statement_line", "bank statement entries"),
            new CompanyDependency("bank_reconciliation_session", "bank reconciliations"),
            new CompanyDependency("accounting_period", "accounting periods"),
            new CompanyDependency("period_close_range", "period close ranges"),
            new CompanyDependency("period_close_event", "period close history"),
            new CompanyDependency("audit_event", "accounting audit history"),
            new CompanyDependency("interchange_identity", "interchange history"),
            new CompanyDependency("chart_of_accounts", "charts of accounts"),
            new CompanyDependency("fund", "funds"),
            new CompanyDependency("company_bank_account", "configured bank accounts"),
            new CompanyDependency("bank", "banks"),
            new CompanyDependency("bank_csv_mapping_profile", "bank CSV mapping profiles"),
            new CompanyDependency("budget_category", "budget categories"),
            new CompanyDependency("budget_plan", "budget plans"),
            new CompanyDependency("activity", "events or activities"),
            new CompanyDependency("counterparty", "payees or counterparties"),
            new CompanyDependency("merchant", "merchants"),
            new CompanyDependency("fixed_asset", "fixed assets"),
            new CompanyDependency("inventory_item", "inventory"),
            new CompanyDependency("property_custody_event", "property custody"),
            new CompanyDependency("nmr_policy_version", "NMR policies"));

    @Inject
    Jpa jpa;

    private AuthorizationGuard authorizationGuard;

    public CompanyAdminService() {}

    public CompanyAdminService(Jpa jpa)
    {
        this(jpa, null);
    }

    public CompanyAdminService(Jpa jpa, AuthorizationGuard authorizationGuard)
    {
        this.jpa = Objects.requireNonNull(jpa, "jpa");
        this.authorizationGuard = authorizationGuard;
    }

    public List<Company> listCompanies()
    {
        try (EntityManager em = jpa.em())
        {
            return em.createQuery("from Company c order by c.code", Company.class).getResultList();
        }
    }

    public List<CompanyView> listCompanyViews()
    {
        try (EntityManager em = jpa.em())
        {
            return em.createQuery("from Company c order by c.code", Company.class)
                    .getResultList()
                    .stream()
                    .map(CompanyAdminService::toView)
                    .toList();
        }
    }

    public List<CompanyView> listActiveCompanyViews()
    {
        try (EntityManager em = jpa.em())
        {
            return em.createQuery("from Company c where c.active = true order by c.code", Company.class)
                    .getResultList()
                    .stream()
                    .map(CompanyAdminService::toView)
                    .toList();
        }
    }

    public Optional<CompanyView> findCompany(String companyCode)
    {
        try (EntityManager em = jpa.em())
        {
            return findByCode(em, companyCode).map(CompanyAdminService::toView);
        }
    }

    public CompanyView requireActiveCompany(String companyCode)
    {
        CompanyView company = findCompany(companyCode)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Company does not exist in the active database: " + normalizeCode(companyCode)));
        if (!company.active())
        {
            throw new IllegalStateException("Company is inactive and cannot be selected: " + company.code());
        }
        return company;
    }

    public CompanyView resolveActiveCompany(String preferredCompanyCode)
    {
        if (preferredCompanyCode != null && !preferredCompanyCode.isBlank())
        {
            Optional<CompanyView> preferred = findCompany(preferredCompanyCode);
            if (preferred.isPresent() && preferred.get().active())
            {
                return preferred.get();
            }
        }
        return listActiveCompanyViews().stream()
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "The active database has no active company. Reactivate a company before continuing."));
    }

    public List<CompanyChartView> listCompanyCharts(long companyId)
    {
        try (EntityManager em = jpa.em())
        {
            Company company = em.find(Company.class, companyId);
            if (company == null)
            {
                throw new IllegalArgumentException("Company not found: ID " + companyId);
            }
            Long activeChartId = company.getActiveChartOfAccounts() == null
                    ? null
                    : company.getActiveChartOfAccounts().getId();
            return em.createQuery("""
                    from ChartOfAccounts c
                    where c.company = :company
                    order by c.name, c.version, c.id
                    """, ChartOfAccounts.class)
                    .setParameter("company", company)
                    .getResultList()
                    .stream()
                    .map(chart -> toChartView(chart, Objects.equals(chart.getId(), activeChartId)))
                    .toList();
        }
    }

    public CompanyChartView assignActiveChart(long companyId, long chartId)
    {
        ServiceAuthorization.require(
                authorizationGuard,
                ApplicationPermission.COMPANY_ADMIN,
                companyCodeForAuthorization(companyId),
                "assign active Chart of Accounts");
        try (EntityManager em = jpa.em())
        {
            em.getTransaction().begin();
            try
            {
                Company company = em.find(Company.class, companyId, LockModeType.PESSIMISTIC_WRITE);
                if (company == null)
                {
                    throw new IllegalArgumentException("Company not found: ID " + companyId);
                }
                if (!company.isActive())
                {
                    throw new IllegalStateException(
                            "Reactivate company " + company.getCode() + " before changing its active Chart of Accounts.");
                }

                ChartOfAccounts chart = em.find(ChartOfAccounts.class, chartId, LockModeType.PESSIMISTIC_WRITE);
                if (chart == null)
                {
                    throw new IllegalArgumentException("Chart of Accounts not found: ID " + chartId);
                }
                if (chart.getCompany() == null
                        || chart.getCompany().getId() == null
                        || !Objects.equals(chart.getCompany().getId(), company.getId()))
                {
                    throw new CompanyOwnershipException(
                            "Chart of Accounts ID " + chartId + " does not belong to company "
                                    + company.getCode() + ".");
                }
                if (chart.getStatus() == ChartStatus.RETIRED)
                {
                    throw new IllegalStateException(
                            "Retired Chart of Accounts " + chart.getName()
                                    + " cannot be selected. Create or select an ACTIVE/DRAFT chart instead.");
                }
                if (chart.getStatus() == ChartStatus.DRAFT)
                {
                    chart.setStatus(ChartStatus.ACTIVE);
                    chart.touchUpdatedAt();
                }

                company.setActiveChartOfAccounts(chart);
                company.touchUpdatedAt();
                em.flush();
                CompanyChartView result = toChartView(chart, true);
                em.getTransaction().commit();
                return result;
            }
            catch (RuntimeException ex)
            {
                if (em.getTransaction().isActive())
                {
                    em.getTransaction().rollback();
                }
                throw ex;
            }
        }
    }

    public List<CompanyBankAccount> listBankAccounts(String companyCode)
    {
        try (EntityManager em = jpa.em())
        {
            return em.createQuery("""
                    from CompanyBankAccount b
                    where b.company.code = :code
                    order by b.name
                    """, CompanyBankAccount.class)
                    .setParameter("code", requireText(companyCode, "Company code"))
                    .getResultList();
        }
    }

    public Company upsertCompany(String code, String displayName, String legalName, String branchType, String parentOrganization)
    {
        CompanyView existing = findCompany(code).orElse(null);
        CompanyView saved = save(new CompanyCommand(
                existing == null ? null : existing.id(),
                code,
                displayName,
                legalName,
                branchType,
                parentOrganization,
                existing == null ? null : existing.ein(),
                existing == null || existing.active(),
                existing == null ? 1 : existing.fiscalYearStartMonth(),
                existing == null ? 1 : existing.fiscalYearStartDay(),
                existing == null ? "USD" : existing.defaultCurrency()),
                null);
        try (EntityManager em = jpa.em())
        {
            return em.find(Company.class, saved.id());
        }
    }

    public CompanyView createCompany(String code, String displayName)
    {
        return save(new CompanyCommand(
                null,
                code,
                displayName,
                displayName,
                null,
                null,
                null,
                true,
                1,
                1,
                "USD"),
                null);
    }

    public record DeletionReview(CompanyView company, List<String> blockers)
    {
        public DeletionReview
        {
            blockers = List.copyOf(blockers);
        }
    }

    public DeletionReview reviewDeletion(long companyId)
    {
        AuthenticatedUserSession actor = requireCompanyDeletionPermission();
        try (EntityManager em = jpa.em())
        {
            Company target = requireDeletionTarget(em, companyId);
            return new DeletionReview(toView(target), deletionBlockers(em, target, actor.companyCode()));
        }
    }

    /** Permanently removes a reviewed, unused company and its administrative data in one transaction. */
    public void deleteCompany(CompanyView reviewed)
    {
        AuthenticatedUserSession actor = requireCompanyDeletionPermission();
        Objects.requireNonNull(reviewed, "reviewed company");
        try (EntityManager em = jpa.em())
        {
            em.getTransaction().begin();
            try
            {
                AccountingWriteGuard.lock(em);
                Company target = requireDeletionTarget(em, reviewed.id());
                if (!toView(target).equals(reviewed))
                {
                    throw new IllegalStateException("The company profile changed. Review it again before deleting.");
                }
                var blockers = deletionBlockers(em, target, actor.companyCode());
                if (!blockers.isEmpty()) throw new IllegalStateException(String.join(" ", blockers));

                for (String table : List.of("company_ui_preference", "company_ui_state"))
                {
                    em.createNativeQuery("delete from " + table + " where upper(company_code) = :code")
                            .setParameter("code", target.getCode().toUpperCase(Locale.ROOT)).executeUpdate();
                }
                for (String table : List.of("user_company_role", "company_tax_profile"))
                {
                    em.createNativeQuery("delete from " + table + " where company_id = :id")
                            .setParameter("id", target.getId()).executeUpdate();
                }
                SecurityRepository.event(em, actor.userId(), target.getId(), "COMPANY_DELETED", actor.username(),
                        "Deleted company " + target.getCode() + " (ID " + target.getId() + ").",
                        target.getDisplayName(), Instant.now());
                em.createNativeQuery("""
                        update security_event set deleted_company_id = company_id,
                            deleted_company_code = :code, company_id = null where company_id = :id
                        """).setParameter("code", target.getCode()).setParameter("id", target.getId()).executeUpdate();
                em.remove(target);
                em.getTransaction().commit();
            }
            catch (RuntimeException ex)
            {
                if (em.getTransaction().isActive()) em.getTransaction().rollback();
                throw ex;
            }
        }
    }

    /** Changes sign-in and workspace availability without saving profile fields. */
    public CompanyView setCompanyActive(CompanyView reviewed, boolean active)
    {
        Objects.requireNonNull(reviewed, "reviewed company");
        String operation = active ? "reactivate a company" : "deactivate a company";
        if (authorizationGuard == null)
        {
            throw new AuthorizationException(ApplicationPermission.COMPANY_LIFECYCLE,
                    "An authenticated Administrator is required to " + operation + ".");
        }
        AuthenticatedUserSession actor = authorizationGuard.require(ApplicationPermission.COMPANY_LIFECYCLE, operation);
        try (EntityManager em = jpa.em())
        {
            em.getTransaction().begin();
            try
            {
                AccountingWriteGuard.lock(em);
                if (findByCode(em, actor.companyCode()).filter(Company::isActive).isEmpty())
                {
                    throw new IllegalStateException("The workspace company is inactive. Sign in to an active company to continue.");
                }
                Company company = em.find(Company.class, reviewed.id(), LockModeType.PESSIMISTIC_WRITE);
                if (company == null)
                {
                    throw new IllegalArgumentException("Company no longer exists. Refresh the company list.");
                }
                enforceActiveLifecycle(em, company, active, actor.companyCode());
                CompanyView current = toView(company);
                if (current.active() != active)
                {
                    if (!current.equals(reviewed))
                    {
                        throw new IllegalStateException("The company profile changed. Refresh the list before changing Active.");
                    }
                    company.setActive(active);
                    company.touchUpdatedAt();
                    SecurityRepository.event(em, actor.userId(), company.getId(),
                            active ? "COMPANY_REACTIVATED" : "COMPANY_DEACTIVATED", actor.username(),
                            (active ? "Reactivated " : "Deactivated ") + company.getCode() + ".", null, Instant.now());
                }
                CompanyView result = toView(company);
                em.getTransaction().commit();
                return result;
            }
            catch (RuntimeException ex)
            {
                if (em.getTransaction().isActive()) em.getTransaction().rollback();
                throw ex;
            }
        }
    }

    private AuthenticatedUserSession requireCompanyDeletionPermission()
    {
        if (authorizationGuard == null)
        {
            throw new AuthorizationException(ApplicationPermission.COMPANY_DELETE,
                    "An authenticated Administrator is required to delete a company.");
        }
        return authorizationGuard.require(ApplicationPermission.COMPANY_DELETE, "delete a company");
    }

    private static Company requireDeletionTarget(EntityManager em, long companyId)
    {
        var company = em.find(Company.class, companyId);
        if (company == null) throw new IllegalArgumentException("Company no longer exists. Refresh the company list.");
        return company;
    }

    private static List<String> deletionBlockers(EntityManager em, Company target, String currentCode)
    {
        var blockers = new ArrayList<String>();
        if (target.getCode().equalsIgnoreCase(currentCode))
        {
            blockers.add("Select another active company before deleting the current company.");
        }
        if (em.createQuery("select c.id from Company c where c.active = true and c.id <> :id", Long.class)
                .setParameter("id", target.getId()).setMaxResults(1).getResultList().isEmpty())
        {
            blockers.add("At least one other company must remain active for sign-in.");
        }
        var dependencies = new ArrayList<String>();
        for (var dependency : COMPANY_DEPENDENCIES)
        {
            String scope = switch (dependency.table())
            {
                case "period_close_range", "period_close_event" -> " where company_id = :id or upper(company_code) = :code";
                default -> " where company_id = :id";
            };
            var query = em.createNativeQuery("select 1 from " + dependency.table() + scope)
                    .setParameter("id", target.getId()).setMaxResults(1);
            if (scope.contains(":code")) query.setParameter("code", target.getCode().toUpperCase(Locale.ROOT));
            if (!query.getResultList().isEmpty()) dependencies.add(dependency.label());
        }
        if (!dependencies.isEmpty())
        {
            blockers.add("This company has " + String.join(", ", dependencies) + ". Use Active to deactivate it and retain its records.");
        }
        return blockers;
    }

    /** Creates a company in a caller-owned setup transaction. */
    public Company createForSetup(EntityManager em, CompanyCommand command, String activeCompanyCode)
    {
        if (!em.getTransaction().isActive() || command.id() != null)
        {
            throw new IllegalArgumentException("Company setup requires a new company and an active transaction.");
        }
        ServiceAuthorization.require(authorizationGuard, ApplicationPermission.COMPANY_ADMIN,
                activeCompanyCode, "create company");
        CompanyCommand clean = validate(command);
        ensureUniqueCode(em, clean.code(), null);
        Company company = new Company();
        writeProfile(company, clean);
        em.persist(company);
        em.flush();
        SecurityBootstrapService.ensureDefaultAssignmentsIfInitialized(em, company);
        em.flush();
        return company;
    }

    /** Creates or updates a company by stable ID in one transaction. */
    public CompanyView save(CompanyCommand command, String currentActiveCompanyCode)
    {
        Objects.requireNonNull(command, "command");
        String authorizationCompanyCode = command.id() == null
                ? blankToNull(currentActiveCompanyCode)
                : companyCodeForAuthorization(command.id());
        AuthenticatedUserSession actor = authorizationGuard == null ? null : authorizationGuard.require(
                ApplicationPermission.COMPANY_ADMIN,
                authorizationCompanyCode,
                command.id() == null ? "create company" : "update company");
        CompanyCommand clean = validate(command);
        try (EntityManager em = jpa.em())
        {
            em.getTransaction().begin();
            try
            {
                boolean creating = clean.id() == null;
                if (!clean.active()) AccountingWriteGuard.lock(em);
                Company company;
                if (creating)
                {
                    company = new Company();
                }
                else
                {
                    company = em.find(Company.class, clean.id(), LockModeType.PESSIMISTIC_WRITE);
                    if (company == null)
                    {
                        throw new IllegalArgumentException("Company not found: ID " + clean.id());
                    }
                }

                ensureUniqueCode(em, clean.code(), clean.id());
                enforceActiveLifecycle(em, company, clean.active(),
                        actor == null ? currentActiveCompanyCode : actor.companyCode());
                if (!creating && actor != null && company.isActive() != clean.active())
                {
                    throw new IllegalStateException("The company’s active status changed. Refresh the company list before saving profile edits.");
                }

                if (company.getId() != null && !company.getCode().equals(clean.code()))
                {
                    renameCompanyCodeReferences(em, company.getCode(), clean.code());
                }

                writeProfile(company, clean);
                if (creating)
                {
                    em.persist(company);
                }
                em.flush();
                if (creating)
                {
                    SecurityBootstrapService.ensureDefaultAssignmentsIfInitialized(em, company);
                    em.flush();
                }
                CompanyView result = toView(company);
                em.getTransaction().commit();
                return result;
            }
            catch (RuntimeException ex)
            {
                if (em.getTransaction().isActive())
                {
                    em.getTransaction().rollback();
                }
                throw ex;
            }
        }
    }

    private String companyCodeForAuthorization(long companyId)
    {
        try (EntityManager em = jpa.em())
        {
            Company company = em.find(Company.class, companyId);
            return company == null ? null : company.getCode();
        }
    }

    private static void writeProfile(Company company, CompanyCommand clean)
    {
        company.setCode(clean.code());
        company.setDisplayName(clean.displayName());
        company.setLegalName(blankToNull(clean.legalName()));
        company.setBranchType(blankToNull(clean.branchType()));
        company.setParentOrganization(blankToNull(clean.parentOrganization()));
        company.setEin(blankToNull(clean.ein()));
        company.setActive(clean.active());
        company.setFiscalYearStartMonth(clean.fiscalYearStartMonth());
        company.setFiscalYearStartDay(clean.fiscalYearStartDay());
        company.setDefaultCurrency(clean.defaultCurrency());
        company.touchUpdatedAt();
    }

    private static void enforceActiveLifecycle(
            EntityManager em,
            Company company,
            boolean requestedActive,
            String currentActiveCompanyCode)
    {
        if (requestedActive)
        {
            return;
        }

        if (company.getId() != null && currentActiveCompanyCode != null && !currentActiveCompanyCode.isBlank())
        {
            Optional<Company> current = findByCode(em, currentActiveCompanyCode);
            if (current.isPresent() && Objects.equals(current.get().getId(), company.getId()))
            {
                throw new IllegalStateException(
                        "Select another active company before deactivating the current company.");
            }
        }

        String jpql = company.getId() == null
                ? "select count(c) from Company c where c.active = true"
                : "select count(c) from Company c where c.active = true and c.id <> :id";
        var query = em.createQuery(jpql, Long.class);
        if (company.getId() != null)
        {
            query.setParameter("id", company.getId());
        }
        if (query.getSingleResult() == 0L)
        {
            throw new IllegalStateException("At least one company must remain active.");
        }
    }

    private static void ensureUniqueCode(EntityManager em, String code, Long ignoredId)
    {
        String jpql = ignoredId == null
                ? "select count(c) from Company c where lower(c.code) = :code"
                : "select count(c) from Company c where lower(c.code) = :code and c.id <> :id";
        var query = em.createQuery(jpql, Long.class).setParameter("code", code.toLowerCase(Locale.ROOT));
        if (ignoredId != null)
        {
            query.setParameter("id", ignoredId);
        }
        if (query.getSingleResult() > 0L)
        {
            throw new IllegalArgumentException("Company code already exists: " + code);
        }
    }

    private static void renameCompanyCodeReferences(EntityManager em, String previousCode, String nextCode)
    {
        em.createNativeQuery("delete from company_ui_preference where company_code = :nextCode")
                .setParameter("nextCode", nextCode)
                .executeUpdate();
        em.createNativeQuery("delete from company_ui_state where company_code = :nextCode")
                .setParameter("nextCode", nextCode)
                .executeUpdate();
        for (String table : List.of(
                "company_ui_preference",
                "company_ui_state",
                "period_close_range",
                "period_close_event"))
        {
            em.createNativeQuery("update " + table + " set company_code = :nextCode where company_code = :previousCode")
                    .setParameter("nextCode", nextCode)
                    .setParameter("previousCode", previousCode)
                    .executeUpdate();
        }
    }

    private static Optional<Company> findByCode(EntityManager em, String companyCode)
    {
        String code = normalizeCode(companyCode);
        return em.createQuery("from Company c where lower(c.code) = :code", Company.class)
                .setParameter("code", code.toLowerCase(Locale.ROOT))
                .setMaxResults(1)
                .getResultStream()
                .findFirst();
    }

    public static CompanyCommand validate(CompanyCommand command)
    {
        Objects.requireNonNull(command, "command");
        String code = normalizeCode(command.code());
        String displayName = requireText(command.displayName(), "Display name");
        requireLength(code, 64, "Company code");
        requireLength(displayName, 200, "Display name");
        requireLength(command.legalName(), 250, "Legal name");
        requireLength(command.branchType(), 80, "Branch type");
        requireLength(command.parentOrganization(), 200, "Parent organization");
        requireLength(command.ein(), 40, "EIN");
        try
        {
            MonthDay.of(command.fiscalYearStartMonth(), command.fiscalYearStartDay());
        }
        catch (DateTimeException ex)
        {
            throw new IllegalArgumentException("Fiscal-year start must be a valid month and day.", ex);
        }
        String currency = requireText(command.defaultCurrency(), "Default currency").toUpperCase(Locale.ROOT);
        try
        {
            Currency.getInstance(currency);
        }
        catch (IllegalArgumentException ex)
        {
            throw new IllegalArgumentException("Default currency must be a valid ISO-4217 code.", ex);
        }
        return new CompanyCommand(
                command.id(),
                code,
                displayName,
                blankToNull(command.legalName()),
                blankToNull(command.branchType()),
                blankToNull(command.parentOrganization()),
                blankToNull(command.ein()),
                command.active(),
                command.fiscalYearStartMonth(),
                command.fiscalYearStartDay(),
                currency);
    }

    private static CompanyView toView(Company company)
    {
        return new CompanyView(
                company.getId(),
                company.getCode(),
                company.getDisplayName(),
                company.getLegalName(),
                company.getBranchType(),
                company.getParentOrganization(),
                company.getEin(),
                company.isActive(),
                company.getFiscalYearStartMonth(),
                company.getFiscalYearStartDay(),
                company.getDefaultCurrency());
    }

    private static CompanyChartView toChartView(ChartOfAccounts chart, boolean activeForCompany)
    {
        return new CompanyChartView(
                chart.getId(),
                chart.getName(),
                chart.getVersion(),
                chart.getStatus(),
                activeForCompany);
    }

    private static String normalizeCode(String value)
    {
        return requireText(value, "Company code").toUpperCase(Locale.ROOT);
    }

    private static void requireLength(String value, int maximum, String label)
    {
        if (value != null && value.trim().length() > maximum)
        {
            throw new IllegalArgumentException(label + " must not exceed " + maximum + " characters.");
        }
    }

    private static String requireText(String value, String label)
    {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(label + " is required.");
        return value.trim();
    }

    private static String blankToNull(String value)
    {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
