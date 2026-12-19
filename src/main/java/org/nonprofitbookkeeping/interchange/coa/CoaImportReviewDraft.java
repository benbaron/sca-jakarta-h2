package org.nonprofitbookkeeping.interchange.coa;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Transient applied proposals; the original document and database are never edited here. */
public final class CoaImportReviewDraft
{
    private final CoaImportPreview original;
    private final Map<Integer, CoaAccountData> copies = new java.util.TreeMap<>();
    private int nextRow;
    private final Map<Integer, CoaAccountData> replacements = new HashMap<>();
    private final Set<Integer> excluded = new HashSet<>();
    private final Set<Integer> updated = new HashSet<>();
    private final Map<String, String> mappings = new HashMap<>();

    public CoaImportReviewDraft(CoaImportPreview original)
    {
        this.original = original;
        nextRow = original.originalChart().accounts().size();
        mappings.putAll(original.request().codeMappings());
    }

    public CoaImportReviewDraft copy()
    {
        var copy = new CoaImportReviewDraft(original);
        copy.copies.putAll(copies);
        copy.nextRow = nextRow;
        copy.replacements.putAll(replacements);
        copy.excluded.addAll(excluded);
        copy.updated.addAll(updated);
        copy.mappings.clear();
        copy.mappings.putAll(mappings);
        return copy;
    }

    /** Rebinds applied edits only after an explicit review of a new destination. */
    public CoaImportReviewDraft retarget(CoaImportPreview target)
    {
        if (!original.sourceSha256().equals(target.sourceSha256())
                || original.scope().companyId() != target.scope().companyId())
        {
            throw new IllegalStateException("The source file or company changed. Restore the original source or start a new review.");
        }
        var result = new CoaImportReviewDraft(target);
        result.copies.putAll(copies);
        result.nextRow = nextRow;
        if (target.request().mode() == CoaImportMode.MAP_CODES)
        {
            copies.values().forEach(account -> result.mappings.put(account.sourceCode(), account.code()));
            replacements.values().forEach(account ->
            {
                String source = account.sourceCode();
                if (java.util.Objects.equals(target.request().codeMappings().get(source),
                        original.request().codeMappings().get(source)))
                {
                    result.mappings.put(source, account.code());
                }
            });
        }
        if (target.originalChart().sourceFamily() == CoaChartData.SourceFamily.SIMPLE_CSV_1_0)
        {
            replacements.forEach((row, edited) -> result.replacements.put(row, retainCsvEdits(
                    original.originalChart().accounts().get(row), target.originalChart().accounts().get(row), edited)));
        }
        else result.replacements.putAll(replacements);
        result.excluded.addAll(excluded);
        result.updated.addAll(updated);
        return result;
    }

    private static CoaAccountData retainCsvEdits(CoaAccountData previous, CoaAccountData target, CoaAccountData edited)
    {
        return definition(target, edited.code(), edited.name(), edited.type(),
                editedValue(previous.function(), target.function(), edited.function()),
                editedValue(previous.subtype(), target.subtype(), edited.subtype()), edited.normalBalance(),
                editedValue(previous.parentCode(), target.parentCode(), edited.parentCode()),
                editedValue(previous.posting(), target.posting(), edited.posting()),
                editedValue(previous.active(), target.active(), edited.active()),
                editedValue(previous.effectiveFrom(), target.effectiveFrom(), edited.effectiveFrom()),
                editedValue(previous.effectiveTo(), target.effectiveTo(), edited.effectiveTo()),
                editedValue(previous.openingBalance(), target.openingBalance(), edited.openingBalance()),
                editedValue(previous.description(), target.description(), edited.description()), edited.currency());
    }

    private static <T> T editedValue(T previous, T target, T edited)
    {
        return Objects.equals(previous, edited) ? target : edited;
    }

    public List<Integer> rows()
    {
        List<Integer> rows = new ArrayList<>();
        for (int i = 0; i < original.originalChart().accounts().size(); i++)
        {
            if (!excluded.contains(i)) rows.add(i);
        }
        rows.addAll(copies.keySet());
        return List.copyOf(rows);
    }

    public CoaAccountData account(int row)
    {
        if (isCopy(row)) return copies.get(row);
        CoaAccountData account = replacements.getOrDefault(row, original.originalChart().accounts().get(row));
        if (original.request().mode() == CoaImportMode.MAP_CODES)
        {
            return definition(account, mappings.getOrDefault(account.sourceCode(), ""), account.name(), account.type(),
                account.function(), account.subtype(), account.normalBalance(), account.parentCode(), account.posting(),
                account.active(), account.effectiveFrom(), account.effectiveTo(), account.openingBalance(),
                account.description(), account.currency());
        }
        return account;
    }

    public void apply(int row, CoaAccountData account)
    {
        if (!rows().contains(row)) throw new IllegalArgumentException("Account proposal is no longer present");
        if (isCopy(row)) copies.put(row, account);
        else replacements.put(row, account);
        updated.add(row);
        if (original.request().mode() == CoaImportMode.MAP_CODES)
        {
            mappings.put(account.sourceCode(), account.code());
        }
    }

    public void remove(List<Integer> rows)
    {
        Set<Integer> present = new HashSet<>(rows());
        if (!present.containsAll(rows)) throw new IllegalArgumentException("Unknown proposed account");
        for (int row : rows)
        {
            if (isCopy(row))
            {
                mappings.remove(copies.remove(row).sourceCode());
            }
            else excluded.add(row);
            replacements.remove(row);
            updated.remove(row);
        }
    }

    public boolean isCopy(int row)
    {
        return copies.containsKey(row);
    }

    public static CoaAccountData copyDefinition(CoaAccountData source)
    {
        return new CoaAccountData(java.util.UUID.randomUUID().toString(), "", source.name(), source.type(),
                source.function(), source.subtype(), source.normalBalance(), source.parentCode(), source.posting(),
                source.active(), source.effectiveFrom(), source.effectiveTo(), java.math.BigDecimal.ZERO,
                source.description(), source.currency(), List.of(), List.of(), Map.of());
    }

    public void addCopy(CoaAccountData account)
    {
        int row = nextRow++;
        copies.put(row, account);
        updated.add(row);
        if (original.request().mode() == CoaImportMode.MAP_CODES)
        {
            mappings.put(account.sourceCode(), account.code());
        }
    }

    public boolean updated(int row)
    {
        return updated.contains(row);
    }

    public int removedCount()
    {
        return excluded.size();
    }

    public void clearUpdateMarkers()
    {
        updated.clear();
    }

    public CoaImportRequest request(boolean openingConfirmed)
    {
        var initial = original.request();
        return new CoaImportRequest(initial.sourceFile(), initial.mode(), initial.targetChartName(),
            initial.targetChartVersion(), mappings, openingConfirmed,
            new CoaReviewEdits(original.sourceSha256(), original.scope(), replacements, excluded, List.copyOf(copies.values())), initial.targetChartId(), initial.sourceFormat());
    }

    public static CoaAccountData definition(CoaAccountData source, String code, String name,
        org.nonprofitbookkeeping.model.AccountType type, org.nonprofitbookkeeping.model.AccountFunction function,
        org.nonprofitbookkeeping.model.AccountSubtype subtype, org.nonprofitbookkeeping.model.NormalBalance balance,
        String parent, boolean posting, boolean active, java.time.LocalDate from, java.time.LocalDate to,
        java.math.BigDecimal opening, String description, String currency)
    {
        return new CoaAccountData(source.sourceCode(), code, name, type, function, subtype, balance, parent, posting,
            active, from, to, opening, description, currency, source.associatedFundIds(),
            source.supplementalLineKinds(), source.unsupportedFields());
    }
}
