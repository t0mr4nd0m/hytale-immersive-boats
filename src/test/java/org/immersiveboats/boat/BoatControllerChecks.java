package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.Archetype;
import com.hypixel.hytale.component.ComponentRegistry;
import com.hypixel.hytale.component.EmptyResourceStorage;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.protocol.ComponentUpdateType;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.protocol.MovementControllerType;
import com.hypixel.hytale.server.core.asset.type.fluid.Fluid;
import com.hypixel.hytale.server.core.universe.world.chunk.section.FluidSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.Objects;
import java.util.ArrayList;
import java.util.List;

public final class BoatControllerChecks {
    private static void expect(String scenario, double expected, double actual) {
        if (actual != expected) {
            throw new AssertionError(scenario + " expected " + expected + ", got " + actual);
        }
    }

    private static void checkBurnHullReuse() {
        var bounds = new Box(-0.9, -0.25, -1.08, 0.9, 0.5, 2);
        var motion = new BoatInertiaSystem.Inertia();
        var geometry = motion.collisionBoxes(bounds, 0);
        var raised = geometry.boxes(true);
        double keel = raised[0].min.y;
        if (BoatBurnSystem.burnHull(bounds, 0, motion) != geometry.hull) {
            throw new AssertionError("Lava checks must reuse the navigation hull");
        }
        expect("lava checks preserve raised collision boxes", keel, raised[0].min.y);
        float yaw = 0.75f;
        var turned = BoatBurnSystem.burnHull(bounds, yaw, motion);
        if (!turned.equals(BoatHull.forBoat(bounds, yaw))) {
            throw new AssertionError("Lava checks must use the current heading");
        }
        bounds.min.y -= 0.25;
        var resized = BoatBurnSystem.burnHull(bounds, yaw, motion);
        if (!resized.equals(BoatBurnSystem.burnHull(bounds, yaw, null))
                || resized != motion.collisionBoxes(bounds, yaw).hull) {
            throw new AssertionError("Resized hulls must match native movement and be reusable");
        }
    }

    private static void checkDriftResultReuse() {
        var bounds = new Box(-0.9, 0, -1.08, 0.9, 0.5, 2);
        var hull = new BoatCollisionBoxes(bounds, 0);
        var first = hull.beginDrift(true);
        first.getConfig().setCollideWithDamageBlocks(true);
        first.getConfig().extraBlockCollisionFilter = _ -> false;
        hull.finishDrift(first, false);
        hull.full();
        if (new BoatCollisionBoxes(bounds, 0).beginDrift(true) == first
                || hull.turned(1).beginDrift(true) == first) {
            throw new AssertionError("A drift result must stay with its boat and heading");
        }
        var reused = hull.beginDrift(true);
        if (reused != first || reused.getConfig().isCollidingWithDamageBlocks()
                || reused.getConfig().extraBlockCollisionFilter != null) {
            throw new AssertionError("A clear sweep must reuse a clean drift result");
        }
        hull.finishDrift(reused, false);
        var lowered = hull.beginDrift(false);
        if (lowered == reused) throw new AssertionError("Changing keel clearance must invalidate the result");
        lowered.newCollision().collisionStart = 0.5;
        hull.finishDrift(lowered, true);
        var sliding = hull.beginDrift(false);
        if (sliding == lowered) throw new AssertionError("A block hit must retire the drift result");
        sliding.isSliding = true;
        hull.finishDrift(sliding, true);
        if (hull.beginDrift(false) == sliding) throw new AssertionError("A slide must retire the drift result");
    }

    private static void checkHullBoxReuse() {
        var bounds = new Box(-0.9, -0.25, -1.08, 0.9, 0.5, 2);
        var state = new BoatInertiaSystem.Inertia();
        var current = state.collisionBoxes(bounds, 0);
        var original = current.full();
        current.boxes(true);
        var next = state.collisionBoxes(new Box(bounds), 0);
        if (next != current || next.full() != original) {
            throw new AssertionError("Equal model bounds must reuse the hull across ticks");
        }
        expect("next tick restores the keel", -0.25, original[0].min.y);
        if (state.clone().collisionBoxes(bounds, 0).full() == original) {
            throw new AssertionError("Cloned boats must not share mutable collision boxes");
        }
        var turned = current.turned((float) (Math.PI / 2));
        var candidate = turned.boxes(true);
        if (candidate == original || candidate[0].min.x == original[0].min.x) {
            throw new AssertionError("Turn validation needs independent boxes at the proposed heading");
        }
        if (state.collisionBoxes(bounds, 0).full() != original || turned.full() != candidate) {
            throw new AssertionError("Each heading should reuse its own collision boxes");
        }
        for (int i = 0; i < 3; i++) {
            for (var box : turned.boxes(true)) {
                expect("support clearance", -0.25 + BoatHull.ICE_CONTACT_TOLERANCE, box.min.y);
            }
            if (turned.boxes(true) != candidate) {
                throw new AssertionError("Clearance should reuse the validated boxes");
            }
            for (var box : turned.full()) {
                expect("restored keel", -0.25, box.min.y);
            }
        }
        expect("unchanged model bounds", -0.25, bounds.min.y);
        expect("rejected turn preserves original keel", -0.25, original[0].min.y);

        var heading = state.collisionBoxes(bounds, turned.yaw);
        if (heading.full() == original || !heading.full()[0].min.equals(candidate[0].min)) {
            throw new AssertionError("An external yaw change must rebuild the hull");
        }
        for (var corner : List.of(bounds.min, bounds.max)) {
            for (int axis = 0; axis < 3; axis++) {
                var previous = state.collisionBoxes(bounds, turned.yaw).full();
                corner.setComponent(axis, corner.get(axis) + 0.125);
                var resized = state.collisionBoxes(bounds, turned.yaw);
                var fresh = new BoatCollisionBoxes(bounds, turned.yaw);
                if (resized.full() == previous || !resized.hull.equals(fresh.hull)) {
                    throw new AssertionError("In-place bounds changes must invalidate the cached geometry");
                }
                for (int i = 0; i < previous.length; i++) {
                    if (!resized.full()[i].min.equals(fresh.full()[i].min)
                            || !resized.full()[i].max.equals(fresh.full()[i].max)) {
                        throw new AssertionError("Resized collision boxes must match fresh native geometry");
                    }
                }
            }
        }
    }

    private static void checkImpactPositions(Ref<EntityStore> a, Ref<EntityStore> b) {
        var previous = new BoatImpacts.Positions();
        var current = new BoatImpacts.Positions();
        var transform = new Vector3d(1, 2, 3);
        var firstSlot = previous.record(a, transform);
        previous.record(b, transform.set(4, 5, 6));
        current.record(b, transform.set(7, 8, 9));
        current.record(a, transform.set(10, 11, 12));
        transform.zero();
        if (!previous.get(a).equals(1, 2, 3) || !previous.get(b).equals(4, 5, 6)
                || !current.get(a).equals(10, 11, 12) || !current.get(b).equals(7, 8, 9)) {
            throw new AssertionError("Impact history must follow entities independently of scan order");
        }
        var copy = new BoatImpacts.Positions();
        copy.copyFrom(previous);
        previous.clear();
        if (previous.record(b, transform) != firstSlot || previous.get(a) != null
                || !copy.get(a).equals(1, 2, 3) || !current.get(b).equals(7, 8, 9)) {
            throw new AssertionError("Recycled slots must not retain old entities or overwrite other snapshots");
        }
        previous.record(b, transform.set(3, 2, 1));
        previous.record(a, transform.zero());
        if (!previous.get(b).equals(3, 2, 1)) {
            throw new AssertionError("Duplicate candidates must not share a slot with the next entity");
        }
    }

    private static void expect(String scenario, boolean expected, boolean actual) {
        if (actual != expected) {
            throw new AssertionError(scenario + " expected " + expected + ", got " + actual);
        }
    }

    private static void checkHiddenHeldItems() {
        var hands = new BoatRiderEquipmentSystem.HiddenHeldItems();
        expect("Empty hands need no updates", false, hands.refreshHands(null, null, 0.1f));
        expect("Pickup into the selected slot hides equipment immediately", true, hands.refreshHands("Wood", null, 0.1f));
        expect("Wait for the client inventory update", false, hands.refreshHands("Wood", null, 0.1f));
        var copy = hands.clone();
        expect("Replacement restarts the delay", true, hands.refreshHands("Stone", null, 0.1f));
        expect("Previous pickup cannot trigger an early refresh", false, hands.refreshHands("Stone", null, 0.1f));
        expect("Cloning preserves the outstanding refresh", true, copy.refreshHands("Wood", null, 0.06f));
        expect("Reapply hiding after the pickup", true, hands.refreshHands("Stone", null, 0.06f));
        expect("Do not resend every tick", false, hands.refreshHands("Stone", null, 1));
        expect("Utility hand changes are also hidden", true, hands.refreshHands("Stone", "Torch", 0.1f));
        expect("Clear both hands", true, hands.refreshHands(null, null, 0.1f));
        expect("Empty hands cancel pending updates", false, hands.refreshHands(null, null, 1));
        expect("Picking up the same item again refreshes equipment", true, hands.refreshHands("Stone", null, 0.1f));
    }

    private static void checkBoatCamera() {
        var pilot = new BoatCameraSystem.State();
        var passenger = new BoatCameraSystem.State();
        if (pilot.shouldRelease(true, true, 0)
                || pilot.shouldRelease(true, false, 100)
                || pilot.shouldRelease(true, false, 1_500_000_099L)
                || !pilot.shouldRelease(true, false, 1_500_000_100L)
                || passenger.shouldRelease(true, false, 1_500_000_100L)) {
            throw new AssertionError("Each rider needs a separate 1.5 second dismount delay.");
        }
        var copy = passenger.clone();
        if (passenger.shouldRelease(true, true, 2_000_000_000L)
                || passenger.shouldRelease(true, false, 3_000_000_100L)
                || !copy.shouldRelease(true, false, 3_000_000_100L)
                || !passenger.shouldRelease(true, false, 4_500_000_100L)) {
            throw new AssertionError("Remounting must cancel the previous camera delay.");
        }
        expect("Disabling the camera while aboard releases it immediately", true,
                new BoatCameraSystem.State().shouldRelease(false, true, 0));
    }

    static void main() throws java.io.IOException {
        checkHiddenHeldItems();
        checkBoatCamera();
        org.immersiveboats.settings.BoatCameraSettingsChecks.run();
        checkLavaHeights();
        checkSectionReuse();
        checkEnvironmentReuse();
        checkHullBoxReuse();
        checkDriftResultReuse();
        checkBurnHullReuse();
        var registry = new ComponentRegistry<EntityStore>();
        var store = registry.addStore(createTestEntityStore(), new EmptyResourceStorage());
        try {
            var boat = Objects.requireNonNull(store.addEntity(Archetype.empty(), AddReason.SPAWN));
            var otherBoat = Objects.requireNonNull(store.addEntity(Archetype.empty(), AddReason.SPAWN));
            checkImpactPositions(boat, otherBoat);
            int driverSeat = MountedComponent.DRIVER_SEAT_INDEX;
            var mountType = registry.registerComponent(MountedComponent.class,
                    () -> mount(boat, driverSeat, MovementControllerType.Boat));
            var firstPilot = Objects.requireNonNull(store.addEntity(Archetype.of(mountType), AddReason.SPAWN));
            var nextPilot = Objects.requireNonNull(store.addEntity(Archetype.empty(), AddReason.SPAWN));
            checkShoreStepCancellation(firstPilot);
            checkPilotAnimations(firstPilot, nextPilot);
            checkHullRefresh(firstPilot, nextPilot);
            checkBankTurnHandoff(firstPilot);

            var nativeMount = Objects.requireNonNull(store.getComponent(firstPilot, mountType));
            if (BoatInertiaSystem.keepsServerControl(false, false, BoatHull.Support.SOLID, false)
                    || !BoatInertiaSystem.keepsServerControl(false, false, BoatHull.Support.SOLID, true)
                    || BoatControllerHandoff.hasServerControl(firstPilot, firstPilot, boat, nativeMount)) {
                throw new AssertionError("Land drive must wait for the Passenger controller.");
            }
            for (var support : List.of(BoatHull.Support.ICE, BoatHull.Support.MUD)) {
                for (boolean alreadyDriven : new boolean[]{false, true}) {
                    for (boolean wet : new boolean[]{false, true}) {
                        if (BoatInertiaSystem.keepsServerControl(alreadyDriven, wet, support, false) == wet) {
                            throw new AssertionError("Server control on " + support + " must end at fluid contact.");
                        }
                    }
                }
            }
            var serverMount = Objects.requireNonNull(BoatControllerHandoff.replaceDriverController(
                    store, mountType, firstPilot, boat, MovementControllerType.Passenger));
            if (!BoatControllerHandoff.hasServerControl(firstPilot, firstPilot, boat, serverMount)
                    || !Objects.equals(nativeMount.getAnchorNodeName(), serverMount.getAnchorNodeName())
                    || !nativeMount.getAttachmentOffset().equals(serverMount.getAttachmentOffset())) {
                throw new AssertionError("The controller must change without moving the pilot's seat.");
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
            expect("Stop rowing before dismount", true, BoatDismountSystem.canClearRider(boat, serverMount));
            expect("Leave another mount's animation alone", false,
                    BoatDismountSystem.canClearRider(boat, store.getComponent(firstPilot, mountType)));
            store.removeEntity(boat, RemoveReason.REMOVE);
            if (!BoatDismountSystem.finishDismount(store, mountType, nextPilot, boat)
                    || store.getComponent(nextPilot, mountType) != null
                    || !BoatDismountSystem.finishDismount(store, mountType, nextPilot, boat)) {
                throw new AssertionError("Boat removal must release passengers even if native cleanup already ran.");
            }
            expect("Stop rowing after dismount", true,
                    BoatDismountSystem.canClearRider(boat, store.getComponent(nextPilot, mountType)));
            if (BoatDismountSystem.finishDismount(store, mountType, firstPilot, boat)
                    || !BoatControllerHandoff.isDriverMount(store.getComponent(firstPilot, mountType), otherBoat)) {
                throw new AssertionError("A late dismount must leave another boat's driver attached.");
            }
            var packet = BoatDismountSystem.removeMountUpdate(42);
            if (packet.removed != null || packet.updates == null || packet.updates.length != 1
                    || packet.updates[0].networkId != 42 || packet.updates[0].removed == null
                    || packet.updates[0].removed.length != 1 || packet.updates[0].removed[0] != ComponentUpdateType.Mounted) {
                throw new AssertionError("The local update must remove only the rider's mount component.");
            }
        } finally {
            registry.shutdown();
        }
        System.out.println("Passed controller handoff scenarios.");
        System.out.println("Passed reverse and dismount shore step scenarios.");
        System.out.println("Passed pilot animation scenarios.");
    }

    private static void checkLavaHeights() {
        class Sample extends FluidSection {
            Fluid fluid;
            boolean allowLevel;

            @Override
            public Fluid getFluid(int x, int y, int z) {
                return fluid;
            }

            @Override
            public byte getFluidLevel(int x, int y, int z) {
                if (!allowLevel) throw new AssertionError("Only lava needs a level lookup");
                return (byte) y;
            }
        }
        var sample = new Sample();
        expect("missing fluid section", 0, BoatFluidReader.fluidLavaHeight(null, 0, 1, 0));
        expect("empty cell", 0, BoatFluidReader.fluidLavaHeight(sample, 0, 1, 0));
        for (String fx : new String[]{null, "Water", "Slime", "Unknown", "Lava"}) {
            sample.fluid = new Fluid("Water".equals(fx) ? "Tar_Source" : "Test") {
                @Override public String getFluidFXId() { return fx; }
                @Override public int getMaxFluidLevel() { return 8; }
            };
            sample.allowLevel = "Lava".equals(fx);
            for (int level = 0; level <= 9; level++) {
                double expected = sample.allowLevel ? Math.min(1, level / 8.0) : 0;
                expect("lava height for " + fx, expected, BoatFluidReader.fluidLavaHeight(sample, 0, level, 0));
            }
        }
    }

    @SuppressWarnings("DataFlowIssue")
    private static void checkSectionReuse() {
        class Sections extends ChunkStore {
            Ref<ChunkStore> next;
            int lookups;

            Sections() {
                super(null);
            }

            @Override
            public boolean supportsCubicSections() {
                return true;
            }

            @Override
            public Ref<ChunkStore> getChunkSectionReferenceAtBlock(int x, int y, int z) {
                lookups++;
                return next;
            }
        }
        var chunks = new Sections();
        var registry = new ComponentRegistry<ChunkStore>();
        var store = registry.addStore(chunks, new EmptyResourceStorage());
        try {
            try (var reader = BoatFluidReader.acquire(chunks)) {
                var water = BoatWaterSurface.Fluid.WATER;
                var none = BoatWaterSurface.Fluid.NONE;
                if (reader.contactAt(0, 0, 0, 0, true) != water
                        || reader.contactAt(0, 0, 0, 0, false) != none || reader.waterAt(0, 0, 0) != null) {
                    throw new AssertionError("Only hull probes opting in can assume water in unloaded sections");
                }
                chunks.lookups = 0;
                if (reader.loaded(-1, 0, 0)) throw new AssertionError("Missing section reported as loaded");
                var first = Objects.requireNonNull(store.addEntity(Archetype.empty(), AddReason.SPAWN));
                chunks.next = first;
                int size = ChunkUtil.SIZE;
                if (reader.sectionAt(-1, 0, 0) != first || reader.sectionAt(-size, size - 1, size - 1) != first
                        || chunks.lookups != 2) {
                    throw new AssertionError("Retry missing sections and reuse the first valid reference");
                }
                var second = Objects.requireNonNull(store.addEntity(Archetype.empty(), AddReason.SPAWN));
                chunks.next = second;
                if (reader.sectionAt(0, 0, 0) != second || reader.sectionAt(1, 0, 0) != second
                        || reader.sectionAt(-1, 0, 0) != first || chunks.lookups != 3) {
                    throw new AssertionError("Boundary crossings must preserve both cached sections");
                }
                chunks.next = null;
                if (reader.loaded(-1, size, 0) || reader.loaded(-1, 0, -1)) {
                    throw new AssertionError("A different Y or Z section must be checked independently");
                }
                expect("unloaded lava section", 0, reader.lavaHeight(-1, size, 0));
                var third = Objects.requireNonNull(store.addEntity(Archetype.empty(), AddReason.SPAWN));
                chunks.next = third;
                int before = chunks.lookups;
                if (reader.sectionAt(-1, size, 0) != third || reader.sectionAt(-1, size + 1, 0) != third
                        || reader.sectionAt(0, 0, 0) != second || reader.sectionAt(-1, 0, 0) != first
                        || chunks.lookups != before + 1) {
                    throw new AssertionError("A third section must be cached without displacing either neighbour");
                }
                store.removeEntity(second, RemoveReason.REMOVE);
                chunks.next = null;
                if (reader.sectionAt(0, 0, 0) != null) throw new AssertionError("Invalid neighbour was reused");
                chunks.next = Objects.requireNonNull(store.addEntity(Archetype.empty(), AddReason.SPAWN));
                if (reader.sectionAt(0, 0, 0) != chunks.next) throw new AssertionError("Reloaded neighbour was missed");
                chunks.next = null;
                store.removeEntity(first, RemoveReason.REMOVE);
                if (reader.sectionAt(-1, 0, 0) != null) throw new AssertionError("Invalid section was reused");
                chunks.next = Objects.requireNonNull(store.addEntity(Archetype.empty(), AddReason.SPAWN));
                if (reader.sectionAt(-1, 0, 0) != chunks.next) throw new AssertionError("Reloaded section was missed");
                try (var nested = BoatFluidReader.acquire(new Sections())) {
                    if (nested == reader || nested.sectionAt(-1, 0, 0) != null
                            || reader.sectionAt(-1, 0, 0) != chunks.next) {
                        throw new AssertionError("Nested probes must not replace the active reader");
                    }
                }
            }
            var other = new Sections();
            other.next = Objects.requireNonNull(store.addEntity(Archetype.empty(), AddReason.SPAWN));
            checkReaderReuse(chunks, other, other.next);
        } finally {
            registry.shutdown();
        }
    }

    @SuppressWarnings("DataFlowIssue")
    private static void checkEnvironmentReuse() {
        class ProbeStore extends ChunkStore {
            final Vector3d last = new Vector3d();

            ProbeStore() {
                super(null);
            }

            @Override
            public Ref<ChunkStore> getChunkSectionReferenceAtBlock(int x, int y, int z) {
                last.set(x, y, z);
                return null;
            }

            void checkProbe(BoatEnvironment environment, Vector3d position, BoatHull hull) {
                last.set(Double.NaN);
                environment.sampleSurface(false);
                // An empty column is scanned down to the block below the keel.
                expect("probe X", Math.floor(hull.worldX(position, hull.x(), hull.z())), last.x);
                expect("probe Y", Math.floor(position.y + hull.bottom()) - 1, last.y);
                expect("probe Z", Math.floor(hull.worldZ(position, hull.x(), hull.z())), last.z);
            }
        }
        var first = new ProbeStore();
        var second = new ProbeStore();
        var start = new Vector3d(2, 5, 3);
        var end = new Vector3d(-12, 8, 24);
        var initial = new BoatCollisionBoxes(new Box(-1, 0, -1, 1, 1, 2), 0);
        var changed = new BoatCollisionBoxes(new Box(-1, -0.5, -1, 1, 1, 4), (float) (Math.PI / 2));
        BoatEnvironment previous;
        BoatEnvironment.Contact previousContact;
        try (var fluids = BoatFluidReader.acquire(first); var outer = BoatEnvironment.acquire(fluids, null)) {
            previous = outer;
            outer.prepare(start, initial);
            var water = new BoatWaterSurface.Surface(5, BoatWaterSurface.Fluid.WATER, false);
            previousContact = outer.observe(water, true, false, false, false, false);
            try (var nestedFluids = BoatFluidReader.acquire(second);
                 var nested = BoatEnvironment.acquire(nestedFluids, null)) {
                if (nested == outer) throw new AssertionError("Nested boats must have independent environments");
                nested.prepare(end, changed);
                var dry = nested.observe(BoatWaterSurface.Surface.NONE, true, false, false, false, false);
                if (dry == previousContact || dry.afloat() || !previousContact.afloat()
                        || previousContact.waterSurface() != 5) {
                    throw new AssertionError("Nested probes must preserve the outer boat's contact");
                }
                second.checkProbe(nested, end, changed.hull);
            }
            first.checkProbe(outer, start, initial.hull);
        }
        try (var fluids = BoatFluidReader.acquire(second); var next = BoatEnvironment.acquire(fluids, null)) {
            if (next != previous) throw new AssertionError("Sequential updates must reuse the environment");
            next.prepare(end, changed);
            var contact = next.observe(BoatWaterSurface.Surface.NONE, true, false, false, false, false);
            if (contact != previousContact || contact.afloat() || !Double.isNaN(contact.waterSurface())
                    || contact.support() != BoatHull.Support.NONE) {
                throw new AssertionError("A dry update must reuse the contact without retaining water");
            }
            second.checkProbe(next, end, changed.hull);
        }
    }

    private static void checkReaderReuse(ChunkStore firstWorld, ChunkStore secondWorld, Ref<ChunkStore> expected) {
        BoatFluidReader previous;
        try (var reader = BoatFluidReader.acquire(firstWorld)) {
            previous = reader;
            for (int i = 0; i < 3; i++) {
                if (reader.sectionAt(i * ChunkUtil.SIZE, 0, 0) == null) throw new AssertionError("Missing test section");
            }
        }
        try (var reader = BoatFluidReader.acquire(secondWorld)) {
            if (reader != previous) throw new AssertionError("Sequential updates must reuse the reader");
            for (int i = 0; i < 3; i++) {
                if (reader.sectionAt(i * ChunkUtil.SIZE, 0, 0) != expected) {
                    throw new AssertionError("Section references must not survive across updates");
                }
            }
        }
    }

    private static void checkBankTurnHandoff(Ref<EntityStore> pilot) {
        var start = new Vector3d(0, 117, 0);
        // Horizontal corrections observed on the refresh tick in TEST.
        for (var corrected : List.of(new Vector3d(3.588274148569326E-5, 117, 5.363756645238027E-5),
                new Vector3d(0.0027753910571846063, 117, 1.1538679063960444E-4))) {
            for (int throttle : new int[]{-1, 0, 1}) {
                for (int turn : new int[]{-1, 1}) {
                    var state = new BoatInertiaSystem.Inertia();
                    var fluid = BoatWaterSurface.Surface.NONE;
                    if (!BoatInertiaSystem.hasLandInput(true, throttle, turn) ||
                            BoatInertiaSystem.canStartBankTurn(turn, false, start, corrected, fluid, 117) ||
                            !BoatInertiaSystem.canStartBankTurn(turn, false, start, start, fluid, 117) ||
                            state.readyForPassenger(pilot)) {
                        throw new AssertionError("A bank turn must start with a stationary sprint and hull refresh");
                    }
                    boolean turnRequested = BoatInertiaSystem.canStartBankTurn(turn, pilot.equals(state.refreshDriver()),
                            start, corrected, fluid, 117);
                    boolean keep = BoatInertiaSystem.keepsServerControl(false, false, BoatHull.Support.SOLID, turnRequested);
                    if (!state.readyForPassenger(keep ? pilot : null)
                            || BoatInertiaSystem.keepsServerControl(false, false, BoatHull.Support.NONE, turnRequested)) {
                        throw new AssertionError("Only a supported bank turn should survive the refresh correction");
                    }
                }
            }
        }
    }

    private static void checkHullRefresh(Ref<EntityStore> pilot, Ref<EntityStore> replacement) {
        var state = new BoatInertiaSystem.Inertia();
        if (state.readyForPassenger(pilot) || state.refreshDriver() != pilot) {
            throw new AssertionError("The first tick must request a hull refresh for the driver.");
        }
        if (state.readyForPassenger(null) || state.refreshDriver() != null) {
            throw new AssertionError("Returning to fluid must cancel the pending switch.");
        }
        if (state.readyForPassenger(pilot) || state.readyForPassenger(replacement)
                || state.refreshDriver() != replacement) {
            throw new AssertionError("A replacement driver must receive a separate hull refresh.");
        }
        if (!state.readyForPassenger(replacement) || state.refreshDriver() != null) {
            throw new AssertionError("Only the same driver can switch to Passenger on the next tick.");
        }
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
        BoatAnimations.RiderAnimationSender send =
                (_, pilot, animation) -> updates.add(new Update(pilot, animation));
        animations.updateRiderAnimation(null, firstPilot, firstPilot, "RowForward", send);
        animations.updateRiderAnimation(null, firstPilot, firstPilot, "RowForward", send);
        if (!updates.equals(List.of(new Update(firstPilot, "RowForward")))) {
            throw new AssertionError("An unchanged rowing animation must not be sent twice.");
        }
        updates.clear();
        animations.updateRiderAnimation(null, firstPilot, nextPilot, "RowForward", send);
        if (!updates.equals(List.of(new Update(firstPilot, null), new Update(nextPilot, "RowForward")))) {
            throw new AssertionError("The previous pilot must stop rowing when the driver changes.");
        }
        updates.clear();
        // The hull reaches fluid after rowing starts. Stop before releasing the driver.
        animations.updateRiderAnimation(null, nextPilot, null, null, send);
        animations.updateRiderAnimation(null, nextPilot, null, null, send);
        animations.updateRiderAnimation(null, null, null, null, send);
        if (!updates.equals(List.of(new Update(nextPilot, null)))) {
            throw new AssertionError("Returning to Boat and then dismounting must stop rowing exactly once.");
        }
    }

    @SuppressWarnings("DataFlowIssue")
    private static EntityStore createTestEntityStore() {
        // These ECS tests only operate on mount components and do not start a world.
        return new EntityStore(null);
    }

    private static MountedComponent mount(Ref<EntityStore> boat, int seat, MovementControllerType controller) {
        return MountedComponent.forEntity(boat, seat, "Seat", new Vector3f(0, 0.25f, -0.5f), controller);
    }
}
