package org.nonprofitbookkeeping.report;

import java.util.List;

/** Optional report captions. These values do not select or modify the accounting company. */
public record ReportHeaderOptions(String companyName, List<String> lines)
{
    public static final ReportHeaderOptions DEFAULT = new ReportHeaderOptions("", List.of());
    private static final int MAX_LINES = 4;
    private static final int MAX_LINE_LENGTH = 160;

    public ReportHeaderOptions
    {
        companyName = checkedLine(companyName == null ? "" : companyName.strip());
        lines = lines == null ? List.of() : lines.stream().map(String::strip)
                .filter(line -> !line.isEmpty()).map(ReportHeaderOptions::checkedLine).toList();
        if (lines.size() > MAX_LINES)
        {
            throw new IllegalArgumentException("Enter up to " + MAX_LINES + " report header lines.");
        }
    }

    private static String checkedLine(String value)
    {
        if (value.codePointCount(0, value.length()) > MAX_LINE_LENGTH
                || value.codePoints().anyMatch(Character::isISOControl))
        {
            throw new IllegalArgumentException("Use up to " + MAX_LINE_LENGTH + " printable characters per report header line.");
        }
        return value;
    }
}
