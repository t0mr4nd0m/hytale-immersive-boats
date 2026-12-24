package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.builtin.mounts.vehicle.BoatComponent;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.protocol.ClientCameraView;
import com.hypixel.hytale.protocol.packets.camera.SetServerCamera;
import com.hypixel.hytale.server.core.asset.type.gamemode.GameModeType;
import com.hypixel.hytale.server.core.modules.entity.component.PersistentGameModeType;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.immersiveboats.settings.BoatPlayerSettings;

import javax.annotation.Nonnull;

public final class BoatCameraSystem extends EntityTickingSystem<EntityStore> {
    private final ComponentType<EntityStore, State> camera;
    private final BoatPlayerSettings settings;
    private final Query<EntityStore> query;

    public BoatCameraSystem(ComponentType<EntityStore, State> camera, BoatPlayerSettings settings) {
        this.camera = camera;
        this.settings = settings;
        query = Query.and(PlayerRef.getComponentType(), Query.or(MountedComponent.getComponentType(), camera));
    }

    @Override
    public Query<EntityStore> getQuery() {
        return query;
    }

    @Override
    public void tick(float dt, int index, @Nonnull ArchetypeChunk<EntityStore> chunk,
                     @Nonnull Store<EntityStore> store, @Nonnull CommandBuffer<EntityStore> commands) {
        var player = chunk.getComponent(index, PlayerRef.getComponentType());
        if (player == null) return;
        var state = chunk.getComponent(index, camera);
        var enabled = settings.get(player.getUuid()).autoBoatCamera();
        if (!enabled && state == null) return;
        var mounted = chunk.getComponent(index, MountedComponent.getComponentType());
        var mount = mounted == null ? null : mounted.getMountedToEntity();
        boolean aboard = mount != null && mount.isValid() && mount.getStore() == store
                && commands.getComponent(mount, BoatComponent.getComponentType()) != null;
        var rider = chunk.getReferenceTo(index);
        if (state == null) {
            if (!aboard || cameraLocked(chunk, index)) return;
            commands.addComponent(rider, camera, new State());
            player.getPacketHandler().writeNoCache(new SetServerCamera(ClientCameraView.ThirdPerson, true, null));
        } else if (shouldRelease(enabled, aboard)) {
            commands.removeComponent(rider, camera);
            if (!cameraLocked(chunk, index)) {
                // Use Hytale's camera reset so the client resumes its own perspective.
                player.getPacketHandler().writeNoCache(new SetServerCamera(ClientCameraView.Custom, false, null));
            }
        }
    }

    private static boolean cameraLocked(ArchetypeChunk<EntityStore> chunk, int index) {
        var mode = chunk.getComponent(index, PersistentGameModeType.getComponentType());
        if (mode == null) return false;
        var type = GameModeType.getAssetMap().getAsset(mode.getGameModeTypeId());
        return type != null && type.getLockedCameraView() != null;
    }

    static boolean shouldRelease(boolean enabled, boolean aboard) {
        return !enabled || !aboard;
    }

    // Marks riders whose camera was overridden by this system.
    public static final class State implements Component<EntityStore> {
        @Override
        @SuppressWarnings("MethodDoesntCallSuperMethod")
        public State clone() {
            return new State();
        }
    }
}
