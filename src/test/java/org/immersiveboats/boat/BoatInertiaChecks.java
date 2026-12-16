package org.immersiveboats.boat;

import com.google.gson.JsonParser;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.protocol.InputActionConfig;
import com.hypixel.hytale.protocol.InputKey;
import com.hypixel.hytale.server.core.modules.collision.MovingBoxBoxCollisionEvaluator;
import org.immersiveboats.settings.BoatPhysicsSettings.FluidTuning;
import org.immersiveboats.settings.BoatPhysicsSettings.IceTuning;
import org.immersiveboats.settings.BoatPhysicsSettings.LandTuning;
import org.joml.Vector3d;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public final class BoatInertiaChecks {
    private static void checkFluidControl() {
        var fluid = BoatWaterSurface.sample(0, 1, 0, true,
                (_, y, _) -> y == 0 ? new BoatWaterSurface.WaterBlock(1, 1, true) : null);
        if (!fluid.slime() || fluid.falling()) {
            throw new AssertionError("A slime source should provide a buoyant slime surface.");
        }
        expectFluidDrive("enter water", false, false, 0, false);
        expectFluidDrive("enter slime", true, false, 0, true);
        expectFluidDrive("coast on water", false, true, 0, true);
        expectFluidDrive("coast on slime", true, true, 0, true);
        expectFluidDrive("idle on water", false, true, 5, false);
        expectFluidDrive("idle on slime", true, true, 5, true);
    }

    private static void expectFluidDrive(String scenario, boolean slime, boolean serverDriver,
                                         double handoffTime, boolean expected) {
        if (BoatInertiaSystem.usesServerFluidDrive(true, slime, serverDriver, false, handoffTime) != expected) {
            throw new AssertionError(scenario + ": expected server control = " + expected);
        }
    }

    private static void checkSlimeDrive(boolean sprinting) {
        var tuning = new FluidTuning(true, 50);
        var water = new Vector3d();
        var slowed = new Vector3d();
        var surface = BoatInertiaSystem.GlideSurface.WATER;
        for (int tick = 0; tick < 200; tick++) {
            surface.accelerate(water, 0, BoatInertiaSystem.rowingThrust(1, sprinting, false, tuning), 0.05, IceTuning.DEFAULT);
            surface.accelerate(slowed, 0, BoatInertiaSystem.rowingThrust(1, sprinting, true, tuning), 0.05, IceTuning.DEFAULT);
            surface.applyDrag(water, 0.05, true, IceTuning.DEFAULT);
            surface.applyDrag(slowed, 0.05, true, IceTuning.DEFAULT);
        }
        expect("slime speed with sprint=" + sprinting, water.mul(0.5), slowed);
    }

    static void main() {
        if (!BoatWaterSurface.isNavigable("Slime") || !BoatWaterSurface.isNavigable("Water")
                || BoatWaterSurface.isNavigable("Lava")) {
            throw new AssertionError("Only water and slime should count as navigable fluids.");
        }
        checkFluidControl();
        checkSlimeDrive(false);
        checkSlimeDrive(true);
        var slimeTravel = new Vector3d(6, 3, -4);
        BoatInertiaSystem.scaleSlimeTravel(new Vector3d(2, 1, 2), slimeTravel, 0.5);
        expect("slime halves horizontal travel while preserving buoyancy", new Vector3d(4, 3, -1), slimeTravel);
        BoatInertiaSystem.scaleSlimeTravel(new Vector3d(2, 1, 2), slimeTravel, 0.25);
        expect("slime respects custom speed", new Vector3d(2.5, 3, 1.25), slimeTravel);
        BoatInertiaSystem.scaleSlimeTravel(new Vector3d(2, 1, 2), slimeTravel, 0);
        expect("disabled slime blocks travel", new Vector3d(2, 3, 2), slimeTravel);
        if (BoatWaterSurface.isNavigable("Slime", false) || !BoatWaterSurface.isNavigable("Water", false)) {
            throw new AssertionError("Disabling slime must leave water navigable.");
        }
        var result = new Vector3d();
        BoatInertiaSystem.sampleVelocity(new Vector3d(), new Vector3d(0.2, 0.1, -0.1), 0.05, result);
        expect("dismount momentum follows horizontal travel", new Vector3d(4, 0, -2), result);
        BoatInertiaSystem.sampleVelocity(new Vector3d(), new Vector3d(8, 0, 0), 0.05, result);
        expect("teleport carries no momentum", new Vector3d(), result);

        var entity = BoatHull.of(new Box(-0.3, 0, -0.3, 0.3, 1.8, 0.3), 0);
        var boat = BoatHull.of(new Box(-0.9, 0, -1, 0.9, 0.5, 1), 0);
        var origin = new Vector3d();
        var incoming = new Vector3d(-1.45, 0, 0);
        var contact = new Vector3d(-1.25, 0, 0);
        BoatImpacts.impact(entity, incoming, contact, boat, origin, origin, 0.1, false, result);
        expect("side impact pushes an empty boat", new Vector3d(1.1, 0, 0), result);
        BoatImpacts.impact(entity, contact, incoming, boat, origin, origin, 0.1, false, result);
        expect("departing entity adds no impulse", origin, result);
        BoatImpacts.impact(entity, new Vector3d(1.45, 0, 0), new Vector3d(1.25, 0, 0), boat, origin, origin,
                0.1, false, result);
        expect("a side impact from the opposite bank pushes in the opposite direction", new Vector3d(-1.1, 0, 0), result);
        BoatImpacts.impact(entity, new Vector3d(1.25, 0, 0), new Vector3d(1.45, 0, 0), boat, origin, origin,
                0.1, false, result);
        expect("a contact departing the opposite side adds no impulse", origin, result);
        if (!BoatImpacts.isDeckMovement(boat, origin, origin, new Vector3d(0, 0.2, 0),
                new Vector3d(1.25, 0.2, 0), entity.bottom(), false)
                || BoatImpacts.isDeckMovement(boat, origin, origin, incoming, contact, entity.bottom(), false)) {
            throw new AssertionError("Stepping off the deck must not count as a lateral impact.");
        }
        BoatImpacts.impact(entity, incoming, contact, boat, origin, new Vector3d(2, 0, 0), 0.1,
                false, result);
        expect("entity traveling at the same speed adds no impulse", origin, result);
        BoatImpacts.impact(boat, new Vector3d(0, 0, -2.3), new Vector3d(0, 0, -2.1), boat, origin,
                origin, 0.1, true, result);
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
        double handoff = BoatInertiaSystem.advanceWaterHandoff(0, 0.125, true, false, origin);
        if (handoff != 0.125
                || BoatInertiaSystem.advanceWaterHandoff(handoff, 0.125, false, false, origin) != 0
                || BoatInertiaSystem.advanceWaterHandoff(handoff, 0.125, true, true, origin) != 0
                || BoatInertiaSystem.advanceWaterHandoff(handoff, 0.125, true, false, approach) != 0
                || BoatInertiaSystem.advanceWaterHandoff(handoff, 0.125, true, false, origin) != 0.25) {
            throw new AssertionError("Hand back control only after the boat settles in water without drive input.");
        }
        for (boolean centerTouchesWater : new boolean[]{true, false}) {
            if (BoatInertiaSystem.isClearOfShore(centerTouchesWater, BoatHull.Support.SOLID)) {
                throw new AssertionError("Solid support should prevent handing control back on the shore.");
            }
        }
        if (!BoatInertiaSystem.isClearOfShore(true, BoatHull.Support.NONE)) {
            throw new AssertionError("The controller can hand off once the hull is clear of the shore and floating.");
        }
        var ice = BoatInertiaSystem.GlideSurface.ICE;
        var water = BoatInertiaSystem.GlideSurface.WATER;
        var defaults = IceTuning.DEFAULT;
        var land = BoatInertiaSystem.GlideSurface.LAND;
        var landSpeed = new Vector3d(0, 0, -12);
        var landDefaults = LandTuning.DEFAULT;
        BoatInertiaSystem.GlideSurface.accelerateOnLand(landSpeed, 0, 0, 0.05, landDefaults.speedPercent());
        expect("entering land caps incoming speed immediately", new Vector3d(0, 0, -0.65), landSpeed);
        BoatInertiaSystem.GlideSurface.accelerateOnLand(landSpeed, 0, 0, 0.05, 50);
        expect("land speed uses the configured multiplier", new Vector3d(0, 0, -0.325), landSpeed);
        landSpeed.zero();
        BoatInertiaSystem.GlideSurface.accelerateOnLand(landSpeed, 0, -1, 0.1, landDefaults.speedPercent());
        expect("the boat can reverse on land", new Vector3d(0, 0, 0.25), landSpeed);
        land.applyDrag(landSpeed, 0.1, false, defaults);
        expect("land friction slows a coasting boat", new Vector3d(0, 0, 0.25 * Math.exp(-0.3)), landSpeed);
        var shorelineSpeed = BoatInertiaSystem.shoreCoastVelocity(
                BoatInertiaSystem.surfaceEntryVelocity(origin, new Vector3d(0, 0, -6), 0.1, 0, 1));
        expect("shore entry keeps recent approach speed when the last water tick stopped at the lip",
                new Vector3d(0, 0, -1.5), shorelineSpeed);
        expect("a slow approach keeps its own speed", new Vector3d(0.3, 0, -0.4),
                BoatInertiaSystem.shoreCoastVelocity(new Vector3d(0.3, 2, -0.4)));
        land.applyDrag(shorelineSpeed, 0.1, false, defaults);
        expect("shore entry loses momentum to land friction", new Vector3d(0, 0, -1.5 * Math.exp(-0.3)),
                shorelineSpeed);
        if (BoatInertiaSystem.GlideSurface.forContact(false, true, false) != land) {
            throw new AssertionError("Mud should use land friction.");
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
        ice.applyDrag(iceSpeed, 1, false, defaults);
        water.applyDrag(waterSpeed, 1, false, defaults);
        if (iceSpeed.length() <= waterSpeed.length()) {
            throw new AssertionError("A coasting boat should retain more momentum on ice.");
        }
        var custom = new IceTuning(true, 12, 4, 400, 55, 100);
        iceSpeed.zero();
        ice.accelerate(iceSpeed, 0, 1, 0.1, custom);
        expect("the ice acceleration uses the slider value", new Vector3d(0, 0, -1.2), iceSpeed);
        iceSpeed.set(0, 0, -4);
        ice.accelerate(iceSpeed, 0, 1, 0.1, custom);
        expect("the ice speed is capped at the slider value", new Vector3d(0, 0, -4), iceSpeed);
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
        var noRebound = new IceTuning(true, 4, 20, 200, 0, 75);
        rebound.set(3, 0, -10);
        spin = BoatInertiaSystem.reboundOnIce(rebound, 0, 1, 0.25, -1, noRebound);
        expect("zero rebound still allows spin", new Vector3d(2.7, 0, 0), rebound);
        expectYaw("the rebound slider does not change spin", rightSpin, (float) spin);
        var noSpin = new IceTuning(true, 4, 20, 200, 25, 0);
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
        System.out.println("Passed 99 boat inertia, impact, steering, binding, surface transition, animation, tuning, rebound, and NPC collision cases.");
    }

    private static void checkMovementSelection() {
        var land = BoatHull.Support.SOLID;
        if (BoatMovement.piloted(false, false, true, false, true, land) != BoatMovement.NONE) {
            throw new AssertionError("A pending handoff must not move a piloted boat.");
        }
        if (BoatMovement.unpiloted(false, true, true, false) != BoatMovement.COAST
                || BoatMovement.unpiloted(false, false, true, false) != BoatMovement.DRIFT_WITH_IMPACTS
                || BoatMovement.unpiloted(false, false, false, true) != BoatMovement.AIR) {
            throw new AssertionError("An empty boat must retain the appropriate coasting or drifting behavior.");
        }
        if (BoatMovement.piloted(true, false, true, false, true, land) != BoatMovement.STEP
                || BoatMovement.unpiloted(true, true, true, true) != BoatMovement.STEP) {
            throw new AssertionError("A surface step must take priority over driving and drifting.");
        }
        System.out.println("Passed 3 movement selection scenarios.");
    }

    private static void checkSurfaceStepResults() {
        var start = new Vector3d();
        var step = new BoatTrajectory.SurfaceStep(start, new Vector3d(0, 0.25, 0.5), 0.1, BoatHull.Support.SOLID);
        var partial = BoatTrajectory.stepMotion(step, start, 0.05);
        var finalMotion = BoatTrajectory.stepMotion(step, start, 0.1);
        checkStepResult(BoatTrajectory.stepResult(partial, 0.5, false, false), BoatTrajectory.StepStatus.IN_PROGRESS, 0);
        checkStepResult(BoatTrajectory.stepResult(partial, 0, true, false), BoatTrajectory.StepStatus.BLOCKED, 0.25);
        checkStepResult(BoatTrajectory.stepResult(finalMotion, 0.5, false, false), BoatTrajectory.StepStatus.BLOCKED, 0.25);
        checkStepResult(BoatTrajectory.stepResult(finalMotion, 1, false, false), BoatTrajectory.StepStatus.COMPLETED, 0.25);
        checkStepResult(BoatTrajectory.stepResult(finalMotion, 0.5, false, true), BoatTrajectory.StepStatus.COMPLETED, 0.25);
        if (BoatInertiaSystem.advanceShoreLandingTime(0.1, 0.1, false, BoatHull.Support.SOLID, false) != 0.25
                || BoatInertiaSystem.advanceShoreLandingTime(0.1, 0.1, false, BoatHull.Support.NONE, true) != 0.25
                || BoatInertiaSystem.advanceShoreLandingTime(0.1, 0.1, false, BoatHull.Support.NONE, false) != 0
                || BoatInertiaSystem.advanceShoreLandingTime(0.25, 0.05, true, BoatHull.Support.SOLID, true) != 0) {
            throw new AssertionError("The landing interval must track support and end immediately when reversing.");
        }
        System.out.println("Passed 5 surface step outcome cases.");
    }

    private static void checkStepResult(BoatTrajectory.StepResult result, BoatTrajectory.StepStatus status, double grace) {
        boolean hasRemainingStep = result.remaining() != null;
        boolean expectsRemainingStep = status == BoatTrajectory.StepStatus.IN_PROGRESS;
        if (result.status() != status || hasRemainingStep != expectsRemainingStep
                || BoatInertiaSystem.shoreLandingTime(0, true, result.status()) != grace) {
            throw new AssertionError("Unexpected surface step result or landing interval: " + result);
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
                0.1, BoatHull.Support.SOLID);
        if (!step.isStillApproaching(new Vector3d(3, 0, 3))
                || step.isStillApproaching(new Vector3d(0.1, 0, 0.1))
                || step.isStillApproaching(new Vector3d(-3, 0, -3))) {
            throw new AssertionError("A land step must wait for fast native approach movement to slow down.");
        }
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
        if (BoatInertiaSystem.keepsServerControl(previouslyControlled, inWater, support) != expected) {
            throw new AssertionError("Expected server control " + expected + " with previous control "
                    + previouslyControlled + ", in water " + inWater + ", and support " + support);
        }
    }

    private static void expectNpcDamage(boolean sprinting, double cooldown, double speed, boolean expected) {
        expectNpcDamage(sprinting, cooldown, new Vector3d(0, 0, speed), expected);
    }

    private static void expectNpcDamage(boolean sprinting, double cooldown, Vector3d velocity, boolean expected) {
        if (BoatNpcCollisions.canDamageNpc(sprinting, cooldown, velocity) != expected) {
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
