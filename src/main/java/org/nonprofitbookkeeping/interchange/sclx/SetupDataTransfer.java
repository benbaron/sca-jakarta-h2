package org.nonprofitbookkeeping.interchange.sclx;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.nonprofitbookkeeping.persistence.Jpa;
import org.nonprofitbookkeeping.service.ApplicationPermission;
import org.nonprofitbookkeeping.service.AuthorizationGuard;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Imports and exports the master records of one workspace using SCLX JSON. */
public final class SetupDataTransfer
{
    public enum Section
    {
        FUNDS, PAYEES, MERCHANTS, BANKING, EVENTS, BUDGET_CATEGORIES
    }

    private final Jpa jpa;
    private final AuthorizationGuard authorization;
    private final String company;
    private final Path database;
    private final SclxDocumentParser parser = new SclxDocumentParser();
    private final ObjectMapper mapper = new ObjectMapper();
    private final SclxImportPreviewService previews;

    public SetupDataTransfer(Jpa jpa, AuthorizationGuard authorization, String company, Path database)
    {
        this.jpa = jpa;
        this.authorization = authorization;
        this.company = company;
        this.database = database;
        previews = new SclxImportPreviewService(jpa, () -> company);
    }

    public Path export(Section section, Path destination)
    {
        authorization.require(ApplicationPermission.EXPORT, company, "export setup data");
        var snapshot = new SclxCoreSnapshotQueryService(jpa, () -> company).query(Instant.now());
        try
        {
            var root = (ObjectNode) mapper.readTree(new SclxJsonSerializer().serialize(snapshot));
            retainSection(root, section);
            return new SclxAtomicFileWriter().write(destination,
                    mapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(root), false, database);
        }
        catch (IOException ex)
        {
            throw new IllegalStateException("Could not prepare the workspace SCLX file.", ex);
        }
    }

    public SclxImportPreview preview(Section section, Path source)
    {
        return preview(section, source, List.of());
    }

    public SclxImportPreview preview(Section section, Path source, List<SclxImportConflictSelection> conflicts)
    {
        authorization.require(ApplicationPermission.BOOKKEEPING_WRITE, company, "preview setup data");
        return previews.previewDocument(source.getFileName().toString(), readSection(section, source),
                List.of(), conflicts, List.of());
    }

    public SclxImportResult commit(Section section, Path source, SclxImportPreview review)
    {
        authorization.require(ApplicationPermission.BOOKKEEPING_WRITE, company, "import setup data");
        return new SclxImportCommitService(jpa, () -> company, authorization)
                .commitSetupData(source.getFileName().toString(), readSection(section, source), review);
    }

    private SclxParsedDocument readSection(Section section, Path source)
    {
        var document = parser.parse(source);
        var filtered = ((ObjectNode) document.root()).deepCopy();
        retainSection(filtered, section);
        if (!filtered.equals(document.root()))
        {
            throw new IllegalArgumentException("Choose an SCLX file exported by this workspace. "
                    + "The selected file contains records outside this setup section or is missing its section structure.");
        }
        String sourceCompany = document.root().path("organization").path("code").asText();
        if (!company.equalsIgnoreCase(sourceCompany) && companyExists(sourceCompany))
        {
            UUID namespace = UUID.nameUUIDFromBytes(
                    ("setup-json:" + company + ":" + sourceCompany).getBytes(StandardCharsets.UTF_8));
            return new SclxParsedDocument(document.version(), document.exportedAt(),
                    CompanyCloneService.remap(document.root(), namespace, false), document.byteCount(),
                    document.sha256(), document.bomStripped(), document.compatibilityNotices());
        }
        return document;
    }

    private boolean companyExists(String code)
    {
        try (var em = jpa.em())
        {
            return em.createQuery("select count(c) from Company c where upper(c.code) = upper(:code)", Long.class)
                    .setParameter("code", code).getSingleResult() > 0;
        }
    }

    private static void retainSection(ObjectNode root, Section section)
    {
        root.retain("format", "version", "exportedAt", "organization", "chartOfAccounts",
                "funds", "budgets", "transactions", "extensions");
        root.putArray("budgets");
        root.putArray("transactions");
        if (section != Section.FUNDS) root.putArray("funds");
        var extensions = root.withObjectProperty("extensions");
        extensions.retain("version", "scaJakartaH2");
        var app = extensions.withObjectProperty("scaJakartaH2");
        app.retain(switch (section)
        {
            case FUNDS -> Set.of();
            case PAYEES, MERCHANTS -> Set.of(SclxPartyExtension.KEY);
            case BANKING -> Set.of(SclxBankConfigurationExtension.KEY, SclxCharts.KEY, "activeChartName", "activeChartVersion");
            case EVENTS -> Set.of(SclxActivityExtension.KEY);
            case BUDGET_CATEGORIES -> Set.of(SclxBudgetCategories.KEY);
        });
        if (section == Section.BANKING) retainBankLedger(root, app);
        else
        {
            root.putArray("chartOfAccounts");
            var charts = app.putObject(SclxCharts.KEY);
            charts.put("version", 1);
            charts.putArray("charts");
            charts.putArray("accounts");
        }
        if (section == Section.PAYEES || section == Section.MERCHANTS)
        {
            var parties = app.withObjectProperty(SclxPartyExtension.KEY);
            parties.putArray("transactionLineMerchants");
            parties.putArray(section == Section.PAYEES ? "merchants" : "counterparties");
        }
    }

    private static void retainBankLedger(ObjectNode root, ObjectNode app)
    {
        Set<String> ledger = new HashSet<>();
        app.path(SclxBankConfigurationExtension.KEY).path("accounts").forEach(account ->
        {
            if (account.path("ledgerAccountId").isTextual()) ledger.add(account.path("ledgerAccountId").asText());
        });
        ArrayNode accounts = root.withArray("chartOfAccounts");
        var parents = new HashMap<String, String>();
        accounts.forEach(account ->
        {
            if (account.path("parentAccountId").isTextual())
            {
                parents.put(account.path("accountId").asText(), account.path("parentAccountId").asText());
            }
        });
        var pending = new ArrayDeque<>(ledger);
        while (!pending.isEmpty())
        {
            String parent = parents.get(pending.removeFirst());
            if (parent != null && ledger.add(parent)) pending.addLast(parent);
        }
        retainRows(accounts, "accountId", ledger);
        var charts = app.withObjectProperty(SclxCharts.KEY);
        var memberships = charts.withArray("accounts");
        retainRows(memberships, "accountId", ledger);
        Set<String> chartIds = new HashSet<>();
        memberships.forEach(row -> chartIds.add(row.path("chartId").asText()));
        var definitions = charts.withArray("charts");
        retainRows(definitions, "chartId", chartIds);
        boolean selected = false;
        for (JsonNode row : definitions) selected |= row.path("selected").asBoolean();
        if (!selected) app.remove(List.of("activeChartName", "activeChartVersion"));
    }

    private static void retainRows(ArrayNode rows, String id, Set<String> included)
    {
        for (int index = rows.size() - 1; index >= 0; index--)
        {
            if (!included.contains(rows.get(index).path(id).asText())) rows.remove(index);
        }
    }
}
