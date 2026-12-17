package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.MovementControllerType;
import com.hypixel.hytale.protocol.MovementStates;
import com.hypixel.hytale.server.core.entity.movement.MovementStatesComponent;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.joml.Vector3f;

import javax.annotation.Nullable;

final class BoatControllerHandoff {
    enum Target { NATIVE, PASSENGER }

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
                               Ref<EntityStore> rider, Ref<EntityStore> boat, Target target) {
        commands.run(store -> {
            if (!boat.isValid() || store.getComponent(boat, inertia) != state) {
                return;
            }
            var mounted = rider.isValid() && rider.getStore() == store
                    ? store.getComponent(rider, MountedComponent.getComponentType()) : null;
            if (target != Target.NATIVE) {
                if (state.serverDriver() == null && isDriverMount(mounted, boat)
                        && isNativeController(mounted)
                        && setServerController(store, rider, boat, target)) {
                    state.setServerDriver(rider);
                    clearRowing(store.getComponent(boat, MovementStatesComponent.getComponentType()));
                }
            } else if (rider.equals(state.serverDriver())) {
                // Land movement can reach fluid after this tick's rowing animation has started.
                state.stopRowing(store, boat);
                if (!hasServerControl(state.serverDriver(), rider, boat, mounted)
                        || setServerController(store, rider, boat, target)) {
                    state.setServerDriver(null);
                }
            }
        });
    }

    private static boolean setServerController(Store<EntityStore> store, Ref<EntityStore> rider,
                                               Ref<EntityStore> boat, Target target) {
        var controller = target == Target.NATIVE ? MovementControllerType.Boat : MovementControllerType.Passenger;
        // MountSystems.TrackerUpdate broadcasts the replacement to all viewers, including the driver.
        return replaceDriverController(store, MountedComponent.getComponentType(), rider, boat, controller) != null;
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
