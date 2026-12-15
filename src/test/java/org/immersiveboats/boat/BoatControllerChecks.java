package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.Archetype;
import com.hypixel.hytale.component.ComponentRegistry;
import com.hypixel.hytale.component.EmptyResourceStorage;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.protocol.ComponentUpdate;
import com.hypixel.hytale.protocol.EntityUpdate;
import com.hypixel.hytale.protocol.MountedUpdate;
import com.hypixel.hytale.protocol.MovementControllerType;
import com.hypixel.hytale.protocol.Position;
import com.hypixel.hytale.protocol.TransformUpdate;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.teleport.Teleport;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.Objects;
import java.util.ArrayList;
import java.util.List;

public final class BoatControllerChecks {
    static void main() {
        var registry = new ComponentRegistry<EntityStore>();
        var store = registry.addStore(createTestEntityStore(), new EmptyResourceStorage());
        try {
            var boat = Objects.requireNonNull(store.addEntity(Archetype.empty(), AddReason.SPAWN));
            var otherBoat = Objects.requireNonNull(store.addEntity(Archetype.empty(), AddReason.SPAWN));
            int driverSeat = MountedComponent.DRIVER_SEAT_INDEX;
            var mountType = registry.registerComponent(MountedComponent.class,
                    () -> mount(boat, driverSeat, MovementControllerType.Boat));
            var firstPilot = Objects.requireNonNull(store.addEntity(Archetype.of(mountType), AddReason.SPAWN));
            var nextPilot = Objects.requireNonNull(store.addEntity(Archetype.empty(), AddReason.SPAWN));
            checkShoreStepCancellation(firstPilot);
            checkPilotAnimations(firstPilot, nextPilot);

            var nativeMount = store.getComponent(firstPilot, mountType);
            if (!BoatInertiaSystem.keepsServerControl(false, false, BoatHull.Support.SOLID)
                    || BoatControllerHandoff.hasServerControl(firstPilot, firstPilot, boat, nativeMount)) {
                throw new AssertionError("Reaching the shore requests server control without granting it.");
            }
            var serverMount = BoatControllerHandoff.replaceDriverController(store, mountType, firstPilot, boat,
                    MovementControllerType.Passenger);
            if (!BoatControllerHandoff.hasServerControl(firstPilot, firstPilot, boat, serverMount)) {
                throw new AssertionError("Shore movement requires a confirmed controller change.");
            }
            if (BoatControllerHandoff.replaceDriverController(store, mountType, firstPilot, boat, MovementControllerType.Boat) == null
                    || BoatControllerHandoff.hasServerControl(firstPilot, firstPilot, boat, store.getComponent(firstPilot, mountType))) {
                throw new AssertionError("Returning to open water must hand control back to Hytale.");
            }

            store.replaceComponent(firstPilot, mountType, mount(otherBoat, driverSeat, MovementControllerType.Boat));
            store.addComponent(nextPilot, mountType, mount(boat, driverSeat, MovementControllerType.Boat));
            if (BoatControllerHandoff.replaceDriverController(store, mountType, firstPilot, boat, MovementControllerType.Passenger) != null
                    || BoatControllerHandoff.hasServerControl(firstPilot, nextPilot, boat, store.getComponent(nextPilot, mountType))) {
                throw new AssertionError("A controller change for the former pilot must not apply to either boat.");
            }
            serverMount = BoatControllerHandoff.replaceDriverController(store, mountType, nextPilot, boat,
                    MovementControllerType.Passenger);
            if (!BoatControllerHandoff.hasServerControl(nextPilot, nextPilot, boat, serverMount)
                    || BoatControllerHandoff.hasServerControl(firstPilot, nextPilot, boat, serverMount)) {
                throw new AssertionError("The replacement pilot must obtain server control independently.");
            }

            store.removeComponent(nextPilot, mountType);
            if (BoatControllerHandoff.replaceDriverController(store, mountType, nextPilot, boat, MovementControllerType.Boat) != null
                    || BoatControllerHandoff.hasServerControl(nextPilot, nextPilot, boat, store.getComponent(nextPilot, mountType))) {
                throw new AssertionError("A dismounted pilot must not retain control or be remounted by a pending change.");
            }
            store.addComponent(nextPilot, mountType, mount(boat, driverSeat + 1, MovementControllerType.Passenger));
            if (BoatControllerHandoff.replaceDriverController(store, mountType, nextPilot, boat, MovementControllerType.Boat) != null
                    || BoatControllerHandoff.hasServerControl(nextPilot, nextPilot, boat, store.getComponent(nextPilot, mountType))) {
                throw new AssertionError("Changing to a passenger seat must not grant control or restore the driver controller.");
            }
        } finally {
            registry.shutdown();
        }
        System.out.println("Passed 3 controller handoff scenarios.");
        System.out.println("Passed reverse and dismount shore step scenarios.");
        System.out.println("Passed 2 pilot animation scenarios.");
        checkTeleportDiscardsSurfaceStep();
        System.out.println("Passed the boat teleport surface step scenario.");
        checkShoreHandoffPosition();
        System.out.println("Passed the shore handoff packet order scenario.");
    }

    private static void checkShoreStepCancellation(Ref<EntityStore> pilot) {
        var state = new BoatInertiaSystem.Inertia();
        var start = new Vector3d();
        var destination = new Vector3d(0, 0.25, 0.5);
        var landStep = new BoatTrajectory.SurfaceStep(start, destination, 0.1, BoatHull.Support.SOLID);
        var iceStep = new BoatTrajectory.SurfaceStep(start, destination, 0.1, BoatHull.Support.ICE);
        state.trackDriver(pilot);
        state.setSurfaceStep(landStep);
        state.cancelStepForReverse();
        if (state.surfaceStep() != null) {
            throw new AssertionError("Reversing must cancel a pending land step.");
        }
        state.setSurfaceStep(iceStep);
        state.cancelStepForReverse();
        if (state.surfaceStep() != iceStep) {
            throw new AssertionError("Reversing must retain a pending ice step.");
        }
        state.setSurfaceStep(landStep);
        state.trackDriver(null);
        if (state.surfaceStep() != null) {
            throw new AssertionError("Dismounting must discard the previous pilot's land step.");
        }
    }

    private static void checkPilotAnimations(Ref<EntityStore> firstPilot, Ref<EntityStore> nextPilot) {
        record Update(Ref<EntityStore> pilot, String animation) {}
        var updates = new ArrayList<Update>();
        var animations = new BoatAnimations();
        animations.updateRiderAnimation(firstPilot, firstPilot, "RowForward",
                (pilot, animation) -> updates.add(new Update(pilot, animation)));
        updates.clear();
        animations.updateRiderAnimation(firstPilot, nextPilot, "RowForward",
                (pilot, animation) -> updates.add(new Update(pilot, animation)));
        if (!updates.equals(List.of(new Update(firstPilot, null), new Update(nextPilot, "RowForward")))) {
            throw new AssertionError("The previous pilot's animation must stop before the new pilot starts rowing.");
        }
        updates.clear();
        animations.updateRiderAnimation(nextPilot, null, null,
                (pilot, animation) -> updates.add(new Update(pilot, animation)));
        animations.updateRiderAnimation(null, null, null,
                (pilot, animation) -> updates.add(new Update(pilot, animation)));
        if (!updates.equals(List.of(new Update(nextPilot, null)))) {
            throw new AssertionError("Dismounting must stop the pilot's animation exactly once.");
        }
    }

    private static void checkShoreHandoffPosition() {
        int boatId = 12;
        int riderId = 24;
        var transform = new TransformComponent(new Vector3d(3, 0.25, 4), new Rotation3f());
        var pose = BoatControllerHandoff.boatPoseUpdate(boatId, transform, null);
        var mounted = new MountedUpdate(boatId, new Vector3f(), null, MovementControllerType.Passenger, null);
        var packet = BoatControllerHandoff.handoffUpdate(pose, riderId, mounted);
        var updates = Objects.requireNonNull(packet.updates);
        if (updates.length != 2 || updates[0].networkId != boatId
                || updates[1].networkId != riderId || onlyUpdate(updates[1]) != mounted
                || !(onlyUpdate(updates[0]) instanceof TransformUpdate update)
                || !new Position(3, 0.25, 4).equals(Objects.requireNonNull(update.transform).position)) {
            throw new AssertionError("A shore handoff must send the current hull position before switching the rider.");
        }
        var rowing = new MountedUpdate(boatId, new Vector3f(), null, MovementControllerType.Boat, null);
        var returning = BoatControllerHandoff.handoffUpdate(pose, riderId, rowing);
        var returnUpdates = Objects.requireNonNull(returning.updates);
        if (returnUpdates.length != 2 || returnUpdates[0] != pose || returnUpdates[1].removed != null
                || onlyUpdate(returnUpdates[1]) != rowing) {
            throw new AssertionError("Returning to water must switch controllers without removing the seat.");
        }
    }

    private static ComponentUpdate onlyUpdate(EntityUpdate entity) {
        var updates = Objects.requireNonNull(entity.updates);
        if (updates.length != 1) {
            throw new AssertionError("Expected exactly one component update.");
        }
        return updates[0];
    }

    private static void checkTeleportDiscardsSurfaceStep() {
        var registry = new ComponentRegistry<EntityStore>();
        var inertia = registry.registerComponent(BoatInertiaSystem.Inertia.class, BoatInertiaSystem.Inertia::new);
        var transform = registry.registerComponent(TransformComponent.class, TransformComponent::new);
        var teleport = registry.registerComponent(Teleport.class, () -> new Teleport(new Vector3d(), new Rotation3f()));
        registry.registerSystem(new BoatTeleportSystem(inertia, transform, teleport));
        var store = registry.addStore(createTestEntityStore(), new EmptyResourceStorage());
        try {
            var boat = Objects.requireNonNull(store.addEntity(Archetype.of(inertia, transform), AddReason.SPAWN));
            var state = Objects.requireNonNull(store.getComponent(boat, inertia));
            var pose = Objects.requireNonNull(store.getComponent(boat, transform));
            var step = new BoatTrajectory.SurfaceStep(new Vector3d(), new Vector3d(0, 0.25, 0.5),
                    0.1, BoatHull.Support.SOLID);
            state.setSurfaceStep(step);

            pose.getPosition().set(0, 0.125, 0.25);
            if (state.surfaceStep() != step) {
                throw new AssertionError("Normal movement must not cancel a pending step.");
            }

            var destination = new Vector3d(40, 4, -30);
            store.addComponent(boat, teleport, new Teleport(destination, new Rotation3f()));
            // Mirror the native move system: move the transform and then consume Teleport.
            pose.teleportPosition(destination);
            store.removeComponent(boat, teleport);
            if (state.surfaceStep() != null || !pose.getPosition().equals(destination)) {
                throw new AssertionError("A teleported boat must stay at the destination and discard its old step.");
            }
        } finally {
            registry.shutdown();
        }
    }

    @SuppressWarnings("DataFlowIssue")
    private static EntityStore createTestEntityStore() {
        // These ECS tests only operate on mount components and do not start a world.
        return new EntityStore(null);
    }

    private static MountedComponent mount(Ref<EntityStore> boat, int seat, MovementControllerType controller) {
        return MountedComponent.forEntity(boat, seat, null, new Vector3f(), controller);
    }
}
