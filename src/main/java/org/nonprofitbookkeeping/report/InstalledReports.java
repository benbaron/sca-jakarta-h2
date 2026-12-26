package org.nonprofitbookkeeping.report;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Keeps a verified snapshot in memory so Windows can replace the installed file during use. */
final class InstalledReports extends ClassLoader
{
    private final Map<String, byte[]> entries;

    /**
     * Defines only the classes in the host-approved package, even in a Maven development launch.
     * @param entries verified runtime files
     */
    private InstalledReports(Map<String, byte[]> entries)
    {
        super(ReportPlugin.class.getClassLoader());
        this.entries = entries;
        entries.forEach((name, bytes) ->
        {
            if (name.endsWith(".class"))
            {
                String type = name.substring(0, name.length() - 6).replace('/', '.');
                defineClass(type, bytes, 0, bytes.length);
            }
        });
    }

    /**
     * Loads the verified service descriptor without adding the archive to the system classpath.
     * @param file managed installation
     * @return installed provider or null when absent or disabled
     * @throws IOException if verification fails
     * @throws ReflectiveOperationException if the provider cannot be created
     */
    static ReportPlugin loadProvider(Path file) throws IOException, ReflectiveOperationException
    {
        if (Files.notExists(file))
            return null;
        byte[] data = ReportPluginStore.readPackage(file);
        var entries = ReportPluginStore.verify(data);
        if (data[0] == 0)
            return null;
        var loader = new InstalledReports(entries);
        String service = "META-INF/services/" + ReportPlugin.class.getName();
        String type = new String(entries.get(service), StandardCharsets.UTF_8).strip();
        return loader.loadClass(type).asSubclass(ReportPlugin.class).getConstructor().newInstance();
    }

    /**
     * Opens a verified provider resource.
     * @param name absolute classpath name without leading slash
     * @return fresh stream or null if absent
     */
    @Override public InputStream getResourceAsStream(String name)
    {
        byte[] bytes = entries.get(name);
        return bytes == null ? super.getResourceAsStream(name) : new ByteArrayInputStream(bytes);
    }
}
