package carpetbotrestriction;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

final class AtomicFiles {
    private AtomicFiles() {}

    static void replaceLines(Path destination, Iterable<String> lines) throws IOException {
        Path path = destination.toAbsolutePath();
        Files.createDirectories(path.getParent());
        Path temp = Files.createTempFile(path.getParent(), "cbr-", ".tmp");
        try {
            Files.write(temp, lines);
            Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException cleanup) {
                e.addSuppressed(cleanup);
            }
            throw e;
        }
    }
}
