package org.immersiveboats.settings;

import com.hypixel.hytale.logger.HytaleLogger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

public final class BoatPlayerSettings {
    public static final int MAX_PERCENT = 100;
    static final Values DEFAULTS = new Values(MAX_PERCENT, LandInteraction.PICK_UP, true, true, 50, true);
    private static final HytaleLogger LOGGER = HytaleLogger.forEnclosingClass();
    private static final String OPACITY = "foam-opacity";
    private static final String TRAIL_OPACITY = "ground-trail-opacity";
    private static final String GROUND_OAR_EFFECTS = "ground-oar-effects";
    private static final String LAND_INTERACTION = "land-interaction";
    private static final String HIDE_DRIVER_HELD_ITEMS = "hide-driver-held-items";
    private static final String AUTO_BOAT_CAMERA = "auto-boat-camera";
    private static final String SUFFIX = ".properties";

    private final Path playersDirectory;
    private final Map<UUID, Values> values = new ConcurrentHashMap<>();

    public BoatPlayerSettings(Path dataDirectory) {
        playersDirectory = dataDirectory.resolve("players");
    }

    public void load() throws IOException {
        if (!Files.notExists(playersDirectory)) {
            try (var files = Files.newDirectoryStream(playersDirectory, "*" + SUFFIX)) {
                for (var file : files) {
                    String name = file.getFileName().toString();
                    var player = parseUuid(name.substring(0, name.length() - SUFFIX.length()));
                    if (player == null) {
                        continue;
                    }
                    try {
                        values.put(player, decode(read(file)));
                    } catch (IOException | IllegalArgumentException e) {
                        LOGGER.at(Level.WARNING).withCause(e).log("Could not load boat preferences from %s", file);
                    }
                }
            }
        }
    }

    public Values get(UUID player) {
        return values.getOrDefault(player, DEFAULTS);
    }

    synchronized void save(UUID player, Values updated) throws IOException {
        var file = file(player);
        if (!values.containsKey(player) && !Files.notExists(file)) {
            throw new IOException("Could not safely replace unread boat preferences for " + player);
        }
        if (updated.equals(get(player)) && Files.isRegularFile(file)) {
            return;
        }
        write(file, updated);
        values.put(player, updated);
    }

    private Path file(UUID player) {
        return playersDirectory.resolve(player + SUFFIX);
    }

    private static UUID parseUuid(String value) {
        try {
            var uuid = UUID.fromString(value);
            return uuid.toString().equalsIgnoreCase(value) ? uuid : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Properties read(Path file) throws IOException {
        var properties = new Properties();
        try (var input = Files.newInputStream(file)) {
            properties.load(input);
        }
        return properties;
    }

    private static Values decode(Properties properties) {
        var interaction = LandInteraction.parse(properties.getProperty(LAND_INTERACTION));
        return new Values(percent(properties.getProperty(OPACITY), DEFAULTS.opacity()),
                interaction == null ? DEFAULTS.interaction() : interaction,
                !"false".equalsIgnoreCase(properties.getProperty(HIDE_DRIVER_HELD_ITEMS)),
                !"false".equalsIgnoreCase(properties.getProperty(AUTO_BOAT_CAMERA)),
                percent(properties.getProperty(TRAIL_OPACITY), DEFAULTS.trailOpacity()),
                !"false".equalsIgnoreCase(properties.getProperty(GROUND_OAR_EFFECTS)));
    }

    private static int percent(String value, int fallback) {
        try {
            int parsed = Integer.parseInt(value);
            return parsed >= 0 && parsed <= MAX_PERCENT ? parsed : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private void write(Path file, Values updated) throws IOException {
        var properties = new Properties();
        properties.setProperty(OPACITY, Integer.toString(updated.opacity()));
        properties.setProperty(TRAIL_OPACITY, Integer.toString(updated.trailOpacity()));
        properties.setProperty(GROUND_OAR_EFFECTS, Boolean.toString(updated.groundOarEffects()));
        properties.setProperty(LAND_INTERACTION, updated.interaction().argument());
        properties.setProperty(HIDE_DRIVER_HELD_ITEMS, Boolean.toString(updated.hideDriverHeldItems()));
        properties.setProperty(AUTO_BOAT_CAMERA, Boolean.toString(updated.autoBoatCamera()));
        Files.createDirectories(playersDirectory);
        var temporary = Files.createTempFile(playersDirectory, file.getFileName() + "-", ".tmp");
        try {
            try (var output = Files.newOutputStream(temporary)) {
                properties.store(output, "Immersive Boats player settings");
            }
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public record Values(int opacity, LandInteraction interaction, boolean hideDriverHeldItems,
                         boolean autoBoatCamera, int trailOpacity, boolean groundOarEffects) {
    }
}
