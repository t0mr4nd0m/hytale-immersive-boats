package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.MountedByComponent;
import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.builtin.mounts.vehicle.BoatComponent;
import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.RefSystem;
import com.hypixel.hytale.protocol.ComponentUpdateType;
import com.hypixel.hytale.protocol.EntityUpdate;
import com.hypixel.hytale.protocol.packets.entities.EntityUpdates;
import com.hypixel.hytale.protocol.packets.interaction.Dismount;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

public final class BoatDismountSystem extends RefSystem<EntityStore> {
    private final ComponentType<EntityStore, BoatInertiaSystem.Inertia> inertia;

    public BoatDismountSystem(ComponentType<EntityStore, BoatInertiaSystem.Inertia> inertia) {
        this.inertia = inertia;
    }

    @Override
    public Query<EntityStore> getQuery() {
        return BoatComponent.getComponentType();
    }

    @Override
    public void onEntityAdded(@Nonnull Ref<EntityStore> boat, @Nonnull AddReason reason,
                              @Nonnull Store<EntityStore> store, @Nonnull CommandBuffer<EntityStore> commands) {
    }

    @Override
    public void onEntityRemove(@Nonnull Ref<EntityStore> boat, @Nonnull RemoveReason reason,
                               @Nonnull Store<EntityStore> store, @Nonnull CommandBuffer<EntityStore> commands) {
        if (reason != RemoveReason.REMOVE) return;
        // A destroyed boat gets no further animation tick, even if native dismount has already run.
        var state = store.getComponent(boat, inertia);
        var driver = state == null ? null : state.serverDriver();
        if (driver != null && driver.isValid() && driver.getStore() == store) {
            var mount = store.getComponent(driver, MountedComponent.getComponentType());
            if (canClearRider(boat, mount)) {
                state.stopRiderOnRemoval(store);
            }
        }
        var riders = store.getComponent(boat, MountedByComponent.getComponentType());
        if (riders == null) return;
        var networkId = store.getComponent(boat, NetworkId.getComponentType());
        for (var rider : riders.getPassengers()) {
            if (!rider.isValid() || rider.getStore() != store) continue;
            var mount = store.getComponent(rider, MountedComponent.getComponentType());
            if (mount != null && boat.equals(mount.getMountedToEntity())) {
                notifyRider(store, boat, rider, networkId);
            }
        }
    }

    static boolean canClearRider(Ref<EntityStore> boat, @Nullable MountedComponent mount) {
        return mount == null || boat.equals(mount.getMountedToEntity());
    }

    static void notifyRider(Store<EntityStore> store, Ref<EntityStore> boat, Ref<EntityStore> rider,
                            @Nullable NetworkId boatId) {
        var player = store.getComponent(rider, PlayerRef.getComponentType());
        if (player == null) return;
        if (boatId != null) {
            player.getPacketHandler().writeNoCache(new Dismount(boatId.getId()));
        }
        // Let native RemoveMountedBy and the tracker finish first. A controller update
        // queued earlier in this tick must not leave the local rider mounted.
        var world = store.getExternalData().getWorld();
        if (!world.isAlive()) return;
        world.execute(() -> {
            if (!finishDismount(store, MountedComponent.getComponentType(), rider, boat)) return;
            var id = store.getComponent(rider, NetworkId.getComponentType());
            var current = store.getComponent(rider, PlayerRef.getComponentType());
            if (current != null && id != null) {
                current.getPacketHandler().writeNoCache(removeMountUpdate(id.getId()));
            }
        });
    }

    static boolean finishDismount(Store<EntityStore> store, ComponentType<EntityStore, MountedComponent> type,
                                  Ref<EntityStore> rider, Ref<EntityStore> boat) {
        if (!rider.isValid() || rider.getStore() != store) return false;
        var mount = store.getComponent(rider, type);
        if (mount == null) return true;
        if (!boat.equals(mount.getMountedToEntity())) return false;
        store.removeComponent(rider, type);
        return true;
    }

    static EntityUpdates removeMountUpdate(int riderId) {
        var update = new EntityUpdate(riderId, new ComponentUpdateType[]{ComponentUpdateType.Mounted}, null);
        return new EntityUpdates(null, new EntityUpdate[]{update});
    }
}
