package carpetbotrestriction;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Typed settings backed by the existing flat config.toml format. */
public final class CBRConfig {
    private static final String DEFAULT_MAX = "defaultMaxBots";
    private static final String REMOVE = "removeOnDisconnect";
    private static final String LEGACY_REMOVE = "removeBotsOnDisconnect";
    private static final String MANAGED = "managedBots";
    private static final String MAX_SUFFIX = ".maxBots";

    private final Path path;
    private List<String> lines;
    private Settings settings;

    public static CBRConfig load(Path path) throws IOException {
        List<String> lines;
        try {
            lines = Files.readAllLines(path);
        } catch (NoSuchFileException e) {
            if (!Files.notExists(path)) throw e;
            var config = new CBRConfig(path, List.of());
            config.commit(List.of(DEFAULT_MAX + "=" + config.settings.defaultMaxBots, REMOVE + "=false", MANAGED + "=true"));
            return config;
        }
        return new CBRConfig(path, lines);
    }

    private CBRConfig(Path path, List<String> lines) throws IOException {
        this.path = path.toAbsolutePath();
        this.lines = List.copyOf(lines);
        this.settings = parse(lines);
    }

    public int maxBots(UUID player) {
        return settings.overrides.getOrDefault(player, settings.defaultMaxBots);
    }

    public boolean removeOnDisconnect() {
        return settings.removeOnDisconnect;
    }

    public boolean managedBots() {
        return settings.managedBots;
    }

    public void setDefaultMaxBots(int value) throws IOException {
        update(DEFAULT_MAX, Integer.toString(value));
    }

    public void setRemoveOnDisconnect(boolean value) throws IOException {
        update(REMOVE, Boolean.toString(value));
    }

    public void setManagedBots(boolean value) throws IOException {
        update(MANAGED, Boolean.toString(value));
    }

    public void setMaxBots(UUID player, int value) throws IOException {
        update(player + MAX_SUFFIX, Integer.toString(value));
    }

    public void unsetMaxBots(UUID player) throws IOException {
        update(player + MAX_SUFFIX, null);
    }

    private void update(String key, String value) throws IOException {
        List<String> updated = new ArrayList<>(lines.size() + 1);
        boolean found = false;
        for (String line : lines) {
            Entry entry = Entry.parse(line);
            if (entry.key.equals(key) || (key.endsWith(MAX_SUFFIX) && entry.key.endsWith(MAX_SUFFIX)
                    && entry.key.equalsIgnoreCase(key))) {
                found = true;
                if (value != null) {
                    updated.add(key + "=" + value + (entry.comment.isEmpty() ? "" : " " + entry.comment));
                } else if (!entry.comment.isEmpty()) {
                    updated.add(entry.comment);
                }
            } else {
                updated.add(line);
            }
        }
        if (!found && value != null) updated.add(key + "=" + value);
        if (!updated.equals(lines)) commit(updated);
    }

    private void commit(List<String> updated) throws IOException {
        Settings next = parse(updated);
        AtomicFiles.replaceLines(path, updated);
        lines = List.copyOf(updated);
        settings = next;
    }

    private Settings parse(List<String> lines) throws IOException {
        int defaultMax = 2;
        Boolean remove = null;
        boolean legacyRemove = false;
        boolean managed = true;
        Map<UUID, Integer> overrides = new HashMap<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < lines.size(); i++) {
            Entry entry = Entry.parse(lines.get(i));
            String key = entry.key;
            try {
                switch (key) {
                    case DEFAULT_MAX -> defaultMax = parseLimit(entry.value);
                    case REMOVE -> remove = parseBoolean(entry.value);
                    case LEGACY_REMOVE -> legacyRemove = parseBoolean(entry.value);
                    case MANAGED -> managed = parseBoolean(entry.value);
                    default -> {
                        if (!key.endsWith(MAX_SUFFIX)) continue;
                        String name = key.substring(0, key.length() - MAX_SUFFIX.length());
                        UUID id = UUID.fromString(name);
                        if (!id.toString().equalsIgnoreCase(name)) throw new IllegalArgumentException("expected a player UUID");
                        key = id + MAX_SUFFIX;
                        overrides.put(id, parseLimit(entry.value));
                    }
                }
                if (!seen.add(key)) throw new IllegalArgumentException("duplicate setting");
            } catch (IllegalArgumentException e) {
                throw new IOException(path + ":" + (i + 1) + ": invalid " + key + " (" + e.getMessage() + ")", e);
            }
        }
        return new Settings(defaultMax, remove != null ? remove : legacyRemove, managed, Map.copyOf(overrides));
    }

    private static int parseLimit(String value) {
        try {
            int result = Integer.parseInt(value);
            if (result >= 0) return result;
        } catch (NumberFormatException ignored) {
            // The same error applies to malformed and out-of-range limits.
        }
        throw new IllegalArgumentException("expected a non-negative integer");
    }

    private static boolean parseBoolean(String value) {
        if (value.equalsIgnoreCase("true")) return true;
        if (value.equalsIgnoreCase("false")) return false;
        throw new IllegalArgumentException("expected true or false");
    }

    private record Settings(int defaultMaxBots, boolean removeOnDisconnect, boolean managedBots, Map<UUID, Integer> overrides) {}

    private record Entry(String key, String value, String comment) {
        static Entry parse(String line) {
            int hash = line.indexOf('#');
            String assignment = hash < 0 ? line : line.substring(0, hash);
            String comment = hash < 0 ? "" : line.substring(hash);
            int equals = assignment.indexOf('=');
            return equals < 0
                    ? new Entry(assignment.strip(), "", comment)
                    : new Entry(assignment.substring(0, equals).strip(), assignment.substring(equals + 1).strip(), comment);
        }
    }
}
