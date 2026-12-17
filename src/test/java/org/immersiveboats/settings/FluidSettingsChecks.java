package org.immersiveboats.settings;

import org.immersiveboats.settings.BoatPhysicsSettings.FluidTuning;
import org.immersiveboats.settings.BoatPhysicsSettings.State;

import java.io.IOException;
import java.nio.file.Files;

public final class FluidSettingsChecks {
    public static void verify() throws IOException {
        var file = Files.createTempFile("boat-settings-", ".properties");
        try {
            for (boolean physics : new boolean[]{false, true}) {
                for (boolean lava : new boolean[]{false, true}) {
                    Files.writeString(file, "enhanced-physics=" + physics + "\nboats-burn-on-lava=" + lava);
                    var config = new BoatPhysicsSettings(file);
                    config.load();
                    if (config.state().canBurnOnLava() != (physics && lava) || config.state().burnOnLava() != lava) {
                        throw new AssertionError("Physics must gate ignition without changing the saved lava preference.");
                    }
                }
            }
            Files.writeString(file, "boats-on-slime=false\nslime-speed-percent=35\nlava-speed-percent=25\nboats-on-land=false\nland-speed-percent=75\n");
            var settings = new BoatPhysicsSettings(file);
            settings.load();
            var initial = settings.state();
            if (!initial.canDriveOnMud()
                    || initial.mud().speedPercent() != 75 || initial.slimeSpeedPercent() != 35 || initial.lavaSpeedPercent() != 25) {
                throw new AssertionError("Existing servers should retain the wet mud speed.");
            }
            // Two admins open the same settings, then edit different fields.
            settings.saveChanges(initial, withMud(initial, new FluidTuning(false, 75)));
            settings.saveChanges(initial, withMud(initial, new FluidTuning(true, 120)));
            var reloaded = new BoatPhysicsSettings(file);
            reloaded.load();
            if (Files.readString(file).contains("boats-on-slime")
                    || !reloaded.state().equals(withMud(initial, new FluidTuning(false, 120)))) {
                throw new AssertionError("Each fluid setting must persist independently.");
            }
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private static State withMud(State state, FluidTuning mud) {
        return new State(state.enabled(), state.ice(), state.npc(), state.fall(), state.land(),
                state.burnOnLava(), mud, state.slimeSpeedPercent(), state.lavaSpeedPercent());
    }
}
