package carpetbotrestriction;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Accessed on the server thread. A real join always takes precedence over a bot registration. */
final class PlayerIdentities {
    private final Path realFile;
    private final Path botFile;
    private final Set<UUID> realPlayers;
    private final Set<UUID> bots;

    PlayerIdentities(Path realFile, Path botFile) throws IOException {
        this.realFile = realFile;
        this.botFile = botFile;
        realPlayers = read(realFile);
        bots = read(botFile);
    }

    void recordRealJoin(UUID id) throws IOException {
        remember(realPlayers, realFile, id);
    }

    boolean reserveBot(UUID id, Path... playerDataDirs) throws IOException {
        if (realPlayers.contains(id)) return false;
        if (bots.contains(id)) return true;
        for (Path dir : playerDataDirs) {
            // notExists is false if the server cannot determine whether a file exists.
            if (!Files.notExists(dir.resolve(id + ".dat")) || !Files.notExists(dir.resolve(id + ".dat_old"))) {
                return false;
            }
        }
        remember(bots, botFile, id);
        return true;
    }

    private static Set<UUID> read(Path file) throws IOException {
        Set<UUID> ids = new HashSet<>();
        try (var reader = Files.newBufferedReader(file)) {
            int lineNumber = 0;
            for (String line; (line = reader.readLine()) != null; ) {
                ++lineNumber;
                if (line.isBlank()) continue;
                String text = line.strip();
                try {
                    UUID id = UUID.fromString(text);
                    if (!id.toString().equalsIgnoreCase(text)) throw new IllegalArgumentException("Noncanonical UUID");
                    ids.add(id);
                } catch (IllegalArgumentException e) {
                    throw new IOException(file + ":" + lineNumber + ": invalid UUID", e);
                }
            }
        } catch (NoSuchFileException e) {
            if (!Files.notExists(file)) throw e;
        }
        return ids;
    }

    private static void remember(Set<UUID> ids, Path file, UUID id) throws IOException {
        if (ids.contains(id)) return;
        Files.createDirectories(file.getParent());
        // Start a new line even when the old file was edited without a trailing newline.
        Files.writeString(file, "\n" + id + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        ids.add(id);
    }
}
