package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.Archetype;
import com.hypixel.hytale.component.ComponentRegistry;
import com.hypixel.hytale.component.EmptyResourceStorage;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.protocol.MovementControllerType;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.joml.Vector3f;

import java.util.Objects;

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
