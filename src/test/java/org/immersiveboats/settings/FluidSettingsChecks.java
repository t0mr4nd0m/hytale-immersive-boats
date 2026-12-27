package org.immersiveboats.settings;

import org.immersiveboats.settings.BoatPhysicsSettings.State;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Level;

public final class FluidSettingsChecks {
    private static void verifyLandSpeed(Path file) throws IOException {
        var defaults = BoatPhysicsSettings.DEFAULTS;
        var partial = new BoatPhysicsSettings(file);
        partial.load();
        if (defaults.land().speedPercent() != 5 || !partial.state().land().equals(defaults.land())) {
            throw new AssertionError("Missing land speed must use the slow default.");
        }
        for (int[] pair : new int[][]{{0, 9}, {1, 33}, {50, 83}, {100, 100}}) {
            Files.writeString(file, "land-speed-level=" + pair[0] + "\n");
            partial.load();
            var before = partial.state();
            partial.saveChanges(before, before);
            partial.load();
            if (before.land().speedPercent() != pair[1] || !before.equals(partial.state())
                    || !Files.readAllLines(file).contains("land-speed-percent=" + pair[1])
                    || Files.readString(file).contains("land-speed-level")) {
                throw new AssertionError("Land level must migrate permanently: " + pair[0]);
            }
        }
        for (int percent : new int[]{0, 1, 5, 75, 100}) {
            Files.writeString(file, "land-speed-percent=" + percent + "\nland-speed-level=50\n");
            partial.load();
            var before = partial.state();
            partial.saveChanges(before, withMud(before, 20));
            partial.load();
            var saved = Files.readString(file);
            if (before.canDriveOnLand() != (percent > 0) || partial.state().canDriveOnLand() != (percent > 0)
                    || partial.state().land().speedPercent() != percent
                    || !saved.contains("land-speed-percent=" + percent)
                    || saved.contains("land-speed-level") || saved.contains("land-water-speed-percent")) {
                throw new AssertionError("Water-relative land speed must persist under its canonical key.");
            }
        }
        if (defaults.slimeSpeedPercent() != 10 || defaults.mudSpeedPercent() != 10
                || defaults.lavaSpeedPercent() != 20 || defaults.tarSpeedPercent() != 25 || defaults.poisonSpeedPercent() != 100) {
            throw new AssertionError("Unexpected default fluid speeds.");
        }
        Files.writeString(file, "ice-max-speed=20\nland-speed-percent=75\n");
        partial.load();
        if (partial.state().land().speedPercent() != 69) {
            throw new AssertionError("Legacy land speed must keep its original conversion.");
        }
        if (partial.state().mudSpeedPercent() != 10 || partial.state().slimeSpeedPercent() != 10
                || partial.state().lavaSpeedPercent() != 20 || partial.state().tarSpeedPercent() != 25
                || partial.state().poisonSpeedPercent() != 100) {
            throw new AssertionError("Missing fluid speeds must use defaults independently of land speed.");
        }
    }

    private static void verifyIgnitionSettings(Path file) throws IOException {
        for (boolean physics : new boolean[]{false, true}) {
            for (boolean lava : new boolean[]{false, true}) {
                Files.writeString(file, "enhanced-physics=" + physics + "\nboats-burn-on-lava=" + lava);
                var config = new BoatPhysicsSettings(file);
                config.load();
                if (config.state().canBurnOnLava() != (physics && lava) || config.state().burnOnLava() != lava) {
                    throw new AssertionError("Physics must gate ignition without changing the saved lava preference.");
                }
                var state = config.state();
                if (!state.entityPushing() || !state.boatCollisions()) {
                    throw new AssertionError("Existing servers should allow pushing and boat collisions by default.");
                }
                var changed = withCollisionSettings(state, physics, lava, lava ? 1 : 100);
                config.saveChanges(state, changed);
                config.load();
                if (!config.state().equals(changed)) {
                    throw new AssertionError("Pushing, boat collisions and lava speed must persist independently of ignition and physics.");
                }
            }
        }
    }

    private static void verifyFluidMigration(Path file) throws IOException {
        for (boolean enabled : new boolean[]{true, false}) {
            Files.writeString(file, "boats-on-mud=" + enabled + "\nmud-speed-percent=75\n"
                    + "slime-speed-percent=0\nlava-speed-percent=0\ntar-speed-percent=0\npoison-speed-percent=0\n");
            var settings = new BoatPhysicsSettings(file);
            settings.load();
            var migrated = settings.state();
            if (migrated.mudSpeedPercent() != (enabled ? 75 : 0) || migrated.canDriveOnMud() != enabled
                    || migrated.slimeSpeedPercent() != 0 || migrated.lavaSpeedPercent() != 0 || migrated.tarSpeedPercent() != 0
                    || migrated.poisonSpeedPercent() != 0) {
                throw new AssertionError("Legacy mud permission and zero fluid speeds must be respected.");
            }
            settings.saveChanges(migrated, migrated);
            settings.load();
            if (Files.readString(file).contains("boats-on-mud") || !settings.state().equals(migrated)) {
                throw new AssertionError("Saving migrated settings must remove the old flag and preserve speeds.");
            }
        }
    }

    private static void verifyIceSpeed(Path file) throws IOException {
        checkIceSpeed(file, "", 150);
        checkIceSpeed(file, "ice-max-speed-level=0", 0);
        checkIceSpeed(file, "ice-max-speed-level=1", 100);
        checkIceSpeed(file, "ice-max-speed-level=50", 149);
        checkIceSpeed(file, "ice-max-speed-level=67", 167);
        checkIceSpeed(file, "ice-max-speed-level=100", 200);
        checkIceSpeed(file, "ice-max-speed=20", 167);
        checkIceSpeed(file, "ice-max-speed=20\nboats-on-ice=false", 0);
        checkIceSpeed(file, "ice-max-speed-level=67\nice-speed-percent=35", 35);
        checkIceSpeed(file, "ice-speed-percent=-1", 150);
        checkIceSpeed(file, "ice-speed-percent=201", 150);
        for (int percent : new int[]{0, 1, 50, 100, 150, 167, 200}) {
            checkIceSpeed(file, "ice-speed-percent=" + percent, percent);
        }
    }

    private static void checkIceSpeed(Path file, String properties, int expected) throws IOException {
        Files.writeString(file, properties);
        var settings = new BoatPhysicsSettings(file);
        settings.load();
        var state = settings.state();
        if (state.ice().speedPercent() != expected || state.canDriveOnIce() != (expected > 0)) {
            throw new AssertionError("Unexpected ice speed for " + properties);
        }
        settings.saveChanges(state, state);
        if (Files.readString(file).contains("ice-max-speed")) {
            throw new AssertionError("Legacy ice speed must migrate even on an unchanged save");
        }
        settings.saveChanges(state, withMud(state, 20));
        settings.load();
        if (!settings.state().ice().equals(state.ice()) || !Files.readAllLines(file).contains("ice-speed-percent=" + expected)) {
            throw new AssertionError("Ice speed must survive saving and reloading " + properties);
        }
    }

    private static void verifyMovementMigration(Path file) throws IOException {
        var settings = new BoatPhysicsSettings(file);
        for (boolean ice : new boolean[]{true, false}) {
            for (boolean land : new boolean[]{true, false}) {
                Files.writeString(file, "boats-on-ice=" + ice + "\nboats-on-land=" + land
                        + "\nice-max-speed-level=42\nland-speed-percent=17\nland-stamina-percent=140\n"
                        + "ice-acceleration=9\nice-inertia=130\nice-rebound=18\nice-impact-spin=50\n"
                        + "dismount-on-fall=true\ndismount-fall-height=0\n");
                settings.load();
                var state = settings.state();
                if (state.canDriveOnIce() != ice || state.canDriveOnLand() != land
                        || !state.ice().equals(new BoatPhysicsSettings.IceTuning(9, ice ? 141 : 0, 130, 18, 50))
                        || state.land().speedPercent() != (land ? 17 : 0) || state.land().staminaPercent() != 140
                        || !state.fall().enabled() || state.fall().height() != 0) {
                    throw new AssertionError("Unexpected migration for ice=" + ice + ", land=" + land);
                }
                settings.saveChanges(state, state);
                String saved = Files.readString(file);
                settings.load();
                if (saved.contains("boats-on-ice") || saved.contains("boats-on-land") || !settings.state().equals(state)) {
                    throw new AssertionError("Movement settings must survive removal of both switches");
                }
            }
        }
        Files.writeString(file, "boats-on-land=false\nland-speed-level=50\nice-max-speed=20\n");
        settings.load();
        if (settings.state().canDriveOnLand() || settings.state().ice().speedPercent() != 167) {
            throw new AssertionError("Legacy land switch must override speed levels without changing ice speed");
        }
    }

    private static void verifyNpcDamage(Path file) throws IOException {
        checkNpcDamage(file, "", true, 8);
        checkNpcDamage(file, "npc-damage=0\n", true, 0);
        checkNpcDamage(file, "npc-damage-enabled=false\nnpc-damage=22\n", true, 0);
        checkNpcDamage(file, "npc-damage-enabled=true\nnpc-damage=40\n", true, 40);
        checkNpcDamage(file, "npc-collisions=false\nnpc-damage=13\n", false, 13);
    }

    private static void checkNpcDamage(Path file, String properties, boolean collisions, int damage) throws IOException {
        Files.writeString(file, properties);
        var settings = new BoatPhysicsSettings(file);
        settings.load();
        var initial = settings.state();
        if (initial.npc().collisions() != collisions || initial.npc().damage() != damage) {
            throw new AssertionError("Unexpected NPC settings for " + properties);
        }
        settings.saveChanges(initial, initial);
        if (Files.readString(file).contains("npc-damage-enabled")) {
            throw new AssertionError("Saving must remove the legacy damage switch");
        }
        settings.saveChanges(initial, withMud(initial, 25));
        settings.load();
        if (!settings.state().npc().equals(initial.npc())) {
            throw new AssertionError("Saving unrelated changes must preserve NPC settings");
        }
    }

    private static void verifyPreservation(Path file) throws IOException {
        var backup = file.resolveSibling(file.getFileName() + ".bak");
        String custom = "# Configuración local\n! keep this\n";
        String original = custom + "boats-on-land=false\nland-speed-level=50\n";
        Files.writeString(file, original);
        var settings = new BoatPhysicsSettings(file);
        settings.load();
        settings.saveChanges(settings.state(), settings.state());
        if (!Files.readString(backup).equals(original) || !Files.readString(file).startsWith(custom)
                || !Files.readAllLines(file).contains("land-speed-percent=0")) {
            throw new AssertionError("Migration lost comments or the original backup");
        }
        custom = custom.replace("\n", "\r\n");
        Files.writeString(file, custom + "ice-max-speed-level=50\r\n");
        settings.load();
        settings.saveChanges(settings.state(), settings.state());
        settings.saveChanges(settings.state(), withMud(settings.state(), 30));
        if (!Files.readString(backup).equals(original) || !Files.readString(file).startsWith(custom)
                || !Files.readAllLines(file).contains("mud-speed-percent=30")) {
            throw new AssertionError("Later saves must preserve comments and the first backup");
        }
    }

    private static void verifyInvalidProperties(Path file) throws IOException {
        var settings = new BoatPhysicsSettings(file);
        var backup = file.resolveSibling(file.getFileName() + ".bak");
        var extra = file.resolveSibling(file.getFileName() + ".bak.1");
        String invalid = """
                # Configuración\r
                enhanced-physics=false\r
                ice-speed-percent=150\r
                npc-damage=\\uZZZZ\r
                mud-speed-percent=25\r
                """;
        Files.writeString(file, invalid);
        var messages = settings.load();
        var state = settings.state();
        if (settings.loadFailed() || !settings.recoveryPending() || settings.warningCount() != 1
                || messages.size() != 1 || messages.getFirst().level() != Level.WARNING
                || !messages.getFirst().message().contains("line 4")
                || state.enabled() || state.ice().speedPercent() != 150 || state.npc().damage() != 8
                || state.mudSpeedPercent() != 25 || !Files.readString(file).equals(invalid) || Files.exists(backup)) {
            throw new AssertionError("Only the damaged entry should be skipped: " + messages);
        }

        // A failed backup must leave the original, in-memory state and warning intact.
        Files.createDirectory(backup);
        try {
            assertSaveRejected(settings, file, invalid);
            if (!settings.recoveryPending()) throw new AssertionError("Failed repair cleared the warning");
        } finally {
            Files.delete(backup);
        }
        settings.saveChanges(state, state);
        if (!Files.readString(backup).equals(invalid) || settings.recoveryPending() || settings.warningCount() != 0
                || !Files.readString(file).startsWith("# Configuración\r\n")
                || !Files.readAllLines(file).contains("npc-damage=8")
                || !settings.load().isEmpty() || !settings.state().equals(state)) {
            throw new AssertionError("Saving without changes must repair and back up the file");
        }

        String custom = "! keep this\ncustom\\ key=one\\\n  two\n";
        String mixed = custom + "npc-damage=13\nnpc-damage=\\\n  \\uZZZZ\nbad\\u12=foo\nmud-speed-percent=42\n";
        Files.writeString(file, mixed);
        try {
            settings.load();
            if (settings.warningCount() != 3 || settings.state().npc().damage() != 13
                    || settings.state().mudSpeedPercent() != 42) {
                throw new AssertionError("Damaged keys and continuations must not hide valid entries");
            }
            settings.saveChanges(settings.state(), withMud(settings.state(), 30));
            if (!Files.readString(backup).equals(invalid) || !Files.readString(extra).equals(mixed)
                    || !Files.readString(file).startsWith("! keep this\n") || settings.recoveryPending()
                    || settings.warningCount() != 0 || !settings.load().isEmpty()
                    || settings.recoveryPending() || settings.state().mudSpeedPercent() != 30) {
                throw new AssertionError("Repair must keep earlier backups, comments and user edits");
            }
        } finally {
            Files.deleteIfExists(extra);
            Files.deleteIfExists(backup);
        }

        Files.writeString(file, invalid);
        assertSaveRejected(settings, file, invalid);
        settings.load();
        Files.writeString(file, "mud-speed-percent=33\n");
        assertSaveRejected(settings, file, "mud-speed-percent=33\n");

        var directory = Files.createTempDirectory("boat-unreadable-");
        try {
            var unreadable = new BoatPhysicsSettings(directory);
            try {
                unreadable.load();
                throw new AssertionError("A directory cannot be loaded as settings");
            } catch (IOException expected) {
                if (!unreadable.loadFailed() || unreadable.recoveryPending()) throw new AssertionError(expected);
            }
            try {
                unreadable.saveChanges(unreadable.state(), withMud(unreadable.state(), 30));
                throw new AssertionError("Access failures must still block writes");
            } catch (IOException expected) {
                if (!Files.isDirectory(directory)) throw new AssertionError(expected);
            }
        } finally {
            Files.delete(directory);
        }
    }

    private static void assertSaveRejected(BoatPhysicsSettings settings, Path file, String original) throws IOException {
        var before = settings.state();
        try {
            settings.saveChanges(before, withMud(before, 31));
            throw new AssertionError("Unexpected overwrite of unread server settings");
        } catch (IOException expected) {
            if (!settings.state().equals(before) || !Files.readString(file).equals(original)) {
                throw new AssertionError("Failed save changed server settings");
            }
        }
    }

    private static void verifyMudBackup(Path file) throws IOException {
        var backup = file.resolveSibling(file.getFileName() + ".bak");
        for (int speed : new int[]{100, 101, 150, 200}) {
            String original = "mud-speed-percent=" + speed + "\n";
            Files.writeString(file, original);
            var settings = new BoatPhysicsSettings(file);
            settings.load();
            settings.saveChanges(settings.state(), settings.state());
            if (speed == 100 ? Files.exists(backup) : !Files.readString(backup).equals(original)) {
                throw new AssertionError("Incorrect mud migration backup for " + speed);
            }
            if (!Files.readAllLines(file).contains("mud-speed-percent=100")) {
                throw new AssertionError("Mud speed was not normalized on disk");
            }
            Files.deleteIfExists(backup);
        }
    }

    private static void verifyMixedSwitches(Path file) throws IOException {
        for (boolean enabled : new boolean[]{false, true}) {
            Files.writeString(file, "boats-on-ice=" + enabled + "\nice-speed-percent=150\n"
                    + "boats-on-land=" + enabled + "\nland-speed-percent=50\n"
                    + "boats-on-mud=" + enabled + "\nmud-speed-percent=75\n"
                    + "npc-damage-enabled=" + enabled + "\nnpc-damage=12\n");
            var settings = new BoatPhysicsSettings(file);
            settings.load();
            var state = settings.state();
            if (state.ice().speedPercent() != (enabled ? 150 : 0)
                    || state.land().speedPercent() != (enabled ? 50 : 0)
                    || state.mudSpeedPercent() != (enabled ? 75 : 0)
                    || state.npc().damage() != (enabled ? 12 : 0)) {
                throw new AssertionError("Legacy switches must take precedence when disabled");
            }
            settings.saveChanges(state, state);
            settings.load();
            String saved = Files.readString(file);
            if (!settings.state().equals(state) || saved.contains("boats-on-") || saved.contains("npc-damage-enabled")) {
                throw new AssertionError("Mixed settings did not migrate permanently");
            }
        }
    }

    private static void verifyDiagnostics(Path file) throws IOException {
        var settings = new BoatPhysicsSettings(file);
        var backup = file.resolveSibling(file.getFileName() + ".bak");
        Files.writeString(file, "enhanced-physics= FaLsE  \nice-speed-percent=126\n");
        if (!settings.load().isEmpty() || settings.state().enabled() || settings.warningCount() != 0) {
            throw new AssertionError("Missing settings and valid mixed-case booleans should be silent");
        }

        String original = "npc-damage=B\nland-speed-percent=200\ninvented-property=true\nice-speed-percent=126\n";
        Files.writeString(file, original);
        var messages = settings.load();
        var state = settings.state();
        if (settings.warningCount() != 2 || messages.size() != 3 || state.npc().damage() != 8
                || state.land().speedPercent() != 100 || state.ice().speedPercent() != 126
                || messages.stream().noneMatch(m -> m.level() == Level.WARNING && m.message().contains("npc-damage")
                        && m.message().contains("'B'") && m.message().contains("0..40") && m.message().contains("8"))
                || messages.stream().noneMatch(m -> m.level() == Level.WARNING && m.message().contains("invented-property"))
                || messages.stream().noneMatch(m -> m.level() == Level.INFO && m.message().contains("200 to 100"))
                || !Files.readString(file).equals(original) || Files.exists(backup)) {
            throw new AssertionError("Expected two warnings and a separate migration notice: " + messages);
        }
        settings.saveChanges(state, state);
        if (settings.warningCount() != 0 || !Files.readString(backup).equals(original)
                || !Files.readAllLines(file).contains("npc-damage=8")
                || Files.readString(file).contains("invented-property")
                || !settings.load().isEmpty() || settings.warningCount() != 0 || !settings.state().equals(state)) {
            throw new AssertionError("Saving should repair invalid values and remove unknown keys");
        }
        var extra = file.resolveSibling(file.getFileName() + ".bak.1");
        String unknownOnly = "# keep\ncustom\\ key : multi\\\n  line\nother=42\nother=43\n";
        Files.writeString(file, unknownOnly);
        try {
            if (settings.load().size() != 2 || !Files.readString(file).equals(unknownOnly)) {
                throw new AssertionError("Loading must warn once per unknown key without editing the file");
            }
            settings.saveChanges(settings.state(), settings.state());
            String cleaned = Files.readString(file);
            if (!Files.readString(backup).equals(original) || !Files.readString(extra).equals(unknownOnly)
                    || !cleaned.startsWith("# keep\n") || cleaned.contains("custom") || cleaned.contains("  line")
                    || cleaned.contains("other=") || settings.warningCount() != 0 || !settings.load().isEmpty()) {
                throw new AssertionError("Unknown keys alone must trigger backup and cleanup without edits");
            }
        } finally {
            Files.deleteIfExists(extra);
            Files.deleteIfExists(backup);
        }
        settings.saveChanges(settings.state(), settings.state());
        if (Files.exists(backup)) throw new AssertionError("A clean file should not trigger another backup");

        original = "enhanced-physics=potato\nnpc-damage=-500\nice-inertia=999999\nlava-speed-percent=\n";
        Files.writeString(file, original);
        if (settings.load().size() != 4 || settings.warningCount() != 4
                || !settings.state().equals(BoatPhysicsSettings.DEFAULTS)) {
            throw new AssertionError("Invalid booleans, ranges and empty values must warn and use defaults");
        }
        settings.saveChanges(settings.state(), settings.state());
        if (settings.warningCount() != 0 || !Files.readString(backup).equals(original)
                || !settings.load().isEmpty() || !settings.state().equals(BoatPhysicsSettings.DEFAULTS)) {
            throw new AssertionError("Saving without edits must back up and repair invalid settings");
        }
        Files.delete(backup);
        Files.writeString(file, "boats-on-ice=false\nice-speed-percent=150\n");
        var legacy = settings.load();
        if (legacy.size() != 1 || legacy.getFirst().level() != Level.INFO || settings.warningCount() != 0) {
            throw new AssertionError("Obsolete switches should produce information only");
        }
    }

    private static void verifySnowSpeed(Path file) throws IOException {
        var settings = new BoatPhysicsSettings(file);
        Files.writeString(file, "fluid-speed-control=false\nland-speed-percent=0\nmud-speed-percent=0\n");
        if (!settings.load().isEmpty() || settings.state().snowSpeedPercent() != 50 || !settings.state().canDriveOnSnow()) {
            throw new AssertionError("Older files must default to independent 50% snow movement");
        }
        for (int speed : new int[]{-1, 0, 1, 50, 100, 101}) {
            Files.writeString(file, "snow-speed-percent=" + speed + "\n");
            boolean valid = speed >= 0 && speed <= 100;
            if (settings.load().size() != (valid ? 0 : 1)) throw new AssertionError("Unexpected snow warning");
            var before = settings.state();
            settings.saveChanges(before, withMud(before, 20));
            if (!settings.load().isEmpty() || settings.state().snowSpeedPercent() != (valid ? speed : 50)
                    || settings.state().canDriveOnSnow() == (speed == 0)) {
                throw new AssertionError("Incorrect snow speed after saving " + speed);
            }
        }
    }

    private static void verifyGroundStamina(Path file) throws IOException {
        var settings = new BoatPhysicsSettings(file);
        Files.writeString(file, "");
        settings.load();
        var defaults = settings.state();
        if (defaults.land().staminaPercent() != 100 || defaults.snowStaminaPercent() != 0 || defaults.mudStaminaPercent() != 0) {
            throw new AssertionError("Existing worlds should require sprint only on land");
        }
        Files.writeString(file, "land-stamina-percent=0\nsnow-stamina-percent=1\nmud-stamina-percent=200\n");
        if (!settings.load().isEmpty()) throw new AssertionError("Valid ground stamina costs must load silently");
        var custom = settings.state();
        if (custom.land().staminaPercent() != 0 || custom.snowStaminaPercent() != 1 || custom.mudStaminaPercent() != 200) {
            throw new AssertionError("Ground stamina settings must be independent");
        }
        settings.saveChanges(custom, defaults);
        settings.saveChanges(defaults, custom);
        settings.saveChanges(defaults, withMud(defaults, 25));
        settings.load();
        if (!settings.state().equals(withMud(custom, 25))) throw new AssertionError("An unrelated edit lost stamina settings");
        Files.writeString(file, "land-stamina-percent=-1\nsnow-stamina-percent=201\nmud-stamina-percent=x\n");
        if (settings.load().size() != 3 || !settings.state().equals(defaults)) {
            throw new AssertionError("Invalid costs must warn and fall back to each surface's default");
        }
    }

    public static void verify() throws IOException {
        var file = Files.createTempFile("boat-settings-", ".properties");
        try {
            verifyInvalidProperties(file);
            verifyDiagnostics(file);
            verifyMudBackup(file);
            verifyPreservation(file);
            verifyMixedSwitches(file);
            Files.writeString(file, "");
            verifyLandSpeed(file);
            verifyMovementMigration(file);
            verifyIceSpeed(file);
            verifyIgnitionSettings(file);
            verifyFluidMigration(file);
            verifyNpcDamage(file);
            verifySnowSpeed(file);
            verifyGroundStamina(file);
            Files.writeString(file, "boats-on-slime=false\nslime-speed-percent=35\nlava-speed-percent=45\nboats-on-land=false\nmud-speed-percent=75\n");
            var settings = new BoatPhysicsSettings(file);
            settings.load();
            var initial = settings.state();
            if (!initial.canDriveOnMud()
                    || initial.mudSpeedPercent() != 75 || initial.slimeSpeedPercent() != 35 || initial.lavaSpeedPercent() != 45) {
                throw new AssertionError("Existing servers should retain the wet mud speed.");
            }
            if (!initial.controlsFluidSpeed()) {
                throw new AssertionError("Existing servers should keep custom fluid speed control by default.");
            }
            var vanilla = new State(initial.enabled(), initial.entityPushing(), initial.boatCollisions(), initial.ice(), initial.npc(), initial.fall(), initial.land(),
                    initial.burnOnLava(), initial.snowSpeedPercent(), initial.mudSpeedPercent(),
                    initial.snowStaminaPercent(), initial.mudStaminaPercent(), initial.slimeSpeedPercent(), initial.lavaSpeedPercent(),
                    initial.tarSpeedPercent(), initial.poisonSpeedPercent(), false);
            settings.saveChanges(initial, vanilla);
            settings.load();
            if (!settings.state().equals(vanilla) || settings.state().controlsFluidSpeed()
                    || !settings.state().canDriveOnMud() || !settings.state().canBurnOnLava()) {
                throw new AssertionError("Native fluid control must preserve speeds, mud movement and lava ignition.");
            }
            settings.saveChanges(vanilla, initial);
            settings.load();
            if (!settings.state().equals(initial)) {
                throw new AssertionError("Re-enabling speed control should restore all saved speeds.");
            }
            var fluidsChanged = new State(initial.enabled(), initial.entityPushing(), initial.boatCollisions(), initial.ice(), initial.npc(), initial.fall(), initial.land(),
                    initial.burnOnLava(), initial.snowSpeedPercent(), initial.mudSpeedPercent(),
                    initial.snowStaminaPercent(), initial.mudStaminaPercent(), initial.slimeSpeedPercent(), initial.lavaSpeedPercent(), 37, 62, initial.fluidSpeedControl());
            settings.saveChanges(initial, fluidsChanged);
            // Two admins open the same settings, then edit different fields.
            settings.saveChanges(initial, withMud(initial, 0));
            settings.saveChanges(initial, withMud(initial, 1));
            var reloaded = new BoatPhysicsSettings(file);
            reloaded.load();
            if (Files.readString(file).contains("boats-on-slime")
                    || !reloaded.state().equals(withMud(fluidsChanged, 1))) {
                throw new AssertionError("Each fluid setting must persist independently.");
            }
            Files.writeString(file, "land-speed-percent=75\nmud-speed-percent=120\n");
            reloaded.load();
            if (reloaded.state().mudSpeedPercent() != 100) {
                throw new AssertionError("Legacy mud speeds above 100% should be capped.");
            }
        } finally {
            Files.deleteIfExists(file.resolveSibling(file.getFileName() + ".bak"));
            Files.deleteIfExists(file);
        }
    }

    private static State withCollisionSettings(State state, boolean pushing, boolean collisions, int lavaSpeed) {
        return new State(state.enabled(), pushing, collisions, state.ice(), state.npc(), state.fall(), state.land(),
                state.burnOnLava(), state.snowSpeedPercent(), state.mudSpeedPercent(),
                state.snowStaminaPercent(), state.mudStaminaPercent(), state.slimeSpeedPercent(), lavaSpeed, state.tarSpeedPercent(),
                state.poisonSpeedPercent(), state.fluidSpeedControl());
    }

    private static State withMud(State state, int mud) {
        return new State(state.enabled(), state.entityPushing(), state.boatCollisions(), state.ice(), state.npc(), state.fall(), state.land(),
                state.burnOnLava(), state.snowSpeedPercent(), mud,
                state.snowStaminaPercent(), state.mudStaminaPercent(), state.slimeSpeedPercent(), state.lavaSpeedPercent(), state.tarSpeedPercent(),
                state.poisonSpeedPercent(), state.fluidSpeedControl());
    }
}
