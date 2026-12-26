package org.nonprofitbookkeeping.report;

import org.nonprofitbookkeeping.service.ApplicationPermission;
import org.nonprofitbookkeeping.service.AuthorizationGuard;

import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.zip.ZipInputStream;

/** One desktop user's SCA installation. A single atomic file holds the enabled flag and original JAR. */
public final class ReportPluginStore
{
    private static final int LIMIT = 2 * 1024 * 1024;
    private final Path file;
    private final Runnable authorize;

    /** States displayed for the next launch. */
    public enum State
    {
        ABSENT, ENABLED, DISABLED, INCOMPATIBLE
    }

    /**
     * Binds writes to the authenticated security administrator.
     * @param guard current application authorization
     */
    public ReportPluginStore(AuthorizationGuard guard)
    {
        this(location(), () -> guard.require(ApplicationPermission.SECURITY_ADMIN, "Manage report plugins"));
    }

    /**
     * Isolates test installations from desktop state.
     * @param file managed package
     * @param authorize permission check repeated on each change
     */
    ReportPluginStore(Path file, Runnable authorize)
    {
        this.file = file;
        this.authorize = authorize;
    }

    /** @return per-user installation independent of the active company and database */
    static Path location()
    {
        return Path.of(System.getProperty("user.home"), ".nonprofitbookkeeping", "plugins", "sca-reports.bin");
    }

    /** @return verified next-launch status, including a repairable invalid package */
    public State state()
    {
        if (Files.notExists(file))
            return State.ABSENT;
        try
        {
            byte[] data = readPackage(file);
            verify(data);
            return data[0] == 1 ? State.ENABLED : State.DISABLED;
        }
        catch (IOException failure)
        {
            return State.INCOMPATIBLE;
        }
    }

    /**
     * Installs or replaces only a verified package. Updating a disabled provider keeps it disabled.
     * @param source selected JAR, left untouched
     * @throws IOException if incompatible, unreadable or unable to commit
     */
    public synchronized void install(Path source) throws IOException
    {
        authorize.run();
        byte[] jar = readPackage(source);
        if (jar.length >= LIMIT)
        {
            throw new IOException("Report package exceeds the installation size limit.");
        }
        byte[] data = new byte[jar.length + 1];
        data[0] = (byte) (state() == State.DISABLED ? 0 : 1);
        System.arraycopy(jar, 0, data, 1, jar.length);
        verify(data);
        replace(data);
    }

    /**
     * Changes the next launch without changing open reports.
     * @param enabled desired activation
     * @throws IOException if the installed package cannot be validated or saved
     */
    public synchronized void setEnabled(boolean enabled) throws IOException
    {
        authorize.run();
        byte[] data = readPackage(file);
        verify(data);
        data[0] = (byte) (enabled ? 1 : 0);
        replace(data);
    }

    /**
     * Removes the managed copy only.
     * @throws IOException if deletion fails
     */
    public synchronized void uninstall() throws IOException
    {
        authorize.run();
        Files.deleteIfExists(file);
    }

    /**
     * Replaces the complete previous state only after a successful write.
     * @param data verified installation
     * @throws IOException on storage failure
     */
    private void replace(byte[] data) throws IOException
    {
        Files.createDirectories(file.getParent());
        Path temporary = Files.createTempFile(file.getParent(), "sca-", ".tmp");
        try
        {
            Files.write(temporary, data);
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        }
        finally
        {
            Files.deleteIfExists(temporary);
        }
    }

    /**
     * Bounds file reads even for files changed during selection.
     * @param path source JAR or managed copy
     * @return bytes of the entire file
     * @throws IOException if missing or oversized
     */
    static byte[] readPackage(Path path) throws IOException
    {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Select a regular report package file.");
        try (var stream = Files.newInputStream(path))
        {
            byte[] bytes = stream.readNBytes(LIMIT + 1);
            if (bytes.length > LIMIT)
                throw new IOException("Report package exceeds the size limit.");
            return bytes;
        }
    }

    /**
     * Checks every runtime byte against the host build before defining classes.
     * JAR metadata never enters the loader. No files are extracted or opened by URL.
     * @param data enabled flag and JAR
     * @return verified runtime entries
     * @throws IOException if the package is incomplete, incompatible or damaged
     */
    static Map<String, byte[]> verify(byte[] data) throws IOException
    {
        String incompatible = "Select the SCA reports JAR from this application build.";
        if (data.length < 2 || (data[0] != 0 && data[0] != 1))
            throw new IOException(incompatible);
        var expected = new Properties();
        try (var index = ReportPluginStore.class.getResourceAsStream("/sca-reports.properties"))
        {
            if (index == null)
                throw new IOException("Report package index missing. Rebuild the application with Maven.");
            expected.load(index);
        }
        var entries = new HashMap<String, byte[]>();
        try (var archive = new ZipInputStream(new ByteArrayInputStream(data, 1, data.length - 1)))
        {
            var digest = MessageDigest.getInstance("SHA-256");
            int remaining = LIMIT;
            for (var entry = archive.getNextEntry(); entry != null; entry = archive.getNextEntry())
            {
                byte[] content = archive.readNBytes(remaining + 1);
                remaining -= content.length;
                if (remaining < 0)
                    throw new IOException(incompatible);
                String name = entry.getName();
                if (entry.isDirectory() || name.equals("META-INF/MANIFEST.MF") || name.startsWith("META-INF/maven/"))
                    continue;
                if (!HexFormat.of().formatHex(digest.digest(content)).equals(expected.remove(name)))
                    throw new IOException(incompatible);
                entries.put(name, content);
            }
        }
        catch (NoSuchAlgorithmException impossible)
        {
            throw new IllegalStateException(impossible);
        }
        catch (IllegalArgumentException malformed)
        {
            throw new IOException(incompatible, malformed);
        }
        if (!expected.isEmpty() || entries.isEmpty())
            throw new IOException(incompatible);
        return entries;
    }
}
