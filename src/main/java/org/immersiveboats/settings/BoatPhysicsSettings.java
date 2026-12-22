package org.immersiveboats.settings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;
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
    private static final String LAND_STAMINA = "land-stamina-percent";

    private static final String FLUID_SPEED_CONTROL = "fluid-speed-control";
    private static final String LEGACY_MUD_ENABLED = "boats-on-mud";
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
            LandTuning.DEFAULT, true, 10, 10, 20, 25, 100, true);

    private final Path file;
    private volatile State state = DEFAULTS;
    private boolean migrationPending;

    public BoatPhysicsSettings(Path file) {
        this.file = file;
    }

    public State state() {
        return state;
    }

    public void load() throws IOException {
        if (Files.notExists(file)) {
            return;
        }
        var properties = new Properties();
        try (var input = Files.newInputStream(file)) {
            properties.load(input);
        }
        migrationPending = OBSOLETE.stream().anyMatch(properties::containsKey)
                || readNumber(properties, LAND_SPEED, 0, 101, 200) > 100;
        var defaults = IceTuning.DEFAULT;
        state = new State(!"false".equalsIgnoreCase(properties.getProperty(ENABLED)),
                !"false".equalsIgnoreCase(properties.getProperty(ENTITY_PUSHING)),
                !"false".equalsIgnoreCase(properties.getProperty(BOAT_COLLISIONS)),
                new IceTuning(
                        readNumber(properties, ICE_ACCELERATION, defaults.acceleration(), 1, 15),
                        readIceSpeed(properties, defaults.speedPercent()),
                        readNumber(properties, ICE_INERTIA, defaults.inertia(), 25, 400),
                        readNumber(properties, ICE_REBOUND, defaults.rebound(), 0, 100),
                        readNumber(properties, ICE_IMPACT_SPIN, defaults.impactSpin(), 0, 300)),
                new NpcTuning(!"false".equalsIgnoreCase(properties.getProperty(NPC_COLLISIONS)),
                        "false".equalsIgnoreCase(properties.getProperty(LEGACY_NPC_DAMAGE_ENABLED)) ? 0
                                : readNumber(properties, NPC_DAMAGE, NpcTuning.DEFAULT.damage(), 0, NpcTuning.MAX_DAMAGE)),
                new FallTuning(!"false".equalsIgnoreCase(properties.getProperty(DISMOUNT_ON_FALL)),
                        readNumber(properties, FALL_HEIGHT, FallTuning.DEFAULT.height(), 0, FallTuning.MAX_HEIGHT)),
                new LandTuning(readLandSpeed(properties),
                        readNumber(properties, LAND_STAMINA, LandTuning.DEFAULT.staminaPercent(), LandTuning.MIN_PERCENT, LandTuning.MAX_PERCENT)),
                !"false".equalsIgnoreCase(properties.getProperty(BURN_ON_LAVA)),
                "false".equalsIgnoreCase(properties.getProperty(LEGACY_MUD_ENABLED)) ? 0 :
                        Math.min(100, readNumber(properties, MUD_SPEED, DEFAULTS.mudSpeedPercent(), 0, LandTuning.MAX_PERCENT)),
                readNumber(properties, SLIME_SPEED, DEFAULTS.slimeSpeedPercent(), 0, 100),
                readNumber(properties, LAVA_SPEED, DEFAULTS.lavaSpeedPercent(), 0, 100),
                readNumber(properties, TAR_SPEED, DEFAULTS.tarSpeedPercent(), 0, 100),
                readNumber(properties, POISON_SPEED, DEFAULTS.poisonSpeedPercent(), 0, 100),
                !"false".equalsIgnoreCase(properties.getProperty(FLUID_SPEED_CONTROL)));
    }

    synchronized void saveChanges(State initial, State submitted) throws IOException {
        var updated = mergeChanges(state, initial, submitted);
        if (!migrationPending && state.equals(updated)) {
            return;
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
        properties.setProperty(LAND_STAMINA, Integer.toString(updated.land().staminaPercent()));
        properties.setProperty(FLUID_SPEED_CONTROL, Boolean.toString(updated.fluidSpeedControl()));
        properties.setProperty(MUD_SPEED, Integer.toString(updated.mudSpeedPercent()));
        properties.setProperty(SLIME_SPEED, Integer.toString(updated.slimeSpeedPercent()));
        properties.setProperty(TAR_SPEED, Integer.toString(updated.tarSpeedPercent()));
        properties.setProperty(POISON_SPEED, Integer.toString(updated.poisonSpeedPercent()));
        properties.setProperty(LAVA_SPEED, Integer.toString(updated.lavaSpeedPercent()));
        Files.createDirectories(file.getParent());
        Path temporary = Files.createTempFile(file.getParent(), file.getFileName() + "-", ".tmp");
        try {
            ServerProperties.write(file, temporary, properties, OBSOLETE);
            if (migrationPending && Files.exists(file)) {
                var backup = file.resolveSibling(file.getFileName() + ".bak");
                if (Files.notExists(backup)) Files.copy(file, backup);
            }
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            migrationPending = false;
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
                initial.mudSpeedPercent() == submitted.mudSpeedPercent()
                        ? currentState.mudSpeedPercent() : submitted.mudSpeedPercent(),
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

    private static int readIceSpeed(Properties properties, int fallback) {
        if (properties.containsKey(ICE_SPEED)) {
            return readNumber(properties, ICE_SPEED, fallback, 0, IceTuning.MAX_SPEED_PERCENT);
        }
        if ("false".equalsIgnoreCase(properties.getProperty(LEGACY_ICE_ENABLED))) return 0;
        int level;
        if (properties.containsKey(LEGACY_ICE_LEVEL)) {
            level = readNumber(properties, LEGACY_ICE_LEVEL, -1, 0, 100);
            if (level < 0) return fallback;
        } else {
            // Preserve the original conversion from absolute speed to a level.
            int legacy = readNumber(properties, LEGACY_ICE_SPEED, -1, 3, 30);
            if (legacy < 0) return fallback;
            level = Math.clamp(1 + Math.round((legacy - 12) * 99.0 / 12), 1, 100);
        }
        // Level 0 disabled movement. Levels 1–100 spanned 100–200% of water speed.
        return level == 0 ? 0 : 100 + (int) Math.round((level - 1) * 100.0 / 99);
    }

    private static int readNumber(Properties properties, String key, int fallback, int min, int max) {
        String value = properties.getProperty(key);
        if (value != null) {
            try {
                int number = Integer.parseInt(value.strip());
                if (number >= min && number <= max) {
                    return number;
                }
            } catch (NumberFormatException ignored) {
                // Use the default if the saved value could not be read.
            }
        }
        return fallback;
    }

    public record IceTuning(int acceleration, int speedPercent, int inertia, int rebound, int impactSpin) {
        static final int MAX_SPEED_PERCENT = 200;
        public static final IceTuning DEFAULT = new IceTuning(4, 167, 200, 25, 75);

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

    private static int readLandSpeed(Properties properties) {
        if ("false".equalsIgnoreCase(properties.getProperty(LEGACY_LAND_ENABLED))) return 0;
        // The old thrust-based format always wrote ice-max-speed alongside land-speed-percent.
        boolean oldFormat = properties.containsKey(LEGACY_ICE_SPEED)
                && !properties.containsKey(LEGACY_ICE_LEVEL) && !properties.containsKey(ICE_SPEED);
        int value = readNumber(properties, LAND_SPEED, -1, 0, 200);
        if (value >= 0 && value <= 100 && (!oldFormat || value < 10)) return value;
        int preview = readNumber(properties, LEGACY_LAND_PREVIEW, -1, 1, 100);
        if (preview > 0) return preview;
        int level = readNumber(properties, LEGACY_LAND_LEVEL, -1, 0, 100);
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
        static final int MIN_PERCENT = 10;
        static final int MAX_PERCENT = 200;
        static final int DEFAULT_PERCENT = 100;
        public static final LandTuning DEFAULT = new LandTuning(5, DEFAULT_PERCENT);

        public boolean enabled() {
            return speedPercent > 0;
        }
    }

    public record State(boolean enabled, boolean entityPushing, boolean boatCollisions, IceTuning ice, NpcTuning npc, FallTuning fall, LandTuning land,
                        boolean burnOnLava, int mudSpeedPercent, int slimeSpeedPercent, int lavaSpeedPercent, int tarSpeedPercent,
                        int poisonSpeedPercent, boolean fluidSpeedControl) {
        public boolean controlsFluidSpeed() {
            return enabled && fluidSpeedControl;
        }

        public boolean canBurnOnLava() {
            return enabled && burnOnLava;
        }

        public boolean canDriveOnMud() {
            return controlsFluidSpeed() && mudSpeedPercent > 0;
        }

        public boolean canDriveOnIce() {
            return enabled && ice.enabled();
        }

        public boolean canDriveOnLand() {
            return enabled && land.enabled();
        }
    }
}
