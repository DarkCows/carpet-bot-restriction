package carpetbotrestriction;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BotFarmTest {
    @TempDir Path directory;

    @Test
    void replenishesOffersAndPersistsPrivateClaims() throws IOException {
        Path file = directory.resolve("farm.txt");
        var farm = new BotFarm(file);
        UUID owner = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        var online = new HashSet<String>();
        String first = farm.available(owner, online::contains).getFirst();
        assertFalse(Files.exists(file), "Listing should not allocate anything");
        var original = farm.claim(first, owner, online::contains);
        online.add(first);

        for (int i = 0; i < 10; i++) {
            var offers = farm.available(other, online::contains);
            assertEquals(3, offers.size());
            var bot = farm.claim(offers.getFirst(), other, online::contains);
            assertTrue(online.add(bot.name()));
        }
        assertFalse(farm.available(owner, online::contains).contains(first));
        online.remove(first);
        var restarted = new BotFarm(file);
        assertEquals(original, restarted.claim(first, owner, online::contains));
        assertNull(restarted.claim(first, other, online::contains));
        assertEquals(owner, restarted.find(original.id()).owner());
        assertNull(restarted.claim("Steve", owner, online::contains));
    }
}
