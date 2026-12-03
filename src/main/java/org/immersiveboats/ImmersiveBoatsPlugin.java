package org.immersiveboats;

import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;

import org.immersiveboats.boat.BoatInertiaSystem;
import org.immersiveboats.boat.BoatPickupSystem;
import org.immersiveboats.boat.BoatWakeSystem;
import org.immersiveboats.settings.BoatPhysicsSettings;
import org.immersiveboats.settings.BoatPlayerSettings;
import org.immersiveboats.settings.BoatSettingsCommand;

import java.io.IOException;
import java.util.logging.Level;
import javax.annotation.Nonnull;

@SuppressWarnings("unused")
public class ImmersiveBoatsPlugin extends JavaPlugin {

    public ImmersiveBoatsPlugin(@Nonnull JavaPluginInit init) {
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
        var physics = new BoatPhysicsSettings(getDataDirectory().resolve("server.properties"));
        try {
            physics.load();
        } catch (IOException | IllegalArgumentException e) {
            getLogger().at(Level.WARNING).withCause(e).log("Could not load server boat physics settings");
        }
        var registry = getEntityStoreRegistry();
        var wakeState = registry.registerComponent(BoatWakeSystem.WakeState.class, BoatWakeSystem.WakeState::new);
        var inertia = registry.registerComponent(BoatInertiaSystem.Inertia.class, BoatInertiaSystem.Inertia::new);
        // Hytale resolves the inertia system's dependency on the wake system at registration time.
        var wake = new BoatWakeSystem(wakeState, playerSettings);
        registry.registerSystem(wake);
        registry.registerSystem(new BoatInertiaSystem(inertia, physics, wake));
        getCommandRegistry().registerCommand(new BoatSettingsCommand(playerSettings, physics));
        registry.registerSystem(new BoatPickupSystem(playerSettings));
    }

    @Override
    protected void start() {
        getLogger().at(Level.INFO).log("Immersive Boats started");
    }

    @Override
    protected void shutdown() {
        getLogger().at(Level.INFO).log("Immersive Boats shut down");
    }
}
