package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.protocol.ComponentUpdate;
import com.hypixel.hytale.protocol.Direction;
import com.hypixel.hytale.protocol.EntityUpdate;
import com.hypixel.hytale.protocol.ModelTransform;
import com.hypixel.hytale.protocol.MountedUpdate;
import com.hypixel.hytale.protocol.MovementControllerType;
import com.hypixel.hytale.protocol.MovementStates;
import com.hypixel.hytale.protocol.TransformUpdate;
import com.hypixel.hytale.protocol.packets.entities.EntityUpdates;
import com.hypixel.hytale.server.core.entity.movement.MovementStatesComponent;
import com.hypixel.hytale.server.core.modules.entity.component.HeadRotation;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.tracker.EntityTrackerSystems;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.core.util.PositionUtil;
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
                        && setServerController(store, rider, boat, true, false)) {
                    state.setServerDriver(rider);
                    clearRowing(store.getComponent(boat, MovementStatesComponent.getComponentType()));
                    clearRowing(store.getComponent(rider, MovementStatesComponent.getComponentType()));
                }
            } else if (rider.equals(state.serverDriver())
                    && (!hasServerControl(state.serverDriver(), rider, boat, mounted)
                    || setServerController(store, rider, boat, false, true))) {
                state.setServerDriver(null);
            }
        });
    }

    private static boolean setServerController(Store<EntityStore> store, Ref<EntityStore> rider,
                                               Ref<EntityStore> boat, boolean enabled, boolean syncBoatPose) {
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
        EntityUpdate boatPose = null;
        if (syncBoatPose) {
            var transform = store.getComponent(boat, TransformComponent.getComponentType());
            if (transform != null) {
                boatPose = boatPoseUpdate(boatId.getId(), transform, store.getComponent(boat, HeadRotation.getComponentType()));
            }
        }
        if (localViewer != null) {
            if (boatPose != null) {
                // Send the latest hull pose before the tracker tells the pilot to follow that hull.
                player.getPacketHandler().writeNoCache(new EntityUpdates(null, new EntityUpdate[]{boatPose}));
            }
        } else {
            var update = new MountedUpdate(boatId.getId(), mounted.getAttachmentOffset(),
                    mounted.getAnchorNodeName(), controller, null);
            player.getPacketHandler().writeNoCache(handoffUpdate(boatPose, riderId.getId(), update));
        }
        return true;
    }

    static EntityUpdate boatPoseUpdate(int boatId, TransformComponent transform, @Nullable HeadRotation head) {
        var look = new Direction();
        PositionUtil.assign(look, head == null ? Rotation3f.IDENTITY : head.getRotation());
        var pose = new ModelTransform(PositionUtil.toPositionPacket(transform.getPosition()),
                PositionUtil.toDirectionPacket(transform.getRotation()), look);
        return new EntityUpdate(boatId, null, new ComponentUpdate[]{new TransformUpdate(pose)});
    }

    static EntityUpdates handoffUpdate(@Nullable EntityUpdate boatPose, int riderId, MountedUpdate update) {
        // Keep the seat attached while changing the local movement controller.
        var riderUpdate = new EntityUpdate(riderId, null, new ComponentUpdate[]{update});
        return new EntityUpdates(null, boatPose == null ? new EntityUpdate[]{riderUpdate}
                : new EntityUpdate[]{boatPose, riderUpdate});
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
