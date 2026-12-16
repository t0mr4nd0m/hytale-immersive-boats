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
            Files.writeString(file, "boats-on-land=false\nland-speed-percent=75\n");
            var settings = new BoatPhysicsSettings(file);
            settings.load();
            var initial = settings.state();
            if (!initial.canDriveOnMud() || !initial.canDriveOnSlime()
                    || initial.mud().speedPercent() != 75 || initial.slime().speedPercent() != 50) {
                throw new AssertionError("Existing servers should retain both fluid speeds.");
            }
            // Two admins open the same settings, then edit different fields.
            settings.saveChanges(initial, withFluids(initial, new FluidTuning(false, 75), new FluidTuning(true, 35)));
            settings.saveChanges(initial, withFluids(initial, new FluidTuning(true, 120), new FluidTuning(false, 50)));
            var reloaded = new BoatPhysicsSettings(file);
            reloaded.load();
            if (!reloaded.state().equals(withFluids(initial, new FluidTuning(false, 120), new FluidTuning(false, 35)))) {
                throw new AssertionError("Each fluid setting must persist independently.");
            }
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private static State withFluids(State state, FluidTuning mud, FluidTuning slime) {
        return new State(state.enabled(), state.ice(), state.npc(), state.fall(), state.land(),
                state.burnOnLava(), mud, slime);
    }
}
