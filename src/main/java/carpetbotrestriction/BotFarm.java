package carpetbotrestriction;

import com.mojang.authlib.GameProfile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;

/** Per-world identities. A claim is permanent so another player cannot inherit a bot's saved state. */
final class BotFarm {
    static final String PREFIX = "cbrbot_";
    private static final int OFFER_COUNT = 3;
    private final Path path;
    private final Map<String, Bot> byName = new LinkedHashMap<>();
    private final Map<UUID, Bot> byId = new HashMap<>();
    private long nextSlot = 1;

    BotFarm(Path path) throws IOException {
        this.path = path;
        try (var reader = Files.newBufferedReader(path)) {
            int lineNumber = 0;
            for (String line; (line = reader.readLine()) != null; ) {
                lineNumber++;
                if (line.isBlank()) continue;
                try {
                    String[] fields = line.strip().split("\\s+");
                    if (fields.length != 3 || !fields[0].matches(PREFIX + "[0-9a-z]{1,9}")) {
                        throw new IllegalArgumentException("expected bot name, UUID and owner");
                    }
                    Bot bot = new Bot(new GameProfile(parseUuid(fields[1]), fields[0]),
                            fields[2].equals("-") ? null : parseUuid(fields[2]));
                    if (byName.containsKey(bot.profile.name()) || byId.containsKey(bot.profile.id())) {
                        throw new IllegalArgumentException("duplicate bot name or UUID");
                    }
                    remember(bot);
                } catch (IllegalArgumentException e) {
                    throw new IOException(path + ":" + lineNumber + ": invalid managed bot entry", e);
                }
            }
        } catch (NoSuchFileException e) {
            if (!Files.notExists(path)) throw e;
        }
    }

    static boolean reservedName(String name) {
        return name.toLowerCase(Locale.ROOT).startsWith(PREFIX);
    }

    Bot find(UUID id) {
        return byId.get(id);
    }

    List<String> available(UUID owner, Predicate<String> inUse) {
        List<String> available = new ArrayList<>();
        for (Bot bot : byName.values()) {
            if (Objects.equals(owner, bot.owner) && !inUse.test(bot.profile.name())) available.add(bot.profile.name());
        }
        available.addAll(unclaimed(inUse));
        return available;
    }

    boolean canClaim(String name, UUID owner, Predicate<String> inUse) {
        if (inUse.test(name)) return false;
        Bot bot = byName.get(name);
        return bot != null ? Objects.equals(owner, bot.owner) : unclaimed(inUse).contains(name);
    }

    GameProfile claim(String name, UUID owner, Predicate<String> inUse) throws IOException {
        if (!canClaim(name, owner, inUse)) return null;
        Bot existing = byName.get(name);
        if (existing != null) return existing.profile;

        UUID id;
        do {
            id = UUID.randomUUID();
        } while (byId.containsKey(id));
        Bot bot = new Bot(new GameProfile(id, name), owner);
        List<String> updated = new ArrayList<>(byName.size() + 1);
        byName.values().forEach(entry -> updated.add(entry.serialize()));
        updated.add(bot.serialize());
        AtomicFiles.replaceLines(path, updated);
        remember(bot);
        return bot.profile;
    }

    private List<String> unclaimed(Predicate<String> inUse) {
        List<String> offers = new ArrayList<>(OFFER_COUNT);
        // Skip claimed names, but also keep earlier gaps available when someone picks the third offer first.
        for (long slot = nextSlot; offers.size() < OFFER_COUNT; slot++) {
            String name = name(slot);
            if (!byName.containsKey(name) && !inUse.test(name)) offers.add(name);
        }
        return offers;
    }

    private void remember(Bot bot) {
        byName.put(bot.profile.name(), bot);
        byId.put(bot.profile.id(), bot);
        while (byName.containsKey(name(nextSlot))) nextSlot++;
    }

    private static String name(long slot) {
        return PREFIX + Long.toString(slot, 36);
    }

    private static UUID parseUuid(String value) {
        UUID id = UUID.fromString(value);
        if (!id.toString().equalsIgnoreCase(value)) throw new IllegalArgumentException("noncanonical UUID");
        return id;
    }

    record Bot(GameProfile profile, UUID owner) {
        String serialize() {
            return profile.name() + " " + profile.id() + " " + (owner == null ? "-" : owner);
        }
    }
}
