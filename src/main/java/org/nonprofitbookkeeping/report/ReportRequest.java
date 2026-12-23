package org.nonprofitbookkeeping.report;

import java.time.LocalDate;
import java.util.Objects;

/** Immutable validated parameter set shared by preview, export, and drill-through. */
public record ReportRequest(
        ReportDefinition definition,
        LocalDate startDate,
        LocalDate endDate,
        ReportFundOption fund,
        int rowLimit,
        ReportDomainFilter domainFilter,
        ReportHeaderOptions headerOptions)
{
    public static final int DEFAULT_ROW_LIMIT = 400;
    public static final int MAX_ROW_LIMIT = 5000;

    public ReportRequest(
            ReportDefinition definition,
            LocalDate startDate,
            LocalDate endDate,
            ReportFundOption fund,
            int rowLimit)
    {
        this(definition, startDate, endDate, fund, rowLimit, ReportDomainFilter.NONE);
    }

    public ReportRequest(ReportDefinition definition, LocalDate startDate, LocalDate endDate,
            ReportFundOption fund, int rowLimit, ReportDomainFilter domainFilter)
    {
        this(definition, startDate, endDate, fund, rowLimit, domainFilter, ReportHeaderOptions.DEFAULT);
    }

    public ReportRequest
    {
        definition = Objects.requireNonNull(definition, "definition");
        endDate = Objects.requireNonNull(endDate, "endDate");
        fund = fund == null ? ReportFundOption.ALL_FUNDS : fund;
        domainFilter = normalizeDomainFilter(definition, domainFilter);
        headerOptions = headerOptions == null ? ReportHeaderOptions.DEFAULT : headerOptions;

        if (definition.dateMode() == ReportDefinition.DateMode.AS_OF)
        {
            startDate = endDate;
        }
        else
        {
            startDate = Objects.requireNonNull(startDate, "startDate");
            if (endDate.isBefore(startDate))
            {
                throw new IllegalArgumentException("Report end date must be on or after the start date.");
            }
        }

        if (!definition.supportsFund() && !fund.allFunds())
        {
            throw new IllegalArgumentException(definition.displayName() + " does not support a fund filter.");
        }

        if (definition.supportsRowLimit())
        {
            if (rowLimit < 1 || rowLimit > MAX_ROW_LIMIT)
            {
                throw new IllegalArgumentException(
                        "Row limit must be between 1 and " + MAX_ROW_LIMIT + ".");
            }
        }
        else
        {
            rowLimit = DEFAULT_ROW_LIMIT;
        }
    }

    public String fundCode()
    {
        return fund.allFunds() ? null : fund.code();
    }

    public LocalDate asOfDate()
    {
        return endDate;
    }

    public String contextSummary()
    {
        return contextSummary(LocalDate::toString);
    }

    public String contextSummary(java.util.function.Function<LocalDate, String> formatDate)
    {
        return definition.displayName() + " | " + reportingScope(formatDate);
    }

    public String reportingScope(java.util.function.Function<LocalDate, String> formatDate)
    {
        String dates = definition.dateMode() == ReportDefinition.DateMode.AS_OF
                ? "As of " + formatDate.apply(endDate)
                : formatDate.apply(startDate) + " through " + formatDate.apply(endDate);
        String fundText = fund.allFunds() ? "all funds" : fund.displayLabel();
        String rows = definition.supportsRowLimit() ? ", max " + rowLimit + " rows" : "";
        String domain = domainFilter.summary().isBlank() ? "" : " | " + domainFilter.summary();
        return dates + " | " + fundText + domain + rows;
    }

    private static ReportDomainFilter normalizeDomainFilter(
            ReportDefinition definition,
            ReportDomainFilter supplied)
    {
        ReportDomainFilter value = supplied == null ? ReportDomainFilter.NONE : supplied;
        return switch (definition.domainFilterMode())
        {
            case NONE -> {
                if (!(value instanceof ReportDomainFilter.None))
                {
                    throw new IllegalArgumentException(
                            definition.displayName() + " does not support domain filters.");
                }
                yield ReportDomainFilter.NONE;
            }
            case EVENT -> {
                if (value instanceof ReportDomainFilter.None)
                {
                    yield new ReportDomainFilter.EventSelection(null);
                }
                if (!(value instanceof ReportDomainFilter.EventSelection))
                {
                    throw new IllegalArgumentException(definition.displayName() + " requires an Event filter.");
                }
                yield value;
            }
            case ACCOUNT -> {
                if (value instanceof ReportDomainFilter.None)
                {
                    yield new ReportDomainFilter.AccountSelection(null);
                }
                if (!(value instanceof ReportDomainFilter.AccountSelection))
                {
                    throw new IllegalArgumentException(
                            definition.displayName() + " requires an account filter.");
                }
                yield value;
            }
            case FIXED_ASSET -> {
                if (value instanceof ReportDomainFilter.None)
                {
                    yield new ReportDomainFilter.FixedAssetSelection(null, null, null);
                }
                if (!(value instanceof ReportDomainFilter.FixedAssetSelection))
                {
                    throw new IllegalArgumentException(
                            definition.displayName() + " requires fixed-asset filters.");
                }
                yield value;
            }
            case INVENTORY -> {
                if (value instanceof ReportDomainFilter.None)
                {
                    yield new ReportDomainFilter.InventorySelection(null, null, null);
                }
                if (!(value instanceof ReportDomainFilter.InventorySelection))
                {
                    throw new IllegalArgumentException(
                            definition.displayName() + " requires inventory filters.");
                }
                yield value;
            }
        };
    }
}
