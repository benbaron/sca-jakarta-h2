package org.nonprofitbookkeeping.report;

import java.util.List;

/** A printable report with independently headed tables in reading order. */
public record ReportForm(String title, ReportHeading heading, boolean landscape,
                         List<ReportTableModel> sections, List<String> notes, boolean printableSignOff,
                         boolean separateSections)
{
    public ReportForm(String title, String company, String scope, String currency, boolean landscape,
                      List<ReportTableModel> sections, List<String> notes, boolean printableSignOff)
    {
        this(title, company, scope, currency, landscape, sections, notes, printableSignOff, false);
    }

    public ReportForm(String title, String company, String scope, String currency, boolean landscape,
                      List<ReportTableModel> sections, List<String> notes, boolean printableSignOff, boolean separateSections)
    {
        this(title, new ReportHeading(company, List.of(), scope, currency), landscape, sections, notes,
                printableSignOff, separateSections);
    }

    public ReportForm
    {
        sections = List.copyOf(sections);
        notes = List.copyOf(notes);
    }

    ReportForm withHeading(ReportHeading header)
    {
        return new ReportForm(title, header, landscape, sections, notes, printableSignOff, separateSections);
    }
}
