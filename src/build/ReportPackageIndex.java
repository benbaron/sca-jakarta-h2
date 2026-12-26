import java.nio.file.*;
import java.security.MessageDigest;
import java.util.HexFormat;

/** Generates the trusted file list from the staged provider before packaging. */
class ReportPackageIndex
{
    /**
     * Writes one digest per runtime entry, independent of ZIP timestamps and compression.
     * @param args staged provider directory and output index
     * @throws Exception if the staging directory cannot be read or the index cannot be written
     */
    public static void main(String[] args) throws Exception
    {
        Path source = Path.of(args[0]);
        var digest = MessageDigest.getInstance("SHA-256");
        var index = new StringBuilder();
        try (var paths = Files.walk(source))
        {
            for (var file : paths.filter(Files::isRegularFile).sorted().toList())
            {
                String name = source.relativize(file).toString().replace('\\', '/');
                index.append(name).append('=').append(HexFormat.of().formatHex(digest.digest(Files.readAllBytes(file))))
                        .append('\n');
            }
        }
        Files.writeString(Path.of(args[1]), index);
    }
}
