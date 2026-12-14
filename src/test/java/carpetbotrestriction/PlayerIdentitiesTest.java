package carpetbotrestriction;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlayerIdentitiesTest {
    @TempDir Path directory;

    @Test
    void keepsLegacyHistoryAndRecordsNewJoins() throws IOException {
        Path real = directory.resolve("real.txt");
        Path bots = directory.resolve("bots.txt");
        UUID previous = UUID.randomUUID();
        UUID joined = UUID.randomUUID();
        Files.writeString(real, previous.toString());
        new PlayerIdentities(real, bots).recordRealJoin(joined);
        var reloaded = new PlayerIdentities(real, bots);
        assertFalse(reloaded.reserveBot(previous, directory));
        assertFalse(reloaded.reserveBot(joined, directory));
    }

    @Test
    void protectsUnknownSavesButLetsRecordedBotsReturn() throws IOException {
        Path real = directory.resolve("real.txt");
        Path bots = directory.resolve("bots.txt");
        UUID unknown = UUID.randomUUID();
        UUID bot = UUID.randomUUID();
        Files.createFile(directory.resolve(unknown + ".dat_old"));
        var identities = new PlayerIdentities(real, bots);
        assertFalse(identities.reserveBot(unknown, directory));
        assertTrue(identities.reserveBot(bot, directory));
        Files.createFile(directory.resolve(bot + ".dat"));
        identities = new PlayerIdentities(real, bots);
        assertTrue(identities.reserveBot(bot, directory));
        identities.recordRealJoin(bot);
        assertFalse(new PlayerIdentities(real, bots).reserveBot(bot, directory));
    }

    @Test
    void refusesToUseMalformedHistory() throws IOException {
        Path real = directory.resolve("real.txt");
        Files.writeString(real, "malformed\n");
        assertThrows(IOException.class, () -> new PlayerIdentities(real, directory.resolve("bots.txt")));
    }
}
