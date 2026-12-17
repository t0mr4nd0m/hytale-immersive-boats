package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.dependency.Dependency;
import com.hypixel.hytale.component.dependency.Order;
import com.hypixel.hytale.component.dependency.SystemDependency;
import com.hypixel.hytale.component.dependency.SystemGroupDependency;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.protocol.ModelUpdate;
import com.hypixel.hytale.protocol.TransformUpdate;
import com.hypixel.hytale.protocol.packets.entities.EntityUpdates;
import com.hypixel.hytale.server.core.modules.entity.tracker.EntityTrackerSystems;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;

import javax.annotation.Nonnull;
import java.util.Arrays;
import java.util.Set;

public final class BoatHullRefreshSystem extends EntityTickingSystem<EntityStore> {
    private final ComponentType<EntityStore, BoatInertiaSystem.Inertia> inertia;

    public BoatHullRefreshSystem(ComponentType<EntityStore, BoatInertiaSystem.Inertia> inertia) {
        this.inertia = inertia;
    }

    @Override
    public Query<EntityStore> getQuery() {
        return inertia;
    }

    @Override
    @Nonnull
    public Set<Dependency<EntityStore>> getDependencies() {
        return Set.of(new SystemDependency<>(Order.AFTER, BoatInertiaSystem.class),
                new SystemDependency<>(Order.AFTER, EntityTrackerSystems.ClearNewlyVisible.class),
                new SystemDependency<>(Order.AFTER, EntityTrackerSystems.UpdateVisibleComponents.class),
                new SystemGroupDependency<>(Order.BEFORE, EntityTrackerSystems.QUEUE_UPDATE_GROUP));
    }

    @Override
    public void tick(float dt, int index, ArchetypeChunk<EntityStore> chunk, @Nonnull Store<EntityStore> store,
                     @Nonnull CommandBuffer<EntityStore> commands) {
        var state = chunk.getComponent(index, inertia);
        var driver = state == null ? null : state.refreshDriver();
        if (driver == null || !driver.isValid() || driver.getStore() != store) return;
        var boat = chunk.getReferenceTo(index);
        var mount = commands.getComponent(driver, MountedComponent.getComponentType());
        if (!BoatControllerHandoff.isDriverMount(mount, boat) || !BoatControllerHandoff.isNativeController(mount)) return;

        var visible = chunk.getComponent(index, EntityTrackerSystems.Visible.getComponentType());
        var viewer = visible == null ? null : visible.visibleTo.get(driver);
        if (viewer != null) {
            visible.newlyVisibleTo.putIfAbsent(driver, viewer);
        }
    }

    // Send a separate removal only once the driver's tracker has prepared the replacement.
    // Leave sent, visibleTo and the server mount intact for every viewer.
    public static final class RemoveBeforeSend extends EntityTickingSystem<EntityStore> {
        private final ComponentType<EntityStore, BoatInertiaSystem.Inertia> inertia;

        public RemoveBeforeSend(ComponentType<EntityStore, BoatInertiaSystem.Inertia> inertia) {
            this.inertia = inertia;
        }

        @Override
        public Query<EntityStore> getQuery() {
            return inertia;
        }

        @Override
        @Nonnull
        public Set<Dependency<EntityStore>> getDependencies() {
            return Set.of(new SystemGroupDependency<>(Order.AFTER, EntityTrackerSystems.QUEUE_UPDATE_GROUP),
                    new SystemDependency<>(Order.BEFORE, EntityTrackerSystems.SendPackets.class));
        }

        @Override
        public void tick(float dt, int index, ArchetypeChunk<EntityStore> chunk, @Nonnull Store<EntityStore> store,
                         @Nonnull CommandBuffer<EntityStore> commands) {
            var state = chunk.getComponent(index, inertia);
            var driver = state == null ? null : state.refreshDriver();
            if (driver == null || !driver.isValid() || driver.getStore() != store) return;
            var boat = chunk.getReferenceTo(index);
            var mount = commands.getComponent(driver, MountedComponent.getComponentType());
            if (!BoatControllerHandoff.isDriverMount(mount, boat) || !BoatControllerHandoff.isNativeController(mount)) return;
            var visible = chunk.getComponent(index, EntityTrackerSystems.Visible.getComponentType());
            var viewer = visible == null ? null : visible.newlyVisibleTo.get(driver);
            var hull = chunk.getComponent(index, NetworkId.getComponentType());
            var player = commands.getComponent(driver, PlayerRef.getComponentType());
            var queued = viewer == null ? null : viewer.updates.get(boat);
            var parts = queued == null ? null : queued.toUpdatesArray();
            boolean ready = player != null && hull != null && parts != null && viewer.visible.contains(boat)
                    && viewer.sent.getInt(boat) == hull.getId()
                    && Arrays.stream(parts).anyMatch(ModelUpdate.class::isInstance)
                    && Arrays.stream(parts).anyMatch(TransformUpdate.class::isInstance);
            if (ready) {
                player.getPacketHandler().writeNoCache(new EntityUpdates(new int[]{hull.getId()}, null));
            }
        }
    }
}
