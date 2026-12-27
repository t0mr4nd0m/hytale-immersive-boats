package org.immersiveboats.settings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.TreeSet;
import java.util.logging.Level;
import java.util.Set;

public final class BoatPhysicsSettings {
    public static final String EDIT_PERMISSION = "immersiveboats.settings.admin";
    private static final String ENABLED = "enhanced-physics";
    private static final String BURN_ON_LAVA = "boats-burn-on-lava";
    private static final String LEGACY_ICE_ENABLED = "boats-on-ice";
    private static final String ICE_ACCELERATION = "ice-acceleration";
    private static final String ICE_SPEED = "ice-speed-percent";
    private static final String LEGACY_ICE_LEVEL = "ice-max-speed-level";
    private static final String LEGACY_ICE_SPEED = "ice-max-speed";
    private static final String ICE_INERTIA = "ice-inertia";
    private static final String ICE_REBOUND = "ice-rebound";
    private static final String ICE_IMPACT_SPIN = "ice-impact-spin";
    private static final String BOAT_COLLISIONS = "boat-collisions";
    private static final String ENTITY_PUSHING = "entity-pushing";
    private static final String NPC_COLLISIONS = "npc-collisions";
    private static final String LEGACY_NPC_DAMAGE_ENABLED = "npc-damage-enabled";
    private static final String NPC_DAMAGE = "npc-damage";
    private static final String DISMOUNT_ON_FALL = "dismount-on-fall";
    private static final String FALL_HEIGHT = "dismount-fall-height";
    private static final String LEGACY_LAND_ENABLED = "boats-on-land";
    private static final String LAND_SPEED = "land-speed-percent";
    private static final String LEGACY_LAND_LEVEL = "land-speed-level";
    private static final String SNOW_STAMINA = "snow-stamina-percent";
    private static final String MUD_STAMINA = "mud-stamina-percent";
    private static final String LAND_STAMINA = "land-stamina-percent";

    private static final String FLUID_SPEED_CONTROL = "fluid-speed-control";
    private static final String LEGACY_MUD_ENABLED = "boats-on-mud";
    private static final String SNOW_SPEED = "snow-speed-percent";
    private static final String MUD_SPEED = "mud-speed-percent";
    private static final String SLIME_SPEED = "slime-speed-percent";
    private static final String TAR_SPEED = "tar-speed-percent";
    private static final String POISON_SPEED = "poison-speed-percent";
    private static final String LAVA_SPEED = "lava-speed-percent";
    private static final String LEGACY_LAND_PREVIEW = "land-water-speed-percent";
    private static final Set<String> OBSOLETE = Set.of(LEGACY_MUD_ENABLED, LEGACY_NPC_DAMAGE_ENABLED,
            LEGACY_ICE_ENABLED, LEGACY_LAND_ENABLED, LEGACY_ICE_LEVEL, LEGACY_ICE_SPEED,
            LEGACY_LAND_LEVEL, LEGACY_LAND_PREVIEW, "boats-on-slime");

    static final State DEFAULTS = new State(true, true, true, IceTuning.DEFAULT, NpcTuning.DEFAULT, FallTuning.DEFAULT,
            LandTuning.DEFAULT, true, 50, 10, 0, 0, 10, 20, 25, 100, true);

    private final Path file;
    private volatile State state = DEFAULTS;
    private boolean rewritePending;
    private int warningCount;
    private String damagedOriginal;
    private boolean loadFailed;

    public record Diagnostic(Level level, String message) {}

    synchronized int warningCount() {
        return warningCount;
    }

    synchronized boolean recoveryPending() {
        return damagedOriginal != null;
    }

    public BoatPhysicsSettings(Path file) {
        this.file = file;
    }

    public State state() {
        return state;
    }

    public synchronized List<Diagnostic> load() throws IOException {
        warningCount = 0;
        rewritePending = false;
        damagedOriginal = null;
        loadFailed = true;
        var source = ServerProperties.read(file);
        var properties = source.values();
        var input = new SettingsReader(properties);
        if (!source.damagedLines().isEmpty()) {
            damagedOriginal = source.original();
            for (int line : source.damagedLines()) {
                input.warn("Malformed Unicode escape in entry starting at line " + line
                        + ". Entry skipped. Saving will back up the original and repair the file.");
            }
        }
        int mud = input.number(MUD_SPEED, DEFAULTS.mudSpeedPercent(), 0, 200);
        int damage = input.number(NPC_DAMAGE, NpcTuning.DEFAULT.damage(), 0, NpcTuning.MAX_DAMAGE);
        int land = input.number(LAND_SPEED, -1, 0, 200);
        var defaults = IceTuning.DEFAULT;
        state = new State(input.flag(ENABLED),
                input.flag(ENTITY_PUSHING),
                input.flag(BOAT_COLLISIONS),
                new IceTuning(
                        input.number(ICE_ACCELERATION, defaults.acceleration(), 1, 15),
                        readIceSpeed(input, defaults.speedPercent()),
                        input.number(ICE_INERTIA, defaults.inertia(), 25, 400),
                        input.number(ICE_REBOUND, defaults.rebound(), 0, 100),
                        input.number(ICE_IMPACT_SPIN, defaults.impactSpin(), 0, 300)),
                new NpcTuning(input.flag(NPC_COLLISIONS),
                        input.flag(LEGACY_NPC_DAMAGE_ENABLED) ? damage : 0),
                new FallTuning(input.flag(DISMOUNT_ON_FALL),
                        input.number(FALL_HEIGHT, FallTuning.DEFAULT.height(), 0, FallTuning.MAX_HEIGHT)),
                new LandTuning(readLandSpeed(input, land),
                        input.number(LAND_STAMINA, LandTuning.DEFAULT.staminaPercent(), LandTuning.MIN_PERCENT, LandTuning.MAX_PERCENT)),
                input.flag(BURN_ON_LAVA),
                input.number(SNOW_SPEED, DEFAULTS.snowSpeedPercent(), 0, 100),
                input.flag(LEGACY_MUD_ENABLED) ? Math.min(100, mud) : 0,
                input.number(SNOW_STAMINA, DEFAULTS.snowStaminaPercent(), 0, LandTuning.MAX_PERCENT),
                input.number(MUD_STAMINA, DEFAULTS.mudStaminaPercent(), 0, LandTuning.MAX_PERCENT),
                input.number(SLIME_SPEED, DEFAULTS.slimeSpeedPercent(), 0, 100),
                input.number(LAVA_SPEED, DEFAULTS.lavaSpeedPercent(), 0, 100),
                input.number(TAR_SPEED, DEFAULTS.tarSpeedPercent(), 0, 100),
                input.number(POISON_SPEED, DEFAULTS.poisonSpeedPercent(), 0, 100),
                input.flag(FLUID_SPEED_CONTROL));
        input.reportMigration(LAND_SPEED, land, state.land().speedPercent());
        input.reportMigration(MUD_SPEED, mud, state.mudSpeedPercent());
        for (String key : new TreeSet<>(OBSOLETE)) {
            if (properties.containsKey(key)) {
                input.info("Obsolete property '" + key + "' will be removed on save.");
            }
        }
        input.unread.removeAll(OBSOLETE);
        for (String key : input.unread) {
            input.warn("Unknown property '" + key + "' will be removed on save.");
        }
        warningCount = input.invalid + source.damagedLines().size() + input.unread.size();
        rewritePending = input.migration || warningCount > 0;
        loadFailed = false;
        return List.copyOf(input.messages);
    }

    synchronized boolean loadFailed() {
        return loadFailed;
    }

    synchronized void saveChanges(State initial, State submitted) throws IOException {
        var updated = mergeChanges(state, initial, submitted);
        if (!rewritePending && state.equals(updated)) {
            return;
        }
        if (loadFailed) {
            throw new IOException("Reload server settings before replacing " + file);
        }
        var properties = new Properties();
        properties.setProperty(ENABLED, Boolean.toString(updated.enabled()));
        properties.setProperty(BURN_ON_LAVA, Boolean.toString(updated.burnOnLava()));
        properties.setProperty(ICE_ACCELERATION, Integer.toString(updated.ice().acceleration()));
        properties.setProperty(ICE_SPEED, Integer.toString(updated.ice().speedPercent()));
        properties.setProperty(ICE_INERTIA, Integer.toString(updated.ice().inertia()));
        properties.setProperty(ICE_REBOUND, Integer.toString(updated.ice().rebound()));
        properties.setProperty(ICE_IMPACT_SPIN, Integer.toString(updated.ice().impactSpin()));
        properties.setProperty(BOAT_COLLISIONS, Boolean.toString(updated.boatCollisions()));
        properties.setProperty(ENTITY_PUSHING, Boolean.toString(updated.entityPushing()));
        properties.setProperty(NPC_COLLISIONS, Boolean.toString(updated.npc().collisions()));
        properties.setProperty(NPC_DAMAGE, Integer.toString(updated.npc().damage()));
        properties.setProperty(DISMOUNT_ON_FALL, Boolean.toString(updated.fall().enabled()));
        properties.setProperty(FALL_HEIGHT, Integer.toString(updated.fall().height()));
        properties.setProperty(LAND_SPEED, Integer.toString(updated.land().speedPercent()));
        properties.setProperty(SNOW_STAMINA, Integer.toString(updated.snowStaminaPercent()));
        properties.setProperty(MUD_STAMINA, Integer.toString(updated.mudStaminaPercent()));
        properties.setProperty(LAND_STAMINA, Integer.toString(updated.land().staminaPercent()));
        properties.setProperty(FLUID_SPEED_CONTROL, Boolean.toString(updated.fluidSpeedControl()));
        properties.setProperty(SNOW_SPEED, Integer.toString(updated.snowSpeedPercent()));
        properties.setProperty(MUD_SPEED, Integer.toString(updated.mudSpeedPercent()));
        properties.setProperty(SLIME_SPEED, Integer.toString(updated.slimeSpeedPercent()));
        properties.setProperty(TAR_SPEED, Integer.toString(updated.tarSpeedPercent()));
        properties.setProperty(POISON_SPEED, Integer.toString(updated.poisonSpeedPercent()));
        properties.setProperty(LAVA_SPEED, Integer.toString(updated.lavaSpeedPercent()));
        Files.createDirectories(file.getParent());
        Path temporary = Files.createTempFile(file.getParent(), file.getFileName() + "-", ".tmp");
        try {
            var source = ServerProperties.read(file);
            if ((recoveryPending() || !source.damagedLines().isEmpty())
                    && !java.util.Objects.equals(damagedOriginal, source.original())) {
                throw new IOException("Server settings changed during recovery. Reload " + file);
            }
            boolean removesUnknown = source.values().stringPropertyNames().stream()
                    .anyMatch(key -> !properties.containsKey(key) && !OBSOLETE.contains(key));
            source.write(temporary, properties);
            if (rewritePending || removesUnknown) source.backup(file, removesUnknown);
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            damagedOriginal = null;
            rewritePending = false;
            warningCount = 0;
            state = updated;
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static State mergeChanges(State currentState, State initial, State submitted) {
        var before = initial.ice();
        var after = submitted.ice();
        var current = currentState.ice();
        var oldNpc = initial.npc();
        var newNpc = submitted.npc();
        var currentNpc = currentState.npc();
        var oldFall = initial.fall();
        var newFall = submitted.fall();
        var currentFall = currentState.fall();
        var oldLand = initial.land();
        var newLand = submitted.land();
        var currentLand = currentState.land();
        return new State(initial.enabled() == submitted.enabled() ? currentState.enabled() : submitted.enabled(),
                initial.entityPushing() == submitted.entityPushing() ? currentState.entityPushing() : submitted.entityPushing(),
                initial.boatCollisions() == submitted.boatCollisions() ? currentState.boatCollisions() : submitted.boatCollisions(),
                new IceTuning(
                        before.acceleration() == after.acceleration() ? current.acceleration() : after.acceleration(),
                        before.speedPercent() == after.speedPercent() ? current.speedPercent() : after.speedPercent(),
                        before.inertia() == after.inertia() ? current.inertia() : after.inertia(),
                        before.rebound() == after.rebound() ? current.rebound() : after.rebound(),
                        before.impactSpin() == after.impactSpin() ? current.impactSpin() : after.impactSpin()),
                new NpcTuning(
                        oldNpc.collisions() == newNpc.collisions() ? currentNpc.collisions() : newNpc.collisions(),
                        oldNpc.damage() == newNpc.damage() ? currentNpc.damage() : newNpc.damage()),
                new FallTuning(
                        oldFall.enabled() == newFall.enabled() ? currentFall.enabled() : newFall.enabled(),
                        oldFall.height() == newFall.height() ? currentFall.height() : newFall.height()),
                new LandTuning(
                        oldLand.speedPercent() == newLand.speedPercent() ? currentLand.speedPercent() : newLand.speedPercent(),
                        oldLand.staminaPercent() == newLand.staminaPercent() ? currentLand.staminaPercent() : newLand.staminaPercent()),
                initial.burnOnLava() == submitted.burnOnLava() ? currentState.burnOnLava() : submitted.burnOnLava(),
                initial.snowSpeedPercent() == submitted.snowSpeedPercent()
                        ? currentState.snowSpeedPercent() : submitted.snowSpeedPercent(),
                initial.mudSpeedPercent() == submitted.mudSpeedPercent()
                        ? currentState.mudSpeedPercent() : submitted.mudSpeedPercent(),
                initial.snowStaminaPercent() == submitted.snowStaminaPercent()
                        ? currentState.snowStaminaPercent() : submitted.snowStaminaPercent(),
                initial.mudStaminaPercent() == submitted.mudStaminaPercent()
                        ? currentState.mudStaminaPercent() : submitted.mudStaminaPercent(),
                initial.slimeSpeedPercent() == submitted.slimeSpeedPercent()
                        ? currentState.slimeSpeedPercent() : submitted.slimeSpeedPercent(),
                initial.lavaSpeedPercent() == submitted.lavaSpeedPercent()
                        ? currentState.lavaSpeedPercent() : submitted.lavaSpeedPercent(),
                initial.tarSpeedPercent() == submitted.tarSpeedPercent()
                        ? currentState.tarSpeedPercent() : submitted.tarSpeedPercent(),
                initial.poisonSpeedPercent() == submitted.poisonSpeedPercent()
                        ? currentState.poisonSpeedPercent() : submitted.poisonSpeedPercent(),
                initial.fluidSpeedControl() == submitted.fluidSpeedControl()
                        ? currentState.fluidSpeedControl() : submitted.fluidSpeedControl());
    }

    private static int readIceSpeed(SettingsReader input, int fallback) {
        int speed = input.number(ICE_SPEED, fallback, 0, IceTuning.MAX_SPEED_PERCENT);
        int level = input.number(LEGACY_ICE_LEVEL, -1, 0, 100);
        int legacy = input.number(LEGACY_ICE_SPEED, -1, 3, 30);
        if (!input.flag(LEGACY_ICE_ENABLED)) return 0;
        if (input.properties.containsKey(ICE_SPEED)) return speed;
        if (!input.properties.containsKey(LEGACY_ICE_LEVEL) && legacy >= 0) {
            level = Math.clamp(1 + Math.round((legacy - 12) * 99.0 / 12), 1, 100);
        }
        if (level < 0) return fallback;
        // Level 0 disabled movement. Levels 1–100 spanned 100–200% of water speed.
        return level == 0 ? 0 : 100 + (int) Math.round((level - 1) * 100.0 / 99);
    }

    private static final class SettingsReader {
        final Properties properties;
        final Set<String> unread;
        final List<Diagnostic> messages = new ArrayList<>();
        int invalid;
        boolean migration;

        SettingsReader(Properties properties) {
            this.properties = properties;
            unread = new TreeSet<>(properties.stringPropertyNames());
        }

        void warn(String message) {
            messages.add(new Diagnostic(Level.WARNING, message.replaceAll("\\p{Cntrl}", "?")));
        }

        void info(String message) {
            migration = true;
            messages.add(new Diagnostic(Level.INFO, message));
        }

        void reportMigration(String key, int previous, int updated) {
            if (previous > 100) info("Migrating '" + key + "' from " + previous + " to " + updated + ".");
        }

        boolean flag(String key) {
            unread.remove(key);
            String value = properties.getProperty(key);
            if (value == null || "true".equalsIgnoreCase(value.strip())) return true;
            if ("false".equalsIgnoreCase(value.strip())) return false;
            invalid++;
            warn("Invalid value '" + value + "' for '" + key + "'. Expected true or false. Using true.");
            return true;
        }

        int number(String key, int fallback, int min, int max) {
            unread.remove(key);
            String value = properties.getProperty(key);
            if (value == null) return fallback;
            try {
                int number = Integer.parseInt(value.strip());
                if (number >= min && number <= max) return number;
            } catch (NumberFormatException ignored) {
                // Out-of-range and non-numeric entries use the same recovery path.
            }
            invalid++;
            warn("Invalid value '" + value + "' for '" + key + "'. Expected an integer in "
                    + min + ".." + max + (fallback < 0 ? ". Ignoring entry." : ". Using " + fallback + "."));
            return fallback;
        }
    }

    public record IceTuning(int acceleration, int speedPercent, int inertia, int rebound, int impactSpin) {
        static final int MAX_SPEED_PERCENT = 200;
        public static final IceTuning DEFAULT = new IceTuning(4, 150, 200, 25, 75);

        public boolean enabled() {
            return speedPercent > 0;
        }
    }

    public record NpcTuning(boolean collisions, int damage) {
        static final int MAX_DAMAGE = 40;
        public static final NpcTuning DEFAULT = new NpcTuning(true, 8);
    }

    public record FallTuning(boolean enabled, int height) {
        static final int MAX_HEIGHT = 8;
        public static final FallTuning DEFAULT = new FallTuning(true, MAX_HEIGHT);
    }

    private static int readLandSpeed(SettingsReader input, int value) {
        int preview = input.number(LEGACY_LAND_PREVIEW, -1, 1, 100);
        int level = input.number(LEGACY_LAND_LEVEL, -1, 0, 100);
        if (!input.flag(LEGACY_LAND_ENABLED)) return 0;
        // The old thrust-based format always wrote ice-max-speed alongside land-speed-percent.
        var properties = input.properties;
        boolean oldFormat = properties.containsKey(LEGACY_ICE_SPEED)
                && !properties.containsKey(LEGACY_ICE_LEVEL) && !properties.containsKey(ICE_SPEED);
        if (value >= 0 && value <= 100 && (!oldFormat || value < 10)) return value;
        if (preview > 0) return preview;
        if (level >= 0) return migrateLandLevel(level);
        if (value < 10) return LandTuning.DEFAULT.speedPercent();
        return migrateLandLevel(value < 100 ? Math.max(1, Math.round((value - 10) * 50f / 90))
                : Math.round(value / 2f));
    }

    private static int migrateLandLevel(int level) {
        // Old levels reached a fixed cap. Match distance travelled per tick at steady sprint.
        // At 50 ms, thrust adds 5 * 1.5 * dt before travel and drag multiplies by exp(-0.85 * dt) after.
        double dt = 0.05;
        double sprintSpeed = 5.0 * 1.5 * dt / (1 - Math.exp(-0.85 * dt));
        double oldSpeed = level == 0 ? 0.8 : 3.0 + (level - 1) / 11.0;
        return Math.min(100, (int) Math.round(100 * oldSpeed / sprintSpeed));
    }

    public record LandTuning(int speedPercent, int staminaPercent) {
        static final int MIN_PERCENT = 0;
        static final int MAX_PERCENT = 200;
        static final int DEFAULT_PERCENT = 100;
        public static final LandTuning DEFAULT = new LandTuning(5, DEFAULT_PERCENT);

        public boolean enabled() {
            return speedPercent > 0;
        }
    }

    public record State(boolean enabled, boolean entityPushing, boolean boatCollisions, IceTuning ice, NpcTuning npc, FallTuning fall, LandTuning land,
                        boolean burnOnLava, int snowSpeedPercent, int mudSpeedPercent,
                        int snowStaminaPercent, int mudStaminaPercent, int slimeSpeedPercent, int lavaSpeedPercent, int tarSpeedPercent,
                        int poisonSpeedPercent, boolean fluidSpeedControl) {
        public boolean controlsFluidSpeed() {
            return enabled && fluidSpeedControl;
        }

        public boolean canBurnOnLava() {
            return enabled && burnOnLava;
        }

        public boolean canDriveOnSnow() {
            return enabled && snowSpeedPercent > 0;
        }

        public boolean canDriveOnMud() {
            return enabled && mudSpeedPercent > 0;
        }

        public boolean canDriveOnIce() {
            return enabled && ice.enabled();
        }

        public boolean canDriveOnLand() {
            return enabled && land.enabled();
        }
    }
}
