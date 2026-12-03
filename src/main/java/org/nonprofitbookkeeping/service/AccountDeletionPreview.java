package org.nonprofitbookkeeping.service;

import java.util.List;

/** Snapshot-bound eligibility and effects of deleting one unused draft definition. */
public record AccountDeletionPreview(long chartId, long accountId, String chartName,
    String accountCode, String accountName, String revision, List<String> blockers,
    long aliases, long reportMappings, long scheduleRequirements, long importMappings,
    List<Reference> references)
{
    public AccountDeletionPreview
    {
        blockers = List.copyOf(blockers);
        references = List.copyOf(references);
    }

    public enum ReferenceKind { CHILD, JOURNAL, BANK_ACCOUNT }
    public record Reference(ReferenceKind kind, long id, String label) {}

    public AccountDeletionPreview(long chartId, long accountId, String chartName, String accountCode,
            String accountName, String revision, List<String> blockers, long aliases, long reportMappings,
            long scheduleRequirements, long importMappings)
    {
        this(chartId, accountId, chartName, accountCode, accountName, revision, blockers,
                aliases, reportMappings, scheduleRequirements, importMappings, List.of());
    }

    public boolean canDelete()
    {
        return blockers.isEmpty();
    }

    public String effects()
    {
        return aliases + " aliases, " + reportMappings + " report mappings, "
        + scheduleRequirements + " schedule requirements and " + importMappings + " account import mappings";
    }
}
