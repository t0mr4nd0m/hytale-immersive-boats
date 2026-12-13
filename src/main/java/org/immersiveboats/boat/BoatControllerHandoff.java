package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.ComponentUpdate;
import com.hypixel.hytale.protocol.ComponentUpdateType;
import com.hypixel.hytale.protocol.EntityUpdate;
import com.hypixel.hytale.protocol.MountedUpdate;
import com.hypixel.hytale.protocol.MovementControllerType;
import com.hypixel.hytale.protocol.MovementStates;
import com.hypixel.hytale.protocol.packets.entities.EntityUpdates;
import com.hypixel.hytale.server.core.entity.movement.MovementStatesComponent;
import com.hypixel.hytale.server.core.modules.entity.tracker.EntityTrackerSystems;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.joml.Vector3f;

import javax.annotation.Nullable;

final class BoatControllerHandoff {
    private final ComponentType<EntityStore, BoatInertiaSystem.Inertia> inertia;

    BoatControllerHandoff(ComponentType<EntityStore, BoatInertiaSystem.Inertia> inertia) {
        this.inertia = inertia;
    }

    static boolean isNativeController(MountedComponent mount) {
        return mount.getMovementControllerType() == MovementControllerType.Boat;
    }

    static boolean isDriverMount(MountedComponent mount, Ref<EntityStore> boat) {
        return mount != null && boat.equals(mount.getMountedToEntity())
                && mount.getSeatIndex() == MountedComponent.DRIVER_SEAT_INDEX;
    }

    static boolean hasServerControl(Ref<EntityStore> serverDriver, Ref<EntityStore> driver,
                                     Ref<EntityStore> boat, MountedComponent mount) {
        return serverDriver != null && serverDriver.equals(driver) && isDriverMount(mount, boat)
                && mount.getMovementControllerType() == MovementControllerType.Passenger;
    }

    void queueControllerChange(CommandBuffer<EntityStore> commands, BoatInertiaSystem.Inertia state,
                               Ref<EntityStore> rider, Ref<EntityStore> boat, boolean enabled) {
        commands.run(store -> {
            if (!boat.isValid() || store.getComponent(boat, inertia) != state) {
                return;
            }
            var mounted = rider.isValid() && rider.getStore() == store
                    ? store.getComponent(rider, MountedComponent.getComponentType()) : null;
            if (enabled) {
                if (state.serverDriver() == null && isDriverMount(mounted, boat)
                        && isNativeController(mounted)
                        && setServerController(store, rider, boat, true)) {
                    state.setServerDriver(rider);
                    clearRowing(store.getComponent(boat, MovementStatesComponent.getComponentType()));
                    clearRowing(store.getComponent(rider, MovementStatesComponent.getComponentType()));
                }
            } else if (rider.equals(state.serverDriver())
                    && (!hasServerControl(state.serverDriver(), rider, boat, mounted)
                    || setServerController(store, rider, boat, false))) {
                state.setServerDriver(null);
            }
        });
    }

    private static boolean setServerController(Store<EntityStore> store, Ref<EntityStore> rider,
                                               Ref<EntityStore> boat, boolean enabled) {
        var player = store.getComponent(rider, PlayerRef.getComponentType());
        var riderId = store.getComponent(rider, NetworkId.getComponentType());
        var boatId = store.getComponent(boat, NetworkId.getComponentType());
        if (player != null && (riderId == null || boatId == null)) {
            return false;
        }
        var controller = enabled ? MovementControllerType.Passenger : MovementControllerType.Boat;
        var mounted = replaceDriverController(store, MountedComponent.getComponentType(), rider, boat, controller);
        if (mounted == null) {
            return false;
        }
        if (player == null) {
            return true;
        }
        var visible = store.getComponent(rider, EntityTrackerSystems.Visible.getComponentType());
        var localViewer = visible == null ? null : visible.visibleTo.get(rider);
        if (localViewer != null) {
            if (!enabled) {
                // Reinitialize the local rowing controller without unseating the rider on the server.
                localViewer.queueRemove(rider, ComponentUpdateType.Mounted);
            }
        } else {
            var update = new MountedUpdate(boatId.getId(), mounted.getAttachmentOffset(),
                    mounted.getAnchorNodeName(), controller, null);
            var removed = enabled ? null : new ComponentUpdateType[]{ComponentUpdateType.Mounted};
            player.getPacketHandler().writeNoCache(new EntityUpdates(null,
                    new EntityUpdate[]{new EntityUpdate(riderId.getId(), removed, new ComponentUpdate[]{update})}));
        }
        return true;
    }

    @Nullable
    static MountedComponent replaceDriverController(Store<EntityStore> store,
                                                    ComponentType<EntityStore, MountedComponent> mountType,
                                                    Ref<EntityStore> rider, Ref<EntityStore> boat,
                                                    MovementControllerType controller) {
        if (!rider.isValid() || rider.getStore() != store || !boat.isValid() || boat.getStore() != store) {
            return null;
        }
        var mounted = store.getComponent(rider, mountType);
        var expected = controller == MovementControllerType.Passenger
                ? MovementControllerType.Boat : MovementControllerType.Passenger;
        if (!isDriverMount(mounted, boat) || mounted.getMovementControllerType() != expected) {
            return null;
        }
        store.replaceComponent(rider, mountType, MountedComponent.forEntity(boat, mounted.getSeatIndex(),
                mounted.getAnchorNodeName(), new Vector3f(mounted.getAttachmentOffset()), controller));
        var updated = rider.isValid() ? store.getComponent(rider, mountType) : null;
        return isDriverMount(updated, boat) && updated.getMovementControllerType() == controller ? updated : null;
    }

    static void clearRowing(MovementStatesComponent movement) {
        if (movement != null) {
            var resting = new MovementStates();
            resting.idle = true;
            resting.horizontalIdle = true;
            resting.onGround = true;
            movement.setMovementStates(resting);
        }
    }
}
