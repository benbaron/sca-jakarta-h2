package org.nonprofitbookkeeping.report;

import java.util.EnumMap;
import java.util.Map;
import java.util.ServiceLoader;

/** Immutable provider selection for the running application. No database or directory scanning. */
public final class ReportPlugins
{
    private static final java.util.List<ReportPlugin> LAUNCHER = ServiceLoader
            .load(ReportPlugin.class, ReportPlugin.class.getClassLoader()).stream()
            .map(ServiceLoader.Provider::get).toList();
    private static final ReportPlugins INSTALLED = discover();

    /** @return startup snapshot with explicit launcher configuration taking precedence */
    private static ReportPlugins discover()
    {
        if (!LAUNCHER.isEmpty())
            return new ReportPlugins(LAUNCHER);
        try
        {
            var installed = InstalledReports.loadProvider(ReportPluginStore.location());
            if (installed != null)
                return new ReportPlugins(java.util.List.of(installed));
        }
        catch (java.io.IOException | ReflectiveOperationException | LinkageError | RuntimeException failure)
        {
            System.getLogger(ReportPlugins.class.getName()).log(System.Logger.Level.WARNING,
                    "Report plugin unavailable. Repair it in Administration > Plugins.", failure);
        }
        return new ReportPlugins(java.util.List.of());
    }

    /** @return true when the launcher supplies the provider independently of managed preferences */
    public static boolean isLauncherManaged()
    {
        return !LAUNCHER.isEmpty();
    }

    /**
     * Opens a template from the same provider that supplies the report.
     * @param resource absolute template resource name
     * @return template stream or null when unavailable
     */
    public static java.io.InputStream openTemplate(String resource)
    {
        var provider = INSTALLED.reports.get(ReportDefinition.WORKBOOK_SUMMARY);
        if (provider != null && provider.getClass().getClassLoader() instanceof InstalledReports loader)
            return loader.getResourceAsStream(resource.substring(1));
        return ReportPlugins.class.getResourceAsStream(resource);
    }

    private final Map<ReportDefinition, ReportPlugin> reports = new EnumMap<>(ReportDefinition.class);
    private final Map<ReportDefinition, ReportPlugin> layouts = new EnumMap<>(ReportDefinition.class);

    /**
     * Checks ownership before any report is offered.
     * @param providers trusted extensions supplied by the launcher
     * @throws IllegalArgumentException for a conflicting or unsupported registration
     */
    ReportPlugins(Iterable<ReportPlugin> providers)
    {
        for (var provider : providers)
        {
            for (var definition : provider.reports())
            {
                if (!definition.requiresPlugin() || reports.putIfAbsent(definition, provider) != null)
                    throw new IllegalArgumentException("Invalid report registration for " + definition.id());
            }
            for (var definition : provider.layouts())
            {
                if ((definition != ReportDefinition.BALANCE_SHEET && definition != ReportDefinition.INCOME_STATEMENT)
                        || layouts.putIfAbsent(definition, provider) != null)
                    throw new IllegalArgumentException("Invalid layout registration for " + definition.id());
            }
        }
    }

    /**
     * Finds the provider or refuses direct access to an uninstalled report.
     * @param definition requested report
     * @return provider, or null for a standard report
     */
    static ReportPlugin requireProvider(ReportDefinition definition)
    {
        var provider = INSTALLED.reports.get(definition);
        if (provider == null && definition.requiresPlugin())
            throw new IllegalStateException("Report plugin required for " + definition.displayName());
        return provider;
    }

    /**
     * Checks whether a saved selection remains usable.
     * @param definition requested report
     * @return true for core and installed reports
     */
    public static boolean isAvailable(ReportDefinition definition)
    {
        return !definition.requiresPlugin() || INSTALLED.reports.containsKey(definition);
    }

    /**
     * Looks up the alternate statement form.
     * @param definition standard statement
     * @return provider or null when only the standard layout is available
     */
    public static ReportPlugin findLayout(ReportDefinition definition)
    {
        return INSTALLED.layouts.get(definition);
    }
}
