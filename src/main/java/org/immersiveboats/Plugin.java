package org.immersiveboats;

import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;

import org.immersiveboats.boat.BoatBurnSystem;
import org.immersiveboats.boat.BoatCameraSystem;
import org.immersiveboats.boat.BoatDebugSystem;
import org.immersiveboats.boat.BoatDismountSystem;
import org.immersiveboats.boat.BoatHullRefreshSystem;
import org.immersiveboats.boat.BoatInertiaSystem;
import org.immersiveboats.boat.BoatKnockdownSystem;
import org.immersiveboats.boat.BoatPickupSystem;
import org.immersiveboats.boat.BoatRiderEquipmentSystem;
import org.immersiveboats.boat.BoatWakeSystem;
import org.immersiveboats.boat.LocalBoatControls;
import org.immersiveboats.settings.BoatPhysicsSettings;
import org.immersiveboats.settings.BoatPlayerSettings;
import org.immersiveboats.settings.BoatSettingsCommand;

import java.io.IOException;
import java.util.logging.Level;
import javax.annotation.Nonnull;

@SuppressWarnings("unused")
public class Plugin extends JavaPlugin {
    private BoatPhysicsSettings physics;

    public Plugin(@Nonnull JavaPluginInit init) {
        super(init);
    }

    @Override
    protected void setup() {
        var playerSettings = new BoatPlayerSettings(getDataDirectory());
        try {
            playerSettings.load();
        } catch (IOException | IllegalArgumentException e) {
            getLogger().at(Level.WARNING).withCause(e).log("Could not load all player boat settings");
        }
        physics = new BoatPhysicsSettings(getDataDirectory().resolve("server.properties"));
        try {
            for (var diagnostic : physics.load()) {
                getLogger().at(diagnostic.level()).log("server.properties: %s", diagnostic.message());
            }
        } catch (IOException | IllegalArgumentException e) {
            getLogger().at(Level.WARNING).withCause(e).log("Could not load server boat physics settings");
        }
        var registry = getEntityStoreRegistry();
        var wakeState = registry.registerComponent(BoatWakeSystem.WakeState.class, BoatWakeSystem.WakeState::new);
        var inertia = registry.registerComponent(BoatInertiaSystem.Inertia.class, BoatInertiaSystem.Inertia::new);
        var pendingKnockdown = registry.registerComponent(BoatKnockdownSystem.Pending.class,
                BoatKnockdownSystem.Pending::new);
        // Hytale resolves the inertia system's dependency on the wake system at registration time.
        var wake = new BoatWakeSystem(wakeState, playerSettings);
        registry.registerSystem(wake);
        var inertiaSystem = new BoatInertiaSystem(inertia, pendingKnockdown, physics, wake);
        registry.registerSystem(inertiaSystem);
        registry.registerSystem(new BoatHullRefreshSystem(inertia));
        registry.registerSystem(new BoatHullRefreshSystem.RemoveBeforeSend(inertia));
        inertiaSystem.registerControls(this);
        registry.registerSystem(new BoatKnockdownSystem(pendingKnockdown));
        getCommandRegistry().registerCommand(new BoatSettingsCommand(playerSettings, physics));
        var debug = registry.registerComponent(BoatDebugSystem.Enabled.class, BoatDebugSystem.Enabled::new);
        getCommandRegistry().registerCommand(new BoatDebugSystem.Toggle(debug));
        var burning = registry.registerComponent(BoatBurnSystem.Burning.class, "ImmersiveBoats_BurningBoat",
                BoatBurnSystem.Burning.CODEC);
        registry.registerSystem(new BoatBurnSystem(burning, inertia, physics));
        registry.registerSystem(new BoatDismountSystem(inertia));
        var pickup = new BoatPickupSystem(playerSettings, physics, burning);
        registry.registerSystem(pickup);
        registry.registerSystem(new BoatDebugSystem(debug, physics, pickup));
        var hiddenHeldItems = registry.registerComponent(BoatRiderEquipmentSystem.HiddenHeldItems.class,
                BoatRiderEquipmentSystem.HiddenHeldItems::new);
        registry.registerSystem(new BoatRiderEquipmentSystem(hiddenHeldItems, playerSettings));
        var camera = registry.registerComponent(BoatCameraSystem.State.class, BoatCameraSystem.State::new);
        registry.registerSystem(new BoatCameraSystem(camera, playerSettings));
    }

    @Override
    protected void start() {
        LocalBoatControls.start(this, physics);
        getLogger().at(Level.INFO).log("Immersive Boats started");
    }

    @Override
    protected void shutdown() {
        getLogger().at(Level.INFO).log("Immersive Boats shut down");
    }
}
