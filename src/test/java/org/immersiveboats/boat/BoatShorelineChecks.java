package org.immersiveboats.boat;

import com.hypixel.hytale.math.shape.Box;
import org.immersiveboats.settings.BoatPhysicsSettings;
import org.joml.Vector3d;

public final class BoatShorelineChecks {
    // The bounds of the vanilla boat model at scale 2. The bow extends farther from the origin.
    private static final Box BOUNDS = new Box(-0.9, 0, -1.08, 0.9, 0.5, 2);
    private static final double BOW_TOWARD_LAND = 0;
    private static final double BOW_TOWARD_WATER = Math.PI;

    static void main() {
        var waterSide = new Vector3d(0.5, 0, 1.5);
        check("bow over shore", waterSide, BOW_TOWARD_LAND, true, false, false);
        check("stern short of shore", waterSide, BOW_TOWARD_WATER, true, false, false);

        var landSide = new Vector3d(0.5, 0, -1.5);
        check("dry hull, bow toward land", landSide, BOW_TOWARD_LAND, true, true, true);
        check("wet bow, grounded and idle", landSide, BOW_TOWARD_WATER, true, true, true);
        check("dry hull, not idle", landSide, BOW_TOWARD_LAND, false, true, true);
        check("wet bow, not idle", landSide, BOW_TOWARD_WATER, false, true, false);
        check("dry hull, no support", landSide, BOW_TOWARD_LAND, true, false, true);
        check("wet bow, no support", landSide, BOW_TOWARD_WATER, true, false, false);
        for (boolean ice : new boolean[]{false, true}) {
            for (boolean land : new boolean[]{false, true}) {
                checkSurfaceSettings(ice, land);
            }
        }
        checkLava("full lava at the bow", 1.05, 1, true);
        checkLava("full lava below the hull", 1.15, 1, false);
        checkLava("flowing lava at the bow", 0.52, 0.5, true);
        checkLava("shallow lava below the hull", 0.52, 0.25, false);
        checkLava("empty cell below the hull", 0.05, 0, false);
        System.out.println("Passed 8 shoreline, 16 surface interaction, and 5 lava contact cases.");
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

    private static void checkSurfaceSettings(boolean ice, boolean land) {
        var defaults = BoatPhysicsSettings.IceTuning.DEFAULT;
        var settings = new BoatPhysicsSettings.State(true,
                new BoatPhysicsSettings.IceTuning(ice, defaults.acceleration(), defaults.maxSpeed(),
                        defaults.inertia(), defaults.rebound(), defaults.impactSpin()),
                BoatPhysicsSettings.NpcTuning.DEFAULT, BoatPhysicsSettings.FallTuning.DEFAULT,
                new BoatPhysicsSettings.LandTuning(land, 100, 100), true);
        String scenario = "Ice enabled=" + ice + ", land enabled=" + land;
        expect(scenario + ", on ice", !ice,
                !BoatPickupSystem.isPickupBlocked(false, settings, () -> BoatHull.Support.ICE));
        expect(scenario + ", on land", !land,
                !BoatPickupSystem.isPickupBlocked(false, settings, () -> BoatHull.Support.SOLID));
        checkUnsupportedPickup(scenario, settings, false);
        checkUnsupportedPickup(scenario, settings, true);
    }

    private static void checkUnsupportedPickup(String scenario, BoatPhysicsSettings.State settings, boolean afloat) {
        expect(scenario + ", afloat=" + afloat, !afloat,
                !BoatPickupSystem.isPickupBlocked(afloat, settings, () -> {
                    if (afloat) {
                        throw new AssertionError("Pickup should skip the support check for a floating boat");
                    }
                    return BoatHull.Support.NONE;
                }));
    }

    private static void check(String scenario, Vector3d position, double yaw, boolean idle, boolean supported,
                              boolean collectible) {
        var hull = BoatHull.forBoat(BOUNDS, yaw);
        expect(scenario, collectible, !BoatPickupSystem.isPickupBlocked(position, hull, idle,
                (_, z, minY, maxY, keel) -> z < 0 || minY > -1 || maxY <= -1 || keel > 0,
                () -> supported));
    }

    private static void expect(String scenario, boolean expected, boolean actual) {
        if (actual != expected) {
            throw new AssertionError(scenario + ", " + "pickup" + ": expected " + expected + ", got " + actual);
        }
    }
}
