package org.immersiveboats.boat;

import com.google.gson.JsonParser;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.protocol.InputActionConfig;
import com.hypixel.hytale.protocol.InputKey;
import com.hypixel.hytale.server.core.modules.collision.CollisionResult;
import com.hypixel.hytale.server.core.modules.collision.MovingBoxBoxCollisionEvaluator;
import org.immersiveboats.settings.BoatPhysicsSettings.IceTuning;
import org.immersiveboats.settings.BoatPhysicsSettings.LandTuning;
import org.joml.Vector3d;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Map;

public final class BoatInertiaChecks {
    private static void checkSupportProbeReuse() {
        var first = BoatHull.SupportProbe.prepare(new Vector3d(10, 5, -2));
        var start = first.start;
        var down = first.down;
        var result = first.result;
        result.newCollision().collisionStart = 0.25;
        result.getConfig().clear();
        result.getConfig().setCollideWithDamageBlocks(true);
        down.zero();

        var position = new Vector3d(-3, 0, 7);
        var next = BoatHull.SupportProbe.prepare(position);
        if (next.result != result || next.start != start || next.down != down) {
            throw new AssertionError("A second support probe should reuse its result and vectors");
        }
        if (result.getFirstBlockCollision() != null || result.getConfig().extraBlockCollisionFilter == null
                || result.getConfig().isCollidingWithDamageBlocks()) {
            throw new AssertionError("New support probes must discard hits and restore collision filters");
        }
        expect("probe leaves boat position intact", new Vector3d(-3, 0, 7), position);
        expect("probe starts above the new position", new Vector3d(-3, 0.01, 7), start);
        expect("probe restores downward travel", new Vector3d(0, -0.06, 0), down);
    }

    private static void checkNpcSweptBounds() {
        var boxes = new Box[]{
                new Box(-1, 0, -1.5, 0.5, 0.5, 0),
                new Box(-0.5, 0, 0, 1, 0.5, 1.5)
        };
        var start = new Vector3d(-18, 12, 42);
        var npc = new Box(-0.3, 0, -0.3, 0.3, 1.8, 0.3);
        var large = new Box(-3, -1, -2, 1, 2, 2);
        var path = BoatNpcCollisions.SweptBounds.of(boxes, new Vector3d(0, 0, 6));
        var beside = new Vector3d(-15, 12, 45);
        if (path.intersects(start, npc, beside) || !path.intersects(start, large, beside)
                || path.intersects(start, npc, new Vector3d(-18, 14, 45))
                || !path.intersects(start, npc, new Vector3d(-16.7, 12, 45))) {
            throw new AssertionError("NPC filtering must account for size, height and edge contact");
        }
        var shortPath = BoatNpcCollisions.SweptBounds.of(new Box[]{boxes[0]}, new Vector3d(-1, 0, 0));
        if (shortPath != path || shortPath.intersects(start, large, beside)
                || !shortPath.intersects(start, npc, new Vector3d(-20, 12, 41))) {
            throw new AssertionError("Reused bounds must match the new hull and travel direction");
        }

        var sweep = new MovingBoxBoxCollisionEvaluator();
        sweep.setCheckForOnGround(false);
        var offset = new Vector3d();
        for (var travel : List.of(new Vector3d(0, 0, 6), new Vector3d(-4, 0, -3),
                new Vector3d(0, 2, 0), new Vector3d(0, -3, 0))) {
            var bounds = BoatNpcCollisions.SweptBounds.of(boxes, travel);
            for (var target : List.of(npc, large)) {
                for (int x = -6; x <= 5; x++) {
                    for (int y = -5; y <= 3; y++) {
                        for (int z = -6; z <= 9; z++) {
                            offset.set(start).add(x, y, z);
                            if (bounds.intersects(start, target, offset)) {
                                continue;
                            }
                            for (var box : boxes) {
                                if (BoatNpcCollisions.contactFraction(sweep, box, start, travel, target, offset) < 1) {
                                    throw new AssertionError("NPC filter discarded a hit at " + offset);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private static void checkDriftHitReuse() {
        var result = new CollisionResult();
        var bow = new Box(-1, 0, 0, 1, 1, 1);
        var stern = new Box(-1, 0, -1, 1, 1, 0);
        var hit = result.newCollision();
        hit.collisionStart = 0.4;
        hit.x = 7;
        hit.y = 4;
        hit.z = -3;
        hit.collisionNormal.set(-1, 0, 0);
        var first = BoatTrajectory.DriftHit.nearest(null, hit, bow);
        result.reset();
        var next = result.newCollision();
        next.x = 9;
        next.y = 5;
        next.z = 2;
        next.collisionNormal.set(0, 0, 1);
        for (double start : new double[]{0.8, 0.4}) {
            next.collisionStart = start;
            var nearest = BoatTrajectory.DriftHit.nearest(first, next, stern);
            if (!new BoatTrajectory.DriftHit(0.4, 7, 4, -3, -1, 0, BoatHull.Support.NONE, bow).equals(nearest)) {
                throw new AssertionError("Reusing the collision result must preserve the earliest hull contact");
            }
        }
        next.collisionStart = 0.2;
        var closer = BoatTrajectory.DriftHit.nearest(first, next, stern);
        if (!new BoatTrajectory.DriftHit(0.2, 9, 5, 2, 0, 1, BoatHull.Support.NONE, stern).equals(closer)) {
            throw new AssertionError("An earlier hit must replace the contact and its hull box");
        }
    }

    private static void checkFluidControl() {
        var fluid = BoatWaterSurface.sample(0, 1, 0, true,
                (_, y, _) -> y == 0 ? new BoatWaterSurface.WaterBlock(1, 1, BoatWaterSurface.Fluid.SLIME) : null);
        if (fluid.fluid() != BoatWaterSurface.Fluid.SLIME || fluid.falling()) {
            throw new AssertionError("A slime source should provide a buoyant slime surface.");
        }
    }

    private static void checkSectionLookups() {
        int size = ChunkUtil.SIZE;
        var boxes = new Box[4];
        for (int i = 0; i < boxes.length; i++) {
            boxes[i] = new Box(-1, 0, i, 1, 1, i + 1);
        }
        var start = new Vector3d(2, 0, size - 5);
        int[] queries = {0};
        BoatTrajectory.Storage local = (x, y, z) -> {
            queries[0]++;
            return x == 0 && y == 0 && z == 0;
        };
        var toEdge = new Vector3d(0, 0, 1);
        if (!BoatTrajectory.pathLoaded(local, boxes, start, toEdge) || queries[0] != 1) {
            throw new AssertionError("Four hull boxes in one section should require one lookup");
        }
        if (BoatTrajectory.pathLoaded((_, _, _) -> false, boxes, start, toEdge)) {
            throw new AssertionError("A later sweep must detect an unloaded section");
        }
        queries[0] = 0;
        if (BoatTrajectory.pathLoaded(local, boxes, start, new Vector3d(0, 0, 1.01)) || queries[0] != 2) {
            throw new AssertionError("The bow entering a second section must trigger a new lookup");
        }
    }

    private static void checkLoadedPaths() {
        int size = ChunkUtil.SIZE;
        var boxes = new Box[]{new Box(-1, 0, -1, 1, 1, 1)};
        BoatTrajectory.Storage local = (x, y, z) -> x == 0 && y == 0 && z == 0;
        var start = new Vector3d(size - 2, size - 1, 1);
        if (!BoatTrajectory.pathLoaded(local, boxes, start, new Vector3d(1, 0, 0))
                || BoatTrajectory.pathLoaded(local, boxes, start, new Vector3d(1.01, 0, 0))
                || BoatTrajectory.pathLoaded(local, boxes, start, new Vector3d(0, 0, -0.01))
                || BoatTrajectory.pathLoaded(local, boxes, start, new Vector3d(0, 0.01, 0))) {
            throw new AssertionError("Only crossing a section boundary should require its storage");
        }
        var travel = new Vector3d(2 * size, 0, 0);
        if (BoatTrajectory.pathLoaded((x, _, _) -> x != size, boxes, start, travel)
                || BoatTrajectory.pathLoaded((x, _, _) -> x != 0, boxes, start, travel)
                || !BoatTrajectory.pathLoaded((_, _, _) -> true, boxes, start, travel)) {
            throw new AssertionError("Drift must require loaded start, intermediate and destination sections");
        }
    }

    private static void checkInputSettingsCache() throws IOException {
        var path = Files.createTempFile("boat-controls-", ".json");
        try {
            var settings = new LocalBoatControls.InputSettings(path);
            String original = """
                    {"InputActions":{"Sprint":{"Bindings":[{"SourceType":0,"Scancode":4}]}}}
                    """;
            Files.writeString(path, original);
            var first = settings.read(false);
            if (first == null || settings.read(false) != first) {
                throw new AssertionError("Unchanged controls should reuse the parsed input actions");
            }
            var time = Files.getLastModifiedTime(path);
            Files.writeString(path, original.replace(":4", ":5"));
            Files.setLastModifiedTime(path, FileTime.fromMillis(time.toMillis() + 5000));
            var changed = settings.read(false);
            if (changed == null || changed == first) throw new AssertionError("Same-size edit was missed");
            var config = new InputActionConfig();
            LocalBoatControls.applyKeyboardBinding(config, changed.getAsJsonObject("Sprint"));
            if (config.scancode != InputKey.B) throw new AssertionError("Edited key was not applied");
            var reconnect = settings.read(true);
            if (reconnect == changed || !changed.equals(reconnect)) {
                throw new AssertionError("Reconnecting should reload the current bindings");
            }
            var modified = Files.getLastModifiedTime(path);
            for (String partial : List.of("{", "{}")) {
                Files.writeString(path, partial);
                Files.setLastModifiedTime(path, modified);
                if (settings.read(false) != null) throw new AssertionError("Incomplete settings must be retried");
            }
            Files.delete(path);
            if (settings.read(false) != null) throw new AssertionError("Missing settings must not be sent");
            Files.writeString(path, original);
            Files.setLastModifiedTime(path, modified);
            if (!first.equals(settings.read(false))) throw new AssertionError("Restored controls were missed");
        } finally {
            Files.deleteIfExists(path);
        }
    }

    static void main() throws IOException {
        checkInputSettingsCache();
        checkSupportProbeReuse();
        checkNpcSweptBounds();
        checkDriftHitReuse();
        checkSectionLookups();
        checkLoadedPaths();
        checkFluidControl();
        for (String fx : List.of("Slime", "Water", "Lava")) {
            if (BoatFluidReader.contact(fx, fx, 1, 1, 0, 0) == BoatWaterSurface.Fluid.NONE) {
                throw new AssertionError("Expected navigable fluid for " + fx);
            }
        }
        if (BoatFluidReader.contact("Unknown", "Unknown", 1, 1, 0, 0) != BoatWaterSurface.Fluid.NONE
                || BoatFluidReader.contact("Water", "Water", 0, 8, 0, 0) != BoatWaterSurface.Fluid.NONE) {
            throw new AssertionError("Unknown or empty fluids should not be navigable.");
        }
        for (String id : List.of("Tar", "Tar_Source", "Tar_Void", "Tar_Void_Source")) {
            if (BoatFluidReader.contact(id, "Water", 1, 1, 0, 1) != BoatWaterSurface.Fluid.TAR) {
                throw new AssertionError("Expected tar for " + id);
            }
        }
        if (BoatFluidReader.contact("Water_Source", "Water", 1, 1, 0, 1) != BoatWaterSurface.Fluid.WATER) {
            throw new AssertionError("Tar settings must not affect water.");
        }
        for (var type : BoatWaterSurface.Fluid.values()) {
            int speed = BoatInertiaSystem.fluidSpeedPercent(type, 1, 25, 37, 64);
            int expected = switch (type) {
                case SLIME -> 1;
                case LAVA -> 25;
                case TAR -> 37;
                case POISON -> 64;
                case WATER, NONE -> 100;
            };
            if (speed != expected) {
                throw new AssertionError("Wrong speed for " + type);
            }
        }
        var result = new Vector3d();
        BoatInertiaSystem.sampleVelocity(new Vector3d(), new Vector3d(0.2, 0.1, -0.1), 0.05, result);
        expect("dismount momentum follows horizontal travel", new Vector3d(4, 0, -2), result);
        BoatInertiaSystem.sampleVelocity(new Vector3d(), new Vector3d(8, 0, 0), 0.05, result);
        expect("an out-of-range position sample carries no momentum", new Vector3d(), result);

        var entity = BoatHull.of(new Box(-0.3, 0, -0.3, 0.3, 1.8, 0.3), 0);
        var boat = BoatHull.of(new Box(-0.9, 0, -1, 0.9, 0.5, 1), 0);
        var origin = new Vector3d();
        var incoming = new Vector3d(-1.45, 0, 0);
        var contact = new Vector3d(-1.25, 0, 0);
        var solver = new BoatImpacts.ImpactSolver();
        if (solver.prepare(origin, origin, 1)
                || solver.prepare(origin, new Vector3d(Math.nextDown(BoatImpacts.MIN_CLOSING_SPEED), 0, 0), 1)
                || solver.prepare(origin, new Vector3d(8, 0, 0), 0.1)
                || solver.prepare(origin, new Vector3d(0.5, 1.1, 0), 0.1)
                || !solver.prepare(origin, new Vector3d(BoatImpacts.MIN_CLOSING_SPEED, 0, 0), 1)) {
            throw new AssertionError("Only valid samples at or above the speed threshold need an impact sweep.");
        }
        result = solver.impact(entity, incoming, contact, boat, origin, origin, 0.1, false);
        expect("side impact pushes an empty boat", new Vector3d(1.1, 0, 0), result);
        var saved = new Vector3d(result);
        var stationary = solver.impact(entity, contact, contact, boat, origin, origin, 0.1, false);
        if (stationary != result) {
            throw new AssertionError("Consecutive candidates should reuse the impulse vector");
        }
        expect("stationary candidate clears the previous impulse", origin, stationary);
        expect("copied impulse survives reuse", new Vector3d(1.1, 0, 0), saved);
        result = solver.impact(entity, contact, incoming, boat, origin, origin, 0.1, false);
        expect("departing entity adds no impulse", origin, result);
        result = solver.impact(entity, new Vector3d(1.45, 0, 0), new Vector3d(1.25, 0, 0), boat, origin, origin,
                0.1, false);
        expect("a side impact from the opposite bank pushes in the opposite direction", new Vector3d(-1.1, 0, 0), result);
        result = solver.impact(entity, new Vector3d(1.25, 0, 0), new Vector3d(1.45, 0, 0), boat, origin, origin,
                0.1, false);
        expect("a contact departing the opposite side adds no impulse", origin, result);
        if (!BoatImpacts.isDeckMovement(boat, origin, origin, new Vector3d(0, 0.2, 0),
                new Vector3d(1.25, 0.2, 0), entity.bottom())
                || BoatImpacts.isDeckMovement(boat, origin, origin, incoming, contact, entity.bottom())) {
            throw new AssertionError("Stepping off the deck must not count as a lateral impact.");
        }
        result = solver.impact(entity, incoming, contact, boat, origin, new Vector3d(2, 0, 0), 0.1,
                false);
        expect("entity traveling at the same speed adds no impulse", origin, result);
        result = solver.impact(boat, new Vector3d(0, 0, -2.3), new Vector3d(0, 0, -2.1), boat, origin,
                origin, 0.1, true);
        expect("boat-to-boat impact transfers momentum", new Vector3d(0, 0, 1.6), result);
        expectYaw("turning right is rate limited even after a long tick",
                -0.22, BoatInertiaSystem.steerBoat(0, -1, 0.5));
        expectYaw("turning left changes the heading",
                0.22, BoatInertiaSystem.steerBoat(0, 1, 0.1));
        expectYaw("steering crosses the angle boundary by the shortest route",
                3.1f + 0.22 - Math.TAU, BoatInertiaSystem.steerBoat(3.1f, 1, 0.1));
        expectYaw("no steering input keeps the current heading",
                1.0, BoatInertiaSystem.steerBoat(1, 0, 0.1));

        checkLocalControlPaths();
        var binding = new InputActionConfig();
        binding.scancode = InputKey.W;
        LocalBoatControls.applyKeyboardBinding(binding, JsonParser.parseString("""
                {"Bindings":[{"SourceType":3,"GamepadAxis":1,"AxisNegative":true},{"SourceType":0,"Scancode":82}]}
                """).getAsJsonObject());
        if (binding.scancode != InputKey.Up || binding.keycode != null) {
            throw new AssertionError("The saved forward key should change from W to Up.");
        }
        LocalBoatControls.applyKeyboardBinding(binding, JsonParser.parseString("""
                {"Bindings":[{"SourceType":0,"Keycode":122,"RequiredModifiers":1}]}
                """).getAsJsonObject());
        if (binding.keycode != InputKey.Z || binding.scancode != null || binding.modifiers != 1) {
            throw new AssertionError("Logical keys and modifiers should replace the previous physical key.");
        }
        LocalBoatControls.applyKeyboardBinding(binding, JsonParser.parseString("""
                {"Bindings":[]}
                """).getAsJsonObject());
        if (binding.keycode != null || binding.scancode != null || binding.modifiers != 0) {
            throw new AssertionError("An explicitly cleared native binding should clear the boat binding.");
        }
        expectServerControl(true, false, BoatHull.Support.NONE, true);
        expectServerControl(true, false, BoatHull.Support.ICE, true);
        expectServerControl(false, false, BoatHull.Support.ICE, true);
        expectServerControl(true, true, BoatHull.Support.NONE, false);
        expectServerControl(true, false, BoatHull.Support.SOLID, true);
        expectServerControl(false, false, BoatHull.Support.SOLID, true);
        expectServerControl(false, true, BoatHull.Support.SOLID, false);
        expectServerControl(false, false, BoatHull.Support.NONE, false);
        var approach = new Vector3d(0, 0, -4);
        expect("a stalled water update preserves the approach speed on ice", approach,
                BoatInertiaSystem.surfaceEntryVelocity(origin, approach, 0.1, 0, 1));
        expect("a shortened water update preserves the approach speed on ice", approach,
                BoatInertiaSystem.surfaceEntryVelocity(new Vector3d(0, 0, -1), approach, 0.1, 0, 1));
        expect("an old approach cannot move a stopped boat", origin,
                BoatInertiaSystem.surfaceEntryVelocity(origin, approach, 0, 0, 1));
        expect("reverse input prevents restoring forward momentum", origin,
                BoatInertiaSystem.surfaceEntryVelocity(origin, approach, 0.1, 0, -1));
        expect("a backwards correction must not reverse the boat at the ice edge", approach,
                BoatInertiaSystem.surfaceEntryVelocity(new Vector3d(0, 0, 6), approach, 0.1, 0, 1));
        expect("a backwards correction cannot supply momentum without a valid approach", origin,
                BoatInertiaSystem.surfaceEntryVelocity(new Vector3d(0, 0, 6), approach, 0, 0, 1));
        expect("deliberate reverse motion retains its own velocity", new Vector3d(0, 0, 2),
                BoatInertiaSystem.surfaceEntryVelocity(new Vector3d(0, 0, 2), approach, 0.1, 0, -1));
        String[][] rowing = {
                {"RowBackwardTurnRight", "RowBackward", "RowBackwardTurnLeft"},
                {"RowTurnRight", "Idle", "RowTurnLeft"},
                {"RowForwardTurnRight", "RowForward", "RowForwardTurnLeft"}
        };
        for (int throttle = -1; throttle <= 1; throttle++) {
            for (int turn = -1; turn <= 1; turn++) {
                var actual = BoatAnimations.rowingAnimation(throttle, turn, false);
                var expected = rowing[throttle + 1][turn + 1];
                if (!expected.equals(actual)) {
                    throw new AssertionError("Expected rowing animation " + expected + ", got " + actual);
                }
                String rider = BoatAnimations.riderRowingAnimation(actual);
                if (!("Idle".equals(expected) ? "RowIdleGround" : expected).equals(rider)) {
                    throw new AssertionError("The rider should follow the boat's rowing animation, got " + rider);
                }
            }
        }
        if (!"RowIdle".equals(BoatAnimations.riderRowingAnimation("FloatIdle"))) {
            throw new AssertionError("The rider should use the floating rest pose while coasting in water.");
        }
        var ice = BoatInertiaSystem.GlideSurface.ICE;
        var water = BoatInertiaSystem.GlideSurface.WATER;
        var defaults = IceTuning.DEFAULT;
        var land = BoatInertiaSystem.GlideSurface.LAND;
        for (int throttle : new int[]{-1, 1}) {
            var stopped = new Vector3d();
            BoatInertiaSystem.GlideSurface.accelerateOnLand(stopped, 0, throttle, 0.1, 0);
            expect("zero percent disables land propulsion in both directions", new Vector3d(), stopped);
        }
        var landSpeed = new Vector3d(0, 0, -12);
        var landDefaults = LandTuning.DEFAULT;
        BoatInertiaSystem.GlideSurface.accelerateOnLand(landSpeed, 0, 1, 0.05, landDefaults.speedPercent());
        expect("held sprint preserves incoming speed on the first land step", new Vector3d(0, 0, -12), landSpeed);
        BoatInertiaSystem.GlideSurface.applyLandSprintDrag(landSpeed, 0.05, 83);
        expect("friction eases the transition", new Vector3d(0, 0, -12 * Math.exp(-0.15)), landSpeed);
        // Legacy level 50 migrated to 83%. Travel is integrated before the drag step.
        for (int tick = 0; tick < 300; tick++) {
            BoatInertiaSystem.GlideSurface.accelerateOnLand(landSpeed, 0, 1, 0.05, 83);
            if (tick == 299 && Math.abs(landSpeed.length() - (3 + 49.0 / 11)) > 0.05) {
                throw new AssertionError("Migrated land speed differs by more than half a percentage point");
            }
            BoatInertiaSystem.GlideSurface.applyLandSprintDrag(landSpeed, 0.05, 83);
        }
        landSpeed.zero();
        BoatInertiaSystem.GlideSurface.accelerateOnLand(landSpeed, 0, -1, 0.1, landDefaults.speedPercent());
        expect("the boat can reverse on land", new Vector3d(0, 0, 0.0375), landSpeed);
        land.applyDrag(landSpeed, 0.1, false, defaults);
        expect("land friction slows a coasting boat", new Vector3d(0, 0, 0.0375 * Math.exp(-0.3)), landSpeed);
        var shorelineSpeed = BoatInertiaSystem.shoreCoastVelocity(
                BoatInertiaSystem.surfaceEntryVelocity(origin, new Vector3d(0, 0, -6), 0.1, 0, 1));
        expect("shore entry keeps recent approach speed when the last water tick stopped at the lip",
                new Vector3d(0, 0, -1.5), shorelineSpeed);
        expect("a slow approach keeps its own speed", new Vector3d(0.3, 0, -0.4),
                BoatInertiaSystem.shoreCoastVelocity(new Vector3d(0.3, 2, -0.4)));
        land.applyDrag(shorelineSpeed, 0.1, false, defaults);
        expect("shore entry loses momentum to land friction", new Vector3d(0, 0, -1.5 * Math.exp(-0.3)),
                shorelineSpeed);
        var snow = BoatInertiaSystem.GlideSurface.forContact(false, false, true, false);
        var mud = BoatInertiaSystem.GlideSurface.forContact(false, true, false, false);
        if (snow != BoatInertiaSystem.GlideSurface.SNOW) throw new AssertionError("Missing snow contact");
        for (int ticks : new int[]{20, 30, 60}) {
            double dt = 1.0 / ticks;
            var snowVelocity = new Vector3d();
            var reference = new Vector3d();
            for (int tick = 0; tick < ticks; tick++) {
                BoatInertiaSystem.GlideSurface.accelerateOnFluid(snowVelocity, 0, 1, dt, 50);
                snow.applyDrag(snowVelocity, dt, true, defaults);
                water.accelerate(reference, 0, 1, dt, defaults);
                water.applyDrag(reference, dt, true, defaults);
            }
            expect("Snow at 50% without sprint", reference.mul(0.5), snowVelocity);
            var sliding = new Vector3d(snowVelocity);
            var dirt = new Vector3d(snowVelocity);
            var frozen = new Vector3d(snowVelocity);
            for (int tick = 0; tick < ticks; tick++) {
                snow.applyDrag(sliding, dt, false, defaults);
                land.applyDrag(dirt, dt, false, defaults);
                ice.applyDrag(frozen, dt, false, defaults);
            }
            expect("Snow coasting is independent of tick rate", snowVelocity.mul(Math.exp(-1.5)), sliding);
            if (!(dirt.length() < sliding.length() && sliding.length() < frozen.length())) {
                throw new AssertionError("Snow must glide farther than land and less than ice");
            }
        }
        for (double dt : new double[]{1.0 / 20, 1.0 / 30, 1.0 / 60}) {
            var onLand = new Vector3d();
            var inMud = new Vector3d();
            for (int tick = 0; tick < 600; tick++) {
                BoatInertiaSystem.GlideSurface.accelerateOnLand(onLand, 0, 1, dt, landDefaults.speedPercent());
                BoatInertiaSystem.GlideSurface.applyLandSprintDrag(onLand, dt, landDefaults.speedPercent());
                BoatInertiaSystem.GlideSurface.accelerateOnFluid(inMud, 0, 1.5, dt, 10);
                mud.applyDrag(inMud, dt, true, defaults);
            }
            expect("default land speed is half of wet mud", new Vector3d(inMud).mul(0.5), onLand);
        }
        for (int setting = 1; setting <= 100; setting++) {
            double factor = setting / 100.0;
            var entering = new Vector3d(8, 0, 0);
            BoatInertiaSystem.GlideSurface.accelerateOnFluid(entering, 0, 0, 0.05, setting);
            if (entering.length() > BoatInertiaSystem.MAX_SPEED * factor + 1e-9) {
                throw new AssertionError("Incoming momentum must respect the fluid speed limit.");
            }
            var landSprint = new Vector3d();
            var waterSprint = new Vector3d();
            var inWater = new Vector3d();
            var inMud = new Vector3d();
            for (int tick = 0; tick < 200; tick++) {
                water.accelerate(waterSprint, 0, 1.5, 0.05, defaults);
                BoatInertiaSystem.GlideSurface.accelerateOnLand(landSprint, 0, 1, 0.05, setting);
                water.applyDrag(waterSprint, 0.05, true, defaults);
                BoatInertiaSystem.GlideSurface.applyLandSprintDrag(landSprint, 0.05, setting);
                expect("land speed relative to water", new Vector3d(waterSprint).mul(factor), landSprint);
                water.accelerate(inWater, 0, 1, 0.05, defaults);
                BoatInertiaSystem.GlideSurface.accelerateOnFluid(inMud, 0, 1, 0.05, setting);
                water.applyDrag(inWater, 0.05, true, defaults);
                mud.applyDrag(inMud, 0.05, true, defaults);
                expect("mud speed relative to water", new Vector3d(inWater).mul(factor), inMud);
            }
        }
        var iceSpeed = new Vector3d();
        var waterSpeed = new Vector3d();
        ice.accelerate(iceSpeed, 0, 1, 0.05, defaults);
        water.accelerate(waterSpeed, 0, 1, 0.05, defaults);
        if (iceSpeed.length() >= waterSpeed.length()) {
            throw new AssertionError("Ice acceleration from rest should be lower.");
        }
        for (int tick = 0; tick < 600; tick++) {
            ice.accelerate(iceSpeed, 0, 1, 0.05, defaults);
            water.accelerate(waterSpeed, 0, 1, 0.05, defaults);
            ice.applyDrag(iceSpeed, 0.05, true, defaults);
            water.applyDrag(waterSpeed, 0.05, true, defaults);
        }
        if (iceSpeed.length() <= waterSpeed.length()) {
            throw new AssertionError("Steady speed under throttle should be higher on ice.");
        }
        iceSpeed.set(0, 0, -13);
        waterSpeed.set(iceSpeed);
        water.accelerate(waterSpeed, 0, 1, 0.05, defaults);
        expect("water entry preserves incoming speed before drag", iceSpeed, waterSpeed);
        var waterFluid = BoatWaterSurface.Fluid.WATER;
        for (double initial : new double[]{8, 12, 24}) {
            var exitSpeed = new Vector3d(0, 0, -initial);
            boolean momentum = BoatInertiaSystem.carriesIceSpeed(true, false, BoatWaterSurface.Fluid.NONE, exitSpeed);
            for (int tick = 0; tick < 240; tick++) {
                int throttle = tick < 80 ? 1 : 0;
                momentum = BoatInertiaSystem.carriesIceSpeed(momentum, true, waterFluid, exitSpeed);
                if (!momentum) {
                    if (throttle != 0 || exitSpeed.length() > BoatTrajectory.STOP_SPEED) {
                        throw new AssertionError("Premature handoff after leaving ice at " + initial);
                    }
                    break;
                }
                var motion = BoatMovement.piloted(true, false, false, true, BoatHull.Support.NONE);
                if (motion != BoatMovement.DRIVE) {
                    throw new AssertionError("Ice exit must continue moving on water.");
                }
                double before = exitSpeed.length();
                water.accelerate(exitSpeed, 0, throttle, 0.05, defaults);
                water.applyDrag(exitSpeed, 0.05, throttle != 0, defaults);
                if (exitSpeed.length() < before * 0.95) {
                    throw new AssertionError("Abrupt braking on water after ice.");
                }
            }
            if (momentum) {
                throw new AssertionError("Native controller should resume after coasting to a stop.");
            }
        }
        BoatInertiaSystem.carriesIceSpeed(false, true, waterFluid, iceSpeed);
        if (BoatInertiaSystem.carriesIceSpeed(true, true, BoatWaterSurface.Fluid.LAVA, iceSpeed)) {
            throw new AssertionError("Ice exit must be restricted to water following ice.");
        }
        ice.applyDrag(iceSpeed, 1, false, defaults);
        water.applyDrag(waterSpeed, 1, false, defaults);
        if (iceSpeed.length() <= waterSpeed.length()) {
            throw new AssertionError("A coasting boat should retain more momentum on ice.");
        }
        var custom = new IceTuning(12, 100, 400, 55, 100);
        iceSpeed.zero();
        ice.accelerate(iceSpeed, 0, 1, 0.1, custom);
        expect("the ice acceleration uses the slider value", new Vector3d(0, 0, -1.2), iceSpeed);
        for (int percent : new int[]{1, 50, 100, 149, 150, 167, 200}) {
            iceSpeed.set(0, 0, -30);
            ice.accelerate(iceSpeed, 0, 1, 0.1, new IceTuning(12, percent, 400, 55, 100));
            double expected = BoatInertiaSystem.MAX_SPEED * percent / 100.0;
            expect("ice speed percent " + percent, new Vector3d(0, 0, -expected), iceSpeed);
        }
        iceSpeed.set(0, 0, -4);

        ice.applyDrag(iceSpeed, 1, false, custom);
        expect("higher inertia reduces coasting drag", new Vector3d(0, 0, -4 * Math.exp(-0.055)), iceSpeed);
        checkSurfaceStep();
        checkMovementSelection();
        checkSurfaceStepResults();
        checkSurfaceStepAfterHandoff();
        var rebound = new Vector3d(0, 0, -10);
        double spin = BoatInertiaSystem.reboundOnIce(rebound, 0, 1, 0.3, -1, defaults);
        expect("a frontal collision reverses the normal velocity", new Vector3d(0, 0, 2.5), rebound);
        expectYaw("a frontal collision produces no spin", 0, (float) spin);
        rebound.set(3, 0, -10);
        double rightSpin = BoatInertiaSystem.reboundOnIce(rebound, 0, 1, 0.25, -1, defaults);
        expect("a glancing collision retains most of its tangential speed", new Vector3d(2.7, 0, 2.5), rebound);
        rebound.set(-3, 0, -10);
        double leftSpin = BoatInertiaSystem.reboundOnIce(rebound, 0, 1, -0.25, -1, defaults);
        if (rightSpin == 0 || Math.abs(rightSpin + leftSpin) > 1e-9) {
            throw new AssertionError("Mirrored glancing collisions should spin in opposite directions.");
        }
        rebound.set(2, 0, -0.1);
        BoatInertiaSystem.reboundOnIce(rebound, 0, 1, 0, -1, defaults);
        expect("a slow scrape slides without repeatedly rebounding", new Vector3d(1.8, 0, 0), rebound);
        var noRebound = new IceTuning(4, 20, 200, 0, 75);
        rebound.set(3, 0, -10);
        spin = BoatInertiaSystem.reboundOnIce(rebound, 0, 1, 0.25, -1, noRebound);
        expect("zero rebound still allows spin", new Vector3d(2.7, 0, 0), rebound);
        expectYaw("the rebound slider does not change spin", rightSpin, (float) spin);
        var noSpin = new IceTuning(4, 20, 200, 25, 0);
        rebound.set(3, 0, -10);
        spin = BoatInertiaSystem.reboundOnIce(rebound, 0, 1, 0.25, -1, noSpin);
        expect("zero spin still allows rebound", new Vector3d(2.7, 0, 2.5), rebound);
        expectYaw("zero spin suppresses rotation", 0, (float) spin);
        var sweep = new MovingBoxBoxCollisionEvaluator();
        sweep.setCheckForOnGround(false);
        var hullBox = new Box(-0.9, 0, -1, 0.9, 0.5, 1);
        var npcBox = new Box(-0.3, 0, -0.3, 0.3, 1.8, 0.3);
        var fastTravel = new Vector3d(0, 0, 4);
        double npcContact = BoatNpcCollisions.contactFraction(sweep, hullBox, origin, fastTravel,
                npcBox, new Vector3d(0, 0, 3));
        if (Math.abs(npcContact - 0.425) > 1e-9) {
            throw new AssertionError("A fast boat should stop at the first contact even if its final box clears the NPC.");
        }
        double besideNpc = BoatNpcCollisions.contactFraction(sweep, hullBox, origin, fastTravel,
                npcBox, new Vector3d(2, 0, 3));
        double backingAway = BoatNpcCollisions.contactFraction(sweep, hullBox, origin, new Vector3d(0, 0, -1),
                npcBox, new Vector3d(0, 0, 0.8));
        if (besideNpc != 1 || backingAway != 1) {
            throw new AssertionError("An NPC beside the path or an overlap that the boat leaves should not stop it.");
        }
        expectNpcDamage(true, 0, 0, false);
        expectNpcDamage(true, 0, 0.12, false);
        expectNpcDamage(true, 0, 1, false);
        expectNpcDamage(true, 0, 2.99, false);
        expectNpcDamage(true, 0, 3, true);
        expectNpcDamage(true, 0, 6, true);
        expectNpcDamage(false, 0, 30, false);
        expectNpcDamage(true, 0.1, 6, false);
        expectNpcDamage(true, 0, new Vector3d(2, 0, -3), true);
        expectNpcDamage(true, 0, new Vector3d(0, -6, 0), false);
        if (!"RowForwardFastTurnLeft".equals(BoatAnimations.rowingAnimation(1, 1, true))) {
            throw new AssertionError("Sprinting while turning left should play the fast left rowing animation.");
        }
        double launchRise = BoatKnockdownSystem.verticalTravel(5.2, 0.1);
        double landingTravel = BoatKnockdownSystem.verticalTravel(5.2, 5.2 / 16);
        if (Math.abs(launchRise - 0.36) > 1e-9 || Math.abs(landingTravel) > 1e-9) {
            throw new AssertionError("The impact should lift an NPC before returning it to its original height.");
        }
        var floor = new Box(-0.5, -1, -0.5, 0.5, 0, 0.5);
        sweep.setComputeOverlaps(true);
        sweep.setCollider(npcBox).setMove(new Vector3d(0, 0.1, 0), new Vector3d(0, -0.4, 0));
        if (!sweep.isBoundingBoxColliding(floor, 0, 0, 0)
                || Math.abs(sweep.getCollisionStart() - 0.25) > 1e-9) {
            throw new AssertionError("A falling NPC must meet the floor before a step that crosses it.");
        }
        sweep.setCollider(npcBox).setMove(new Vector3d(0, -0.001, 0), new Vector3d(0, -0.4, 0));
        if (!sweep.isBoundingBoxColliding(floor, 0, 0, 0) || sweep.getCollisionStart() != 0) {
            throw new AssertionError("A slight floor overlap must not allow the fall to continue.");
        }
        expect("an oblique impact launches the NPC away from the contact face",
                new Vector3d(6.5, 5.2, 0), BoatNpcCollisions.launchVelocity(new Vector3d(3, 0, 5), -1, 0));
        expect("a missing normal falls back to the direction of impact",
                new Vector3d(0, 5.2, -6.5), BoatNpcCollisions.launchVelocity(new Vector3d(0, 0, -5), 0, 0));
        var shove = new Vector3d(1, 0, 0);
        if (BoatKnockdownSystem.blocksHorizontalLaunch(new Vector3d(0, 1, 0), shove)
                || !BoatKnockdownSystem.blocksHorizontalLaunch(new Vector3d(-1, 0, 0), shove)) {
            throw new AssertionError("The launch should continue over the floor and stop at a wall.");
        }
        System.out.println("Passed boat inertia, impact, steering, binding, surface transition, animation, tuning, rebound, and NPC collision cases.");
    }

    private static void checkMovementSelection() {
        var land = BoatHull.Support.SOLID;
        if (BoatMovement.piloted(false, false, false, true, land) != BoatMovement.NONE) {
            throw new AssertionError("A pending handoff must not move a piloted boat.");
        }
        if (BoatMovement.unpiloted(false, true, true, false) != BoatMovement.COAST
                || BoatMovement.unpiloted(false, false, true, false) != BoatMovement.DRIFT_WITH_IMPACTS
                || BoatMovement.unpiloted(false, false, false, true) != BoatMovement.AIR) {
            throw new AssertionError("An empty boat must retain the appropriate coasting or drifting behavior.");
        }
        if (BoatMovement.piloted(true, false, false, true, BoatHull.Support.ICE) != BoatMovement.DRIVE
                || BoatMovement.unpiloted(true, true, true, true) != BoatMovement.STEP) {
            throw new AssertionError("Only empty boats should use a surface step when climbing onto ice.");
        }
        System.out.println("Passed movement selection scenarios.");
    }

    private static void checkSurfaceStepResults() {
        var start = new Vector3d();
        var step = new BoatTrajectory.SurfaceStep(start, new Vector3d(0, 0.25, 0.5), 0.1, BoatHull.Support.SOLID);
        var partial = BoatTrajectory.stepMotion(step, start, 0.05);
        var finalMotion = BoatTrajectory.stepMotion(step, start, 0.1);
        checkStepResult(BoatTrajectory.stepResult(partial, 0.5, false, false), BoatTrajectory.StepStatus.IN_PROGRESS);
        checkStepResult(BoatTrajectory.stepResult(partial, 0, true, false), BoatTrajectory.StepStatus.BLOCKED);
        checkStepResult(BoatTrajectory.stepResult(finalMotion, 0.5, false, false), BoatTrajectory.StepStatus.BLOCKED);
        checkStepResult(BoatTrajectory.stepResult(finalMotion, 1, false, false), BoatTrajectory.StepStatus.COMPLETED);
        checkStepResult(BoatTrajectory.stepResult(finalMotion, 0.5, false, true), BoatTrajectory.StepStatus.COMPLETED);
        System.out.println("Passed surface step outcome cases.");
    }

    private static void checkStepResult(BoatTrajectory.StepResult result, BoatTrajectory.StepStatus status) {
        boolean hasRemainingStep = result.remaining() != null;
        boolean expectsRemainingStep = status == BoatTrajectory.StepStatus.IN_PROGRESS;
        if (result.status() != status || hasRemainingStep != expectsRemainingStep) {
            throw new AssertionError("Unexpected surface step result: " + result);
        }
    }

    private static void checkSurfaceStep() {
        var position = new Vector3d(1, 2, 3);
        var destination = new Vector3d(1, 2.25, 4);
        var step = new BoatTrajectory.SurfaceStep(new Vector3d(position), destination, 0.1, BoatHull.Support.SOLID);
        var partial = BoatTrajectory.stepMotion(step, position, 0.025);
        expect("a partial surface step plans its lift", new Vector3d(0, 0.0625, 0), partial.lift());
        expect("a partial surface step plans its horizontal travel", new Vector3d(0, 0, 0.25), partial.travel());
        expect("planning a surface step leaves the position alone", new Vector3d(1, 2, 3), position);
        if (partial.remaining() == null || Math.abs(partial.remaining().remaining() - 0.075) > 1e-9) {
            throw new AssertionError("A partial surface step must preserve its remaining duration.");
        }

        position.add(partial.lift()).add(partial.travel());
        var last = BoatTrajectory.stepMotion(partial.remaining(), position, 0.1);
        expect("the final surface step stops at its destination", destination,
                new Vector3d(position).add(last.lift()).add(last.travel()));
        if (last.remaining() != null) {
            throw new AssertionError("A completed surface step must have no remaining movement.");
        }
    }

    private static void checkSurfaceStepAfterHandoff() {
        var step = new BoatTrajectory.SurfaceStep(new Vector3d(2, 0, 2), new Vector3d(2.1, 0.25, 2.1),
                0.1, BoatHull.Support.ICE);
        var ahead = BoatTrajectory.stepMotion(step, new Vector3d(2.15, 0.125, 2.15), 0.05);
        expect("a shore step must not pull the boat back after the handoff", new Vector3d(), ahead.travel());
        expect("the step can still finish lifting the hull", new Vector3d(0, 0.0625, 0), ahead.lift());

        var landed = BoatTrajectory.stepMotion(step, new Vector3d(2.15, 0.25, 2.15), 0.05);
        if (landed.remaining() != null || landed.travel().lengthSquared() != 0) {
            throw new AssertionError("A boat already beyond the landing point must finish the step in place.");
        }
    }

    private static void checkLocalControlPaths() {
        var home = Path.of("test-home").toAbsolutePath();
        var workingDirectory = home.resolve("server");
        var appData = home.resolve("AppData/Roaming");
        var xdgData = home.resolve("custom-data");
        var nativeSettings = home.resolve(".local/share/Hytale/UserData/Settings.json");
        var flatpakSettings = home.resolve(".var/app/com.hypixel.HytaleLauncher/data/Hytale/UserData/Settings.json");
        expectSettingsFiles("Windows 11", home, Map.of("APPDATA", appData.toString()), workingDirectory,
                List.of(appData.resolve("Hytale/UserData/Settings.json")));
        expectSettingsFiles("Windows 11", home, Map.of(), workingDirectory, List.of());
        expectSettingsFiles("Mac OS X", home, Map.of(), workingDirectory,
                List.of(home.resolve("Library/Application Support/Hytale/UserData/Settings.json")));
        expectSettingsFiles("Linux", home, Map.of(), workingDirectory, List.of(nativeSettings, flatpakSettings));
        expectSettingsFiles("Linux", home, Map.of("XDG_DATA_HOME", xdgData.toString()), workingDirectory,
                List.of(xdgData.resolve("Hytale/UserData/Settings.json"), nativeSettings, flatpakSettings));
        expectSettingsFiles("Linux", home, Map.of("XDG_DATA_HOME", "relative"), workingDirectory,
                List.of(nativeSettings, flatpakSettings));
        var patchline = home.resolve("Hytale/data/pre-release");
        expectSettingsFiles("Linux", home, Map.of(), patchline.resolve("Saves/Test World"),
                List.of(patchline.resolve("Settings.json")));
    }

    private static void expectSettingsFiles(String os, Path home, Map<String, String> environment,
                                            Path worldDirectory, List<Path> expected) {
        var actual = LocalBoatControls.settingsFiles(os, home, environment, worldDirectory);
        if (!expected.equals(actual)) {
            throw new AssertionError(os + " settings paths: expected " + expected + ", got " + actual);
        }
    }

    private static void expectServerControl(boolean previouslyControlled, boolean inWater, BoatHull.Support support,
                                            boolean expected) {
        if (BoatInertiaSystem.keepsServerControl(previouslyControlled, inWater, support, true) != expected) {
            throw new AssertionError("Expected server control " + expected + " with previous control "
                    + previouslyControlled + ", in water " + inWater + ", and support " + support);
        }
    }

    private static void expectNpcDamage(boolean sprinting, double cooldown, double speed, boolean expected) {
        expectNpcDamage(sprinting, cooldown, new Vector3d(0, 0, speed), expected);
    }

    private static void expectNpcDamage(boolean sprinting, double cooldown, Vector3d velocity, boolean expected) {
        if (BoatNpcCollisions.canDamageNpc(0, sprinting, cooldown, velocity)) {
            throw new AssertionError("Zero damage must prevent both damage and knockdown");
        }
        if (BoatNpcCollisions.canDamageNpc(8, sprinting, cooldown, velocity) != expected) {
            throw new AssertionError("Expected NPC damage " + expected + " with sprinting " + sprinting
                    + ", cooldown " + cooldown + ", and velocity " + velocity);
        }
    }

    private static void expectYaw(String scenario, double expected, float actual) {
        if (!(Math.abs(expected - actual) < 1e-6)) {
            throw new AssertionError(scenario + ": expected " + expected + ", got " + actual);
        }
    }

    private static void expect(String scenario, Vector3d expected, Vector3d actual) {
        if (!expected.equals(actual, 1e-9)) {
            throw new AssertionError(scenario + ": expected " + expected + ", got " + actual);
        }
    }
}
