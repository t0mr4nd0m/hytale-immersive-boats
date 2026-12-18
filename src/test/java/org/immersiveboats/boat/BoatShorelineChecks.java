package org.immersiveboats.boat;

import com.hypixel.hytale.math.shape.Box;
import org.immersiveboats.settings.BoatPhysicsSettings;
import org.immersiveboats.settings.FluidSettingsChecks;
import org.joml.Vector3d;

import java.io.IOException;
import java.util.Map;

public final class BoatShorelineChecks {
    // The bounds of the vanilla boat model at scale 2. The bow extends farther from the origin.
    private static final Box BOUNDS = new Box(-0.9, 0, -1.08, 0.9, 0.5, 2);
    private static final double BOW_TOWARD_LAND = 0;
    private static final double BOW_TOWARD_WATER = Math.PI;

    static void main() throws IOException {
        FluidSettingsChecks.verify();
        for (boolean physics : new boolean[]{false, true}) {
            var state = new BoatPhysicsSettings.State(physics, BoatPhysicsSettings.IceTuning.DEFAULT,
                    BoatPhysicsSettings.NpcTuning.DEFAULT, BoatPhysicsSettings.FallTuning.DEFAULT,
                    BoatPhysicsSettings.LandTuning.DEFAULT, true, new BoatPhysicsSettings.FluidTuning(true, 100), 50, 50, 100, true);
            boolean slime = BoatWaterSurface.isNavigable("Slime");
            expectPickup("center on slime", state, BoatHull.Support.SOLID, slime, slime, false);
            expectPickup("hull on slime", state, BoatHull.Support.NONE, false, slime, false);
        }
        var waterSide = new Vector3d(0.5, 0, 1.5);
        check("bow over shore", waterSide, BOW_TOWARD_LAND, BoatHull.Support.NONE, false);
        check("stern short of shore", waterSide, BOW_TOWARD_WATER, BoatHull.Support.NONE, false);

        var landSide = new Vector3d(0.5, 0, -1.5);
        check("dry hull on navigable land", landSide, BOW_TOWARD_LAND, BoatHull.Support.SOLID, false);
        check("wet bow, center on navigable land", landSide, BOW_TOWARD_WATER, BoatHull.Support.SOLID, false);
        check("center in water despite touching shore", waterSide, BOW_TOWARD_LAND, BoatHull.Support.SOLID, false);
        check("wet tip next to ice", landSide, BOW_TOWARD_WATER, BoatHull.Support.ICE, false);
        check("dry hull, no support", landSide, BOW_TOWARD_LAND, BoatHull.Support.NONE, true);
        check("wet bow, no support", landSide, BOW_TOWARD_WATER, BoatHull.Support.NONE, false);
        for (boolean ice : new boolean[]{false, true}) {
            for (boolean land : new boolean[]{false, true}) {
                checkSurfaceSettings(ice, land, false);
                checkSurfaceSettings(ice, land, true);
            }
        }
        checkLava("full lava at the bow", 1.05, 1, true);
        checkLava("full lava below the hull", 1.15, 1, false);
        checkLava("flowing lava at the bow", 0.52, 0.5, true);
        checkLava("shallow lava below the hull", 0.52, 0.25, false);
        checkLava("empty cell below the hull", 0.05, 0, false);
        checkLavaHeating();
        checkWaterSurfaces();
        checkShorelineTransitions();
        checkDiagonalBankStart();
        System.out.println("Passed shoreline movement scenarios.");
        System.out.println("Passed shoreline, surface interaction, lava contact and heating, and water surface cases.");
    }

    private static void checkDiagonalBankStart() {
        var hull = BoatHull.forBoat(BOUNDS, Math.PI + 0.25);
        var position = new Vector3d(0.7, 1, 0.5);
        BoatHull.WaterColumn water = (x, _, _, _, keel) -> x < 0 && keel <= 1;
        boolean wet = hull.touchesWater(position, water);
        if (!wet || hull.centerTouchesWater(position, water)) {
            throw new AssertionError("Only a corner of the diagonal hull should touch water.");
        }
        checkGroundedStart(true, true, true);
        checkGroundedStart(false, true, false);
        checkGroundedStart(true, false, false);
    }

    private static void checkGroundedStart(boolean wet, boolean solid, boolean expectedRowing) {
        boolean start = BoatInertiaSystem.keepGroundedStart(false, true, solid, false, wet);
        boolean rowing = BoatInertiaSystem.keepGroundedStart(start, false, solid, false, wet);
        boolean control = BoatInertiaSystem.keepsServerControl(true, wet && !rowing, BoatHull.Support.SOLID, true);
        record State(boolean started, boolean rowing, boolean control) {}
        var expected = new State(expectedRowing, expectedRowing, !wet || expectedRowing);
        var actual = new State(start, rowing, control);
        if (!expected.equals(actual)) {
            throw new AssertionError("Grounded start expected " + expected + ", got " + actual);
        }
        checkGroundedExit(rowing, wet);
    }

    private static void checkGroundedExit(boolean rowing, boolean wet) {
        record Transition(boolean active, boolean solid, boolean afloat, boolean contact) {}
        for (var step : new Transition[]{
                new Transition(false, true, false, wet),
                new Transition(rowing, true, true, wet),
                new Transition(rowing, false, false, wet),
                new Transition(rowing, true, false, false)}) {
            if (BoatInertiaSystem.keepGroundedStart(step.active(), false, step.solid(), step.afloat(), step.contact())) {
                throw new AssertionError("Unexpected grounded override for " + step);
            }
        }
    }

    private static void checkShorelineTransitions() {
        var hull = BoatHull.forBoat(BOUNDS, BOW_TOWARD_LAND);
        var position = new Vector3d(0.5, 1, 0.5);
        BoatHull.WaterColumn water = (_, z, _, _, keel) -> z < 0 && keel <= 1;
        if (hull.centerTouchesWater(position, water) || !hull.touchesWater(position, water)) {
            throw new AssertionError("Only one end of the hull should still be in water.");
        }
        expectPickup("grounded with one wet end", surfaceSettings(false, false, false), BoatHull.Support.SOLID,
                hull.centerTouchesWater(position, water), hull.touchesWater(position, water), false);
        var noDrive = surfaceSettings(false, false, false);
        for (boolean serverDriver : new boolean[]{true, false}) {
            for (double z : new double[]{2.01, 1.99, 1.79, 1.71, 1.69, 1.5, 1, 0.5}) {
                position.z = z;
                // The model reaches 2 blocks forward, the navigation probe reaches 1.7.
                boolean overhangOnlyOrDry = z > 1.7;
                expectPickup("bow at " + z, noDrive, BoatHull.Support.SOLID,
                        hull.centerTouchesWater(position, water), hull.touchesWater(position, water), overhangOnlyOrDry);
                boolean wet = BoatInertiaSystem.touchesNavigableFluid(false,
                        () -> hull.touchesWater(position, water), () -> false);
                boolean takeControl = BoatInertiaSystem.keepsServerControl(serverDriver, wet, BoatHull.Support.SOLID, true);
                if (takeControl != overhangOnlyOrDry) {
                    throw new AssertionError("Land rowing must continue until the navigation probe reaches fluid.");
                }
            }
        }
        record Fluid(boolean afloat, boolean hull, boolean current, boolean expected) {}
        for (var sample : new Fluid[]{
                new Fluid(true, false, false, true),
                new Fluid(false, false, true, true),
                new Fluid(false, true, false, true),
                new Fluid(false, false, false, false)}) {
            if (BoatInertiaSystem.touchesNavigableFluid(sample.afloat(), sample::hull, sample::current) != sample.expected()) {
                throw new AssertionError("Unexpected navigation result for " + sample);
            }
        }

        for (var support : new BoatHull.Support[]{BoatHull.Support.MUD, BoatHull.Support.ICE, BoatHull.Support.NONE}) {
            for (boolean contact : new boolean[]{true, false, true}) {
                boolean allowed = BoatInertiaSystem.allowsNativeFluid(support == BoatHull.Support.ICE, support == BoatHull.Support.MUD);
                boolean control = BoatInertiaSystem.keepsServerControl(true, allowed && contact, support, false);
                if (allowed != (support == BoatHull.Support.NONE) || control == (allowed && contact)) {
                    throw new AssertionError("Unexpected control on " + support + " with fluid contact " + contact);
                }
            }
        }

        var dryBank = BoatEnvironment.classify(Double.NaN, 1, false, false, false, false, true,
                () -> BoatHull.Support.SOLID);
        var approach = new Vector3d(0, 0, 6);
        var solid = BoatHull.Support.SOLID;
        for (boolean wet : new boolean[]{true, false}) {
            for (boolean requested : new boolean[]{true, false}) {
                if (BoatInertiaSystem.keepsServerControl(false, wet, solid, requested) != (!wet && requested)) {
                    throw new AssertionError("Land drive requires dry ground and a movement request.");
                }
            }
        }
        var previous = new Vector3d(position);
        if (!BoatInertiaSystem.stoppedOnLand(previous, position)
                || BoatInertiaSystem.stoppedOnLand(previous, new Vector3d(position).add(0, 0, 0.0006))
                || BoatInertiaSystem.stoppedOnLand(previous, new Vector3d(position).add(0, 0.02, 0))) {
            throw new AssertionError("Land drive should start on the first stationary sample after native braking.");
        }
        if (BoatTrajectory.canStepOnto(solid, true, true, true, 1)
                || !BoatTrajectory.canStepOnto(solid, false, true, true, 0)
                || BoatTrajectory.canStepOnto(BoatHull.Support.ICE, true, true, true, 1)
                || !BoatTrajectory.canStepOnto(BoatHull.Support.ICE, false, true, true, 0)) {
            throw new AssertionError("Hytale must control piloted climbs onto land and ice.");
        }
        for (boolean piloted : new boolean[]{true, false}) {
            if (BoatInertiaSystem.canPlanSurfaceStep(true, 0.1, piloted, false, approach, 0) == piloted) {
                throw new AssertionError("Native drivers must handle their own climbs.");
            }
        }
        if (!BoatInertiaSystem.canPlanSurfaceStep(true, 0, true, true, new Vector3d(), 1) || BoatInertiaSystem.canPlanSurfaceStep(true, 0, true, true, approach, -1)) {
            throw new AssertionError("A server-driven boat must be able to push off a fluid bank from rest.");
        }
        var entry = BoatInertiaSystem.surfaceEntryVelocity(new Vector3d(), approach, 0.1, 0, 0);
        if (dryBank.support() != BoatHull.Support.SOLID
                || !BoatInertiaSystem.canPlanSurfaceStep(dryBank.afloat(), 0.1, false, false, entry, 0)
                || BoatInertiaSystem.canPlanSurfaceStep(dryBank.afloat(), 0.1, false, false, new Vector3d(), 0)
                || BoatInertiaSystem.shoreCoastVelocity(entry).z <= 0) {
            throw new AssertionError("An empty boat can climb a low bank only while it carries approach momentum.");
        }
    }

    private static void checkLavaHeating() {
        var hull = BoatHull.forBoat(BOUNDS, BOW_TOWARD_LAND);
        BoatBurnSystem.LavaHeight lava = (x, y, z) -> x == 0 && y == 0 && z == -1 ? 1 : 0;
        boolean inLava = BoatBurnSystem.touchesLava(new Vector3d(0.5, 1.05, 1.5), hull, lava);
        boolean outOfLava = BoatBurnSystem.touchesLava(new Vector3d(0.5, 1.05, 5), hull, lava);

        var leaving = BoatBurnSystem.Burning.startHeating();
        if (leaving.advanceHeating(1, inLava) != BoatBurnSystem.HeatingResult.HEATING
                || leaving.advanceHeating(0.5f, outOfLava) != BoatBurnSystem.HeatingResult.CANCELLED
                || leaving.hasIgnited()) {
            throw new AssertionError("Leaving lava must cancel heating even on the tick when ignition was due.");
        }

        var staying = BoatBurnSystem.Burning.startHeating();
        if (staying.advanceHeating(0.5f, inLava) != BoatBurnSystem.HeatingResult.HEATING
                || staying.advanceHeating(0.5f, inLava) != BoatBurnSystem.HeatingResult.HEATING
                || staying.advanceHeating(0.5f, inLava) != BoatBurnSystem.HeatingResult.IGNITED
                || !staying.hasIgnited()) {
            throw new AssertionError("Continuous lava contact must ignite the boat after the full delay.");
        }

        var returning = BoatBurnSystem.Burning.startHeating();
        if (returning.advanceHeating(0.5f, inLava) != BoatBurnSystem.HeatingResult.HEATING
                || returning.advanceHeating(1, inLava) != BoatBurnSystem.HeatingResult.IGNITED) {
            throw new AssertionError("A new heating state must spend the full delay in lava again.");
        }
    }

    private static void checkWaterSurfaces() {
        var half = new BoatWaterSurface.WaterBlock(4, 8);
        var shallow = new BoatWaterSurface.WaterBlock(1, 8);
        var falling = new BoatWaterSurface.WaterBlock(8, 8);
        var source = new BoatWaterSurface.WaterBlock(1, 1);
        checkSurface("high surface outside reach, lower surface within reach", 0.9, false,
                Map.of(1, falling, 0, half), 0.5);
        checkSurface("highest surface within reach wins", 0.9, false,
                Map.of(1, shallow, 0, half), 1.125);
        checkSurface("missing section between samples", 0.2, false,
                Map.of(1, falling, -1, source), 0);
        checkSurface("falling water is visible to the wake", 1.45, false,
                Map.of(1, falling, 0, source), 2);
        checkSurface("buoyancy skips falling water and finds the source underneath", 1.45, true,
                Map.of(1, falling, 0, source), 1);
        checkSurface("empty cell above water", 0.9, false,
                Map.of(1, new BoatWaterSurface.WaterBlock(0, 8), 0, half), 0.5);
        checkSurface("all water surfaces out of reach", 0.9, false,
                Map.of(1, falling, -1, half), Double.NaN);
        checkSurface("negative block coordinates", -0.2, false,
                Map.of(-1, half), -0.5);
        checkFlowingWater("partial flow intersects the hull", 0.6, Map.of(0, half), true);
        checkFlowingWater("full flow touches the lower edge of the probe", 1.1, Map.of(0, falling), true);
        checkFlowingWater("flow above the hull is out of reach", 0.8, Map.of(1, shallow), false);
        checkFlowingWater("shallow flow below the hull is out of reach", 0.65, Map.of(0, half), false);
        checkFlowingWater("a water source does not trigger a flow handoff", 0.9, Map.of(0, source), false);
    }

    private static void checkFlowingWater(String scenario, double hullY,
                                          Map<Integer, BoatWaterSurface.WaterBlock> column, boolean expected) {
        boolean actual = BoatWaterSurface.touchesFlowingWater(0.5, hullY, 0.5, (_, y, _) -> column.get(y));
        if (actual != expected) {
            throw new AssertionError(scenario + ": expected flowing water contact " + expected + ", got " + actual);
        }
    }

    private static void checkSurface(String scenario, double hullY, boolean buoyantOnly,
                                     Map<Integer, BoatWaterSurface.WaterBlock> column, double expected) {
        double actual = BoatWaterSurface.sample(-0.2, hullY, -1.2, buoyantOnly,
                (x, y, z) -> x == -1 && z == -2 ? column.get(y) : null).height();
        if (Double.compare(expected, actual) != 0) {
            throw new AssertionError(scenario + ": expected water surface " + expected + ", got " + actual);
        }
    }

    private static void checkLava(String scenario, double hullY, double lavaHeight, boolean expected) {
        var position = new Vector3d(0.5, hullY, 1.5);
        var hull = BoatHull.forBoat(BOUNDS, BOW_TOWARD_LAND);
        boolean contact = BoatBurnSystem.touchesLava(position, hull,
                (x, y, z) -> x == 0 && y == 0 && z == -1 ? lavaHeight : 0);
        if (contact != expected) {
            throw new AssertionError(scenario + ": expected lava contact " + expected + ", got " + contact);
        }
    }

    private static BoatPhysicsSettings.State surfaceSettings(boolean ice, boolean land, boolean mud) {
        var defaults = BoatPhysicsSettings.IceTuning.DEFAULT;
        return new BoatPhysicsSettings.State(true,
                new BoatPhysicsSettings.IceTuning(ice, defaults.acceleration(), defaults.maxSpeed(),
                        defaults.inertia(), defaults.rebound(), defaults.impactSpin()),
                BoatPhysicsSettings.NpcTuning.DEFAULT, BoatPhysicsSettings.FallTuning.DEFAULT,
                new BoatPhysicsSettings.LandTuning(land, 100, 100), true,
                new BoatPhysicsSettings.FluidTuning(mud, 80), 50, 50, 100, true);
    }

    private static void checkSurfaceSettings(boolean ice, boolean land, boolean mud) {
        var settings = surfaceSettings(ice, land, mud);
        String scenario = "Ice enabled=" + ice + ", land enabled=" + land + ", mud enabled=" + mud;
        expectPickup(scenario + ", on ice", settings, BoatHull.Support.ICE, false, false, !ice);
        expectPickup(scenario + ", on mud", settings, BoatHull.Support.MUD, false, false, !mud);
        expectPickup(scenario + ", on land", settings, BoatHull.Support.SOLID, false, false, !land);
        expectPickup(scenario + ", ice support with a wet tip", settings, BoatHull.Support.ICE, false, true, false);
        expectPickup(scenario + ", mud support with a wet tip", settings, BoatHull.Support.MUD, false, true, false);
        expectPickup(scenario + ", land support with a wet tip", settings, BoatHull.Support.SOLID, false, true, false);
        expectPickup(scenario + ", center in water near ice", settings, BoatHull.Support.ICE, true, true, false);
        expectPickup(scenario + ", center in water near land", settings, BoatHull.Support.SOLID, true, true, false);
        expectPickup(scenario + ", dry with no support", settings, BoatHull.Support.NONE, false, false, true);
        expectPickup(scenario + ", wet with no support", settings, BoatHull.Support.NONE, false, true, false);
    }

    private static void check(String scenario, Vector3d position, double yaw, BoatHull.Support support,
                              boolean collectible) {
        var hull = BoatHull.forBoat(BOUNDS, yaw);
        BoatHull.WaterColumn water = (_, z, minY, maxY, keel) -> z >= 0 && minY <= -1 && maxY > -1 && keel <= 0;
        var defaults = new BoatPhysicsSettings.State(true, BoatPhysicsSettings.IceTuning.DEFAULT,
                BoatPhysicsSettings.NpcTuning.DEFAULT, BoatPhysicsSettings.FallTuning.DEFAULT,
                BoatPhysicsSettings.LandTuning.DEFAULT, true,
                new BoatPhysicsSettings.FluidTuning(true, 100), 50, 50, 100, true);
        expectPickup(scenario, defaults, support, hull.centerTouchesWater(position, water),
                hull.touchesWater(position, water), collectible);
    }

    private static void expectPickup(String scenario, BoatPhysicsSettings.State settings, BoatHull.Support support,
                                     boolean centerTouchesWater, boolean touchesWater, boolean collectible) {
        expect(scenario, collectible, !BoatPickupSystem.isPickupBlocked(centerTouchesWater, settings,
                () -> support, () -> touchesWater));
    }

    private static void expect(String scenario, boolean expected, boolean actual) {
        if (actual != expected) {
            throw new AssertionError(scenario + ", " + "pickup" + ": expected " + expected + ", got " + actual);
        }
    }
}
