package org.nonprofitbookkeeping.interchange.sclx;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import org.nonprofitbookkeeping.persistence.Jpa;
import org.nonprofitbookkeeping.service.ApplicationPermission;
import org.nonprofitbookkeeping.service.AuthorizationGuard;
import org.nonprofitbookkeeping.service.CompanyAdminService;
import org.nonprofitbookkeeping.service.CompanyCommand;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Reviews and copies selected company data through the canonical SCLX history writer. */
public final class CompanyCloneService
{
    public enum Part
    {
        ACCOUNTS("Charts and accounts"), FUNDS("Funds"), PARTIES("Payees and merchants"),
        EVENTS("Events / Activities"), BANKS("Bank configuration"),
        BUDGETS("Budget categories and plans"), ASSETS("Fixed assets and depreciation"),
        INVENTORY("Inventory and property custody"), JOURNAL("Journal entries"),
        STATEMENTS("Bank statement history"), RECONCILIATION("Reconciliation history"),
        PERIOD_CLOSE("Period-close history");

        private final String label;
        Part(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    public static final class CloneChoicesRequired extends IllegalArgumentException
    {
        CloneChoicesRequired()
        {
            super("Select at least one item to copy, or create from scratch.");
        }
    }

    public static Set<Part> dependencies(Set<Part> requested)
    {
        EnumSet<Part> parts = EnumSet.noneOf(Part.class);
        parts.addAll(requested);
        if (parts.contains(Part.RECONCILIATION)) parts.addAll(Set.of(Part.STATEMENTS, Part.JOURNAL));
        if (parts.contains(Part.STATEMENTS)) parts.addAll(Set.of(Part.BANKS, Part.JOURNAL));
        if (parts.contains(Part.PERIOD_CLOSE)) parts.add(Part.JOURNAL);
        if (parts.contains(Part.ASSETS) || parts.contains(Part.INVENTORY)) parts.add(Part.JOURNAL);
        if (parts.contains(Part.JOURNAL)) parts.addAll(Set.of(Part.ACCOUNTS, Part.FUNDS, Part.PARTIES,
                Part.EVENTS, Part.BUDGETS));
        if (parts.contains(Part.BANKS)) parts.add(Part.ACCOUNTS);
        if (parts.contains(Part.BUDGETS)) parts.addAll(Set.of(Part.FUNDS, Part.EVENTS));
        return Set.copyOf(parts);
    }

    public static final class Review
    {
        private final Set<Part> included;
        private final SclxImportPreview preview;
        private final CompanyCommand profile;
        private final String sourceCompany;
        private final String authorizationCompany;
        private final SclxParsedDocument snapshot;

        private Review(Set<Part> included, SclxImportPreview preview, CompanyCommand profile,
                String sourceCompany, String authorizationCompany, SclxParsedDocument snapshot)
        {
            this.included = Set.copyOf(included);
            this.preview = preview;
            this.profile = profile;
            this.sourceCompany = sourceCompany;
            this.authorizationCompany = authorizationCompany;
            this.snapshot = snapshot;
        }

        public Set<Part> included() { return included; }
        public SclxImportPreview preview() { return preview; }
        public CompanyCommand profile() { return profile; }
        public String sourceCompanyName() { return sourceCompany; }
    }

    private final Jpa jpa;
    private final AuthorizationGuard authorization;
    private final ObjectMapper mapper = new ObjectMapper();

    public CompanyCloneService(Jpa jpa, AuthorizationGuard authorization)
    {
        this.jpa = Objects.requireNonNull(jpa);
        this.authorization = Objects.requireNonNull(authorization);
    }

    public Review review(String source, CompanyCommand requestedProfile, Set<Part> requested, String activeCompany)
    {
        authorize(source, activeCompany);
        CompanyCommand profile = CompanyAdminService.validate(requestedProfile);
        if (profile.id() != null || !profile.active() || profile.code().equalsIgnoreCase(source))
        {
            throw new IllegalArgumentException("Choose a different code for the new active company.");
        }
        if (new CompanyAdminService(jpa).listCompanyViews().stream().anyMatch(c -> c.code().equalsIgnoreCase(profile.code())))
        {
            throw new CompanyAdminService.CompanyCodeConflict(profile.code());
        }
        Set<Part> effective = dependencies(requested);
        if (effective.isEmpty()) throw new CloneChoicesRequired();
        var sourceDocument = new SclxCoreSnapshotQueryService(jpa, () -> source).query(Instant.now());
        if (effective.contains(Part.JOURNAL) && !profile.defaultCurrency().equals(sourceDocument.organization().baseCurrency()))
        {
            throw new IllegalArgumentException("Journal history requires the same default currency as its source company.");
        }
        try
        {
            ObjectNode root = (ObjectNode) mapper.readTree(new SclxJsonSerializer().serialize(sourceDocument));
            filter(root, effective);
            var snapshot = new SclxDocumentParser().parse(
                    mapper.writeValueAsBytes(remap(root, UUID.randomUUID(), false)));
            var preview = previewService(profile).previewDocument(source, snapshot, List.of(), List.of(), List.of());
            return new Review(effective, preview, profile, source, activeCompany, snapshot);
        }
        catch (IOException ex)
        {
            throw new IllegalStateException("Could not prepare company clone.", ex);
        }
    }

    public SclxImportResult finish(Review review)
    {
        String actor = authorize(review.sourceCompany, review.authorizationCompany);
        var profile = review.profile();
        var writer = new SclxImportCommitService(jpa, profile::code, null, ignored -> {}, previewService(profile));
        var admin = new CompanyAdminService(jpa, authorization);
        return writer.commitCompanyClone(review.sourceCompany, review.snapshot, review.preview(), actor,
                em -> admin.createForSetup(em, profile, review.authorizationCompany));
    }

    private String authorize(String source, String activeCompany)
    {
        var actor = authorization.require(ApplicationPermission.COMPANY_ADMIN, activeCompany, "create company clone");
        var sourceSession = actor.companyCode().equalsIgnoreCase(source) ? actor
                : new org.nonprofitbookkeeping.service.AuthenticationService(jpa).rebind(actor, source);
        if (!org.nonprofitbookkeeping.service.AuthorizationPolicy.allows(sourceSession.effectiveRoles(), ApplicationPermission.EXPORT))
        {
            throw new IllegalStateException("Export permission is required in the source company.");
        }
        return actor.username();
    }

    private SclxImportPreviewService previewService(CompanyCommand profile)
    {
        SclxImportTargetReader empty = (company, sourceSystem) ->
                new SclxImportTargetSnapshot(company, profile.displayName(), false, false,
                        Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), List.of(), Set.of(), List.of());
        return new SclxImportPreviewService(new SclxDocumentParser(), new SclxStructureValidator(), empty, profile::code,
                new org.nonprofitbookkeeping.service.CompanyOwnershipService(jpa)::listOpenIssues);
    }

    private static void filter(ObjectNode root, Set<Part> parts)
    {
        var ext = (ObjectNode) root.path("extensions").path("scaJakartaH2");
        ext.remove(List.of("auditHistory", "nmrPolicies"));
        if (!parts.contains(Part.ACCOUNTS))
        {
            root.putArray("chartOfAccounts");
            ext.remove(List.of("activeChartName", "activeChartVersion"));
            var charts = ext.putObject("charts");
            charts.put("version", 1);
            charts.putArray("charts");
            charts.putArray("accounts");
        }
        if (!parts.contains(Part.FUNDS)) root.putArray("funds");
        if (!parts.contains(Part.PARTIES)) ext.remove("counterparties");
        if (!parts.contains(Part.EVENTS)) ext.remove("activities");
        if (!parts.contains(Part.BUDGETS))
        {
            root.putArray("budgets");
            ext.remove(List.of("budgetCategories", "budgetMetadata"));
        }
        if (!parts.contains(Part.BANKS)) ext.remove("bankConfiguration");
        if (!parts.contains(Part.STATEMENTS)) ext.remove("bankStatementFacts");
        if (!parts.contains(Part.RECONCILIATION)) ext.remove("reconciliation");
        if (!parts.contains(Part.PERIOD_CLOSE)) ext.remove("periodClose");
        if (!parts.contains(Part.ASSETS)) ext.remove(List.of("fixedAssets", "assetAcquisitions"));
        if (!parts.contains(Part.INVENTORY)) ext.remove(List.of("inventory", "propertyCustody"));
        if (!parts.contains(Part.JOURNAL))
        {
            root.putArray("transactions");
            ext.remove(List.of("supplementalDetails", "transactionBudgets", "transactionNmr",
                    "journalInformation", "expenseFunctions", "paymentReferences", "fundTransfers"));
            for (var account : root.path("chartOfAccounts"))
            {
                ((ObjectNode) account).put("openingBalance", "0.00");
            }
            for (var account : ext.path("bankConfiguration").path("accounts"))
            {
                ((ObjectNode) account).put("openingBalance", 0);
                ((ObjectNode) account).putNull("openingDate");
            }
        }
    }

    private static final Set<String> IDENTITIES = Set.of("organization", "chart", "account", "chart-account",
            "fund", "activity", "counterparty", "merchant", "bank", "bank-account", "bank-import-batch",
            "bank-statement-line", "bank-import-issue", "reconciliation-session", "reconciliation-match",
            "fixed-asset", "fixed-asset-depreciation-run", "inventory-item", "inventory-movement",
            "property-custody-event", "period-close-range", "period-close-event", "audit-event", "budget",
            "budget-line", "budget-category", "transaction", "transaction-line", "supplemental-detail", "fund-transfer");

    static JsonNode remap(JsonNode value, UUID namespace, boolean reference)
    {
        if (value instanceof ObjectNode object)
        {
            ObjectNode target = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode();
            object.fields().forEachRemaining(field ->
            {
                String key = field.getKey();
                target.set(reference ? remapIdentity(key, namespace) : key, remap(field.getValue(), namespace,
                        !key.equals("sourceTransactionId") && !key.equals("correctedSourceTransactionId")
                                && (key.equals("id") || key.endsWith("Id") || key.endsWith("Ids") || key.endsWith("Uuid"))));
            });
            return target;
        }
        if (value instanceof ArrayNode array)
        {
            ArrayNode target = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.arrayNode();
            array.forEach(item -> target.add(remap(item, namespace, reference)));
            return target;
        }
        return reference && value.isTextual() ? TextNode.valueOf(remapIdentity(value.asText(), namespace)) : value;
    }

    private static String remapIdentity(String value, UUID namespace)
    {
        if (value.matches("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}"))
        {
            return UUID.nameUUIDFromBytes((namespace + ":" + value.toLowerCase(java.util.Locale.ROOT))
                    .getBytes(StandardCharsets.UTF_8)).toString();
        }
        int colon = value.indexOf(':');
        if (colon < 0 || !IDENTITIES.contains(value.substring(0, colon))) return value;
        String[] parts = value.substring(colon + 1).split(":", -1);
        try
        {
            for (int i = 0; i < parts.length; i++)
            {
                parts[i] = remapIdentity(URLDecoder.decode(parts[i], StandardCharsets.UTF_8), namespace);
            }
            return SclxPortableIdentity.identity(value.substring(0, colon), parts);
        }
        catch (IllegalArgumentException ex)
        {
            return value;
        }
    }
}
