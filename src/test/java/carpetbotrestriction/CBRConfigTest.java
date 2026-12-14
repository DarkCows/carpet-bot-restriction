package carpetbotrestriction;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CBRConfigTest {
    @TempDir Path directory;

    @Test
    void createsDefaultsAndPersistsTypedEdits() throws IOException {
        Path path = directory.resolve("config.toml");
        UUID player = UUID.randomUUID();
        var config = CBRConfig.load(path);
        assertTrue(Files.isRegularFile(path));
        assertEquals(2, config.maxBots(player));
        assertFalse(config.removeOnDisconnect());

        config.setDefaultMaxBots(4);
        config.setMaxBots(player, 0);
        config.setRemoveOnDisconnect(true);
        config.setManagedBots(false);
        config = CBRConfig.load(path);
        assertEquals(0, config.maxBots(player));
        assertTrue(config.removeOnDisconnect());
        assertFalse(config.managedBots());
        config.unsetMaxBots(player);
        assertEquals(4, CBRConfig.load(path).maxBots(player));
    }

    @Test
    void keepsLegacySettingsAndPreservesCommentsAndUnknownEntries() throws IOException {
        Path path = directory.resolve("config.toml");
        Files.writeString(path, "# Local settings\nremoveBotsOnDisconnect=true\n"
                + "custom=\"unchanged # literal\"\ndefaultMaxBots = 3 # default limit\n");
        var config = CBRConfig.load(path);
        assertTrue(config.removeOnDisconnect());
        config.setDefaultMaxBots(5);
        config.setRemoveOnDisconnect(false);
        String saved = Files.readString(path);
        assertTrue(saved.contains("# Local settings"));
        assertTrue(saved.contains("custom=\"unchanged # literal\""));
        assertTrue(saved.contains("defaultMaxBots=5 # default limit"));
        assertFalse(CBRConfig.load(path).removeOnDisconnect());
    }

    @Test
    void rejectsInvalidSettingsWithoutReplacingTheFile() throws IOException {
        Path path = directory.resolve("config.toml");
        for (String contents : new String[] {
                "defaultMaxBots=-1\n", "removeOnDisconnect=maybe\n",
                "defaultMaxBots=1\ndefaultMaxBots=3\n", "not-a-uuid.maxBots=2\n"
        }) {
            Files.writeString(path, contents);
            var error = assertThrows(IOException.class, () -> CBRConfig.load(path));
            assertTrue(error.getMessage().contains(path + ":"));
            assertEquals(contents, Files.readString(path));
        }
    }

    @Test
    void failedReplacementLeavesLiveSettingsUnchangedAndCleansUpTempFile() throws IOException {
        Path path = directory.resolve("config.toml");
        var config = CBRConfig.load(path);
        Files.move(path, directory.resolve("previous.toml"));
        Files.createDirectory(path);
        Files.createFile(path.resolve("cannot-replace"));

        assertThrows(IOException.class, () -> config.setDefaultMaxBots(42));
        assertThrows(IOException.class, () -> config.setManagedBots(false));
        assertTrue(config.managedBots());
        assertEquals(2, config.maxBots(UUID.randomUUID()));
        assertTrue(Files.isRegularFile(path.resolve("cannot-replace")));
        assertEquals(2, CBRConfig.load(directory.resolve("previous.toml")).maxBots(UUID.randomUUID()));
        try (var entries = Files.list(directory)) {
            assertFalse(entries.anyMatch(entry -> entry.toString().endsWith(".tmp")));
        }
    }
}
