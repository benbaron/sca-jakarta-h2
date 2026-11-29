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
import java.time.MonthDay;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

@ApplicationScoped
public class CompanyAdminService
{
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
        ServiceAuthorization.require(
                authorizationGuard,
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
                Company company;
                if (creating)
                {
                    company = new Company();
                }
                else
                {
                    company = em.find(Company.class, clean.id());
                    if (company == null)
                    {
                        throw new IllegalArgumentException("Company not found: ID " + clean.id());
                    }
                }

                ensureUniqueCode(em, clean.code(), clean.id());
                enforceActiveLifecycle(em, company, clean.active(), currentActiveCompanyCode);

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
