package org.nonprofitbookkeeping.report;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.jupiter.api.Assertions.*;

/** Runs the existing statement, schedule, PDF and spreadsheet tests from a managed installation. */
class ManagedReportsIT extends ExchequerReportFormsTest
{
    private static final String ORIGINAL_HOME = System.getProperty("user.home");
    private static final Path PACKAGE = Path.of(System.getProperty("managedJar"));

    /**
     * Installs the real provider before starting the catalog, with no provider on the classpath.
     * @param home disposable user profile
     * @throws Exception if the package cannot be installed
     */
    @BeforeAll static void installBeforeLaunch(@TempDir Path home) throws Exception
    {
        System.setProperty("user.home", home.toString());
        var store = new ReportPluginStore(ReportPluginStore.location(), () -> {});
        assertEquals(ReportPluginStore.State.ABSENT, store.state());
        store.install(PACKAGE);
        assertFalse(ReportPlugins.isLauncherManaged());
        assertTrue(ReportPlugins.isAvailable(ReportDefinition.WORKBOOK_SUMMARY));
        store.uninstall();
        assertNull(InstalledReports.loadProvider(ReportPluginStore.location()));
        assertTrue(ReportPlugins.isAvailable(ReportDefinition.WORKBOOK_SUMMARY));
    }

    /** Restores the test process after the managed startup check. */
    @AfterAll static void restoreHome()
    {
        System.setProperty("user.home", ORIGINAL_HOME);
    }

    /**
     * Exercises persistence and verifies that rejected updates preserve prior state.
     * @param directory isolated installation
     * @throws Exception if test files or the verified provider cannot be read
     */
    @Test void verifyLifecycle(@TempDir Path directory) throws Exception
    {
        var file = directory.resolve("managed.bin");
        var authorized = new AtomicBoolean(false);
        var store = new ReportPluginStore(file, () ->
        {
            if (!authorized.get())
                throw new SecurityException();
        });
        assertThrows(SecurityException.class, () -> store.install(PACKAGE));
        authorized.set(true);
        store.install(PACKAGE);
        assertEquals(ReportPluginStore.State.ENABLED, store.state());
        store.setEnabled(false);
        store.install(PACKAGE);
        assertEquals(ReportPluginStore.State.DISABLED, store.state());
        assertNull(InstalledReports.loadProvider(file));
        store.setEnabled(true);
        assertNotNull(InstalledReports.loadProvider(file));
        byte[] original = Files.readAllBytes(file);
        Path invalid = Files.writeString(directory.resolve("invalid.jar"), "invalid");
        assertThrows(IOException.class, () -> store.install(invalid));
        Files.copy(PACKAGE, invalid, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        try (var archive = java.nio.file.FileSystems.newFileSystem(invalid))
        {
            Files.writeString(archive.getPath("/org/nonprofitbookkeeping/report/ScaReports.class"), "modified");
        }
        assertThrows(IOException.class, () -> store.install(invalid));
        assertArrayEquals(original, Files.readAllBytes(file));
        authorized.set(false);
        assertThrows(SecurityException.class, store::uninstall);
        assertThrows(SecurityException.class, () -> store.setEnabled(false));
        Files.writeString(file, "damaged");
        assertEquals(ReportPluginStore.State.INCOMPATIBLE, store.state());
        authorized.set(true);
        store.install(PACKAGE);
        assertEquals(ReportPluginStore.State.ENABLED, store.state());
        store.uninstall();
        assertTrue(Files.isRegularFile(PACKAGE));
        assertEquals(ReportPluginStore.State.ABSENT, store.state());
    }
}
