package org.immersiveboats.boat;

import com.hypixel.hytale.math.shape.Box;
import org.immersiveboats.settings.BoatPhysicsSettings;
import org.immersiveboats.settings.FluidSettingsChecks;
import org.immersiveboats.settings.LandInteraction;
import org.immersiveboats.boat.BoatPickupSystem.Reason;
import org.immersiveboats.boat.BoatWaterSurface.Fluid;
import org.joml.Vector3d;

import java.io.IOException;
import java.util.Map;

public final class BoatShorelineChecks {
    // The bounds of the vanilla boat model at scale 2. The bow extends farther from the origin.
    private static final Box BOUNDS = new Box(-0.9, 0, -1.08, 0.9, 0.5, 2);
    private static final double BOW_TOWARD_LAND = 0;
    private static final double BOW_TOWARD_WATER = Math.PI;

    private static void checkFluidCells() {
        var lavaWater = BoatFluidReader.water("Lava", "Lava", 4, 8);
        var blockWater = BoatFluidReader.BLOCK_LAVA;
        if (BoatFluidReader.contact("Lava", "Lava", 4, 8, 2, 2.5) != Fluid.LAVA
                || BoatFluidReader.contact("Lava", "Lava", 4, 8, 2, 2.51) != Fluid.NONE
                || lavaWater == null || lavaWater.height() != 0.5
                || blockWater.height() != 1 || blockWater.fluid() != Fluid.LAVA) {
            throw new AssertionError("Lava contact must respect the storage layer and fluid level");
        }
        for (String id : new String[]{"Poison", "Poison_Source"}) {
            int maxLevel = id.equals("Poison") ? 8 : 1;
            var poison = BoatFluidReader.water(id, "Water", 1, maxLevel);
            if (poison == null || poison.fluid() != Fluid.POISON
                    || BoatFluidReader.contact(id, "Water", 1, maxLevel, 0, 0) != Fluid.POISON) {
                throw new AssertionError("Expected poison despite water FX for " + id);
            }
        }
        var tarWater = BoatFluidReader.water("Tar_Void_Source", "Water", 1, 1);
        if (BoatFluidReader.contact("Tar_Void_Source", "Water", 1, 1, 0, 1) != Fluid.TAR
                || tarWater == null || tarWater.fluid() != Fluid.TAR) {
            throw new AssertionError("Tar must retain its identity despite water FX");
        }
        var tarWithoutFx = BoatFluidReader.water("Tar", null, 1, 1);
        if (tarWithoutFx == null || tarWithoutFx.fluid() != Fluid.TAR
                || BoatFluidReader.contact("Tar", null, 1, 1, 0, 0) != Fluid.NONE
                || BoatFluidReader.water("Water", "Water", 0, 8) != null
                || BoatFluidReader.water("Unknown", null, 1, 1) != null) {
            throw new AssertionError("Surface identity and navigable contact must remain independent");
        }
    }

    private static void checkGroundTrail() {
        if (!BoatGroundTrail.effect("Sand", "Soil_Sand_Red").endsWith("_RedSand")
                || !BoatGroundTrail.effect("Sand", "Soil_Sand_Ashen").endsWith("_Ash")
                || !BoatGroundTrail.effect("Mud", "Soil_Mud").equals("ImmersiveBoats_Boat_Ground_Trail")) {
            throw new AssertionError("Sand variants need distinct palettes and mud must retain its original texture.");
        }
        for (String material : new String[]{"Grass", "Dirt", "Sand", "Snow", "Mud"}) {
            if (!material.equals("Mud") && !BoatGroundTrail.effect(material, "Soil_" + material).endsWith("_" + material)) {
                throw new AssertionError("Wrong trail palette for " + material);
            }
            if (BoatGroundTrail.surface(4, 5.01, material, material, "Full") != 5) {
                throw new AssertionError("Missing soft surface " + material);
            }
        }
        for (String material : new String[]{"Stone", "Wood", "Ice", "Lava"}) {
            if (!Double.isNaN(BoatGroundTrail.surface(4, 5, material, material, "Full"))) {
                throw new AssertionError("Unexpected imprint on " + material);
            }
        }
        if (BoatGroundTrail.surface(4, 4.875, "Mud", "Mud", "Block_Seven_Eighth") != 5
                || BoatGroundTrail.surface(4, 4.885, "Snow", "Snow", "Block_Seven_Eighth") != 5
                || !Double.isNaN(BoatGroundTrail.surface(4, 5.2, "Mud", "Mud", "Block_Seven_Eighth"))
                || BoatGroundTrail.surface(4, 4.5, "Snow", "Snow", "Block_Half") != 4.5
                || !Double.isNaN(BoatGroundTrail.surface(4, 5.2, "Grass", "Grass", "Full"))
                || !Double.isNaN(BoatGroundTrail.surface(4, 5, "Dirt", "Stone", "Full"))
                || !Double.isNaN(BoatGroundTrail.surface(4, 5, "Snow", "Snow", "Stairs"))) {
            throw new AssertionError("Ground marks require a flat soft surface at keel height.");
        }
        double distance = 0;
        int marks = 0;
        for (int i = 0; i < 100; i++) {
            distance = BoatGroundTrail.advance(distance, 0.043, 0);
            marks += (int) (distance / BoatGroundTrail.SPACING);
            distance %= BoatGroundTrail.SPACING;
        }
        if (marks != 28 || BoatGroundTrail.advance(distance, 0, 0) != distance
                || BoatGroundTrail.advance(distance, 4, 0) != 0 || BoatGroundTrail.advance(distance, 0.2, 0.5) != 0) {
            throw new AssertionError("Accumulate short movements, skipping teleports and falls.");
        }
        BoatGroundTrail.Terrain flat = (_, y, _) -> y;
        var hull = BoatHull.forBoat(BOUNDS, 0);
        var forward = BoatGroundTrail.imprint(flat, hull, 0, 5, 0, 0, -1);
        var reverse = BoatGroundTrail.imprint(flat, hull, 0, 5, 0, 0, 1);
        var turned = BoatGroundTrail.imprint(flat, BoatHull.forBoat(BOUNDS, Math.PI / 2), 0, 5, 0, -1, 0);
        if (forward == null || reverse == null || turned == null
                || !forward.equals(new Vector3d(0, 5.015, 1.08), 1e-8)
                || !reverse.equals(new Vector3d(0, 5.015, -2), 1e-8)
                || !turned.equals(new Vector3d(1.08, 5.015, 0), 1e-8)) {
            throw new AssertionError("Tracks must emerge behind the moving hull in both directions.");
        }
        BoatGroundTrail.Terrain edge = (x, y, _) -> x > 0.2 ? Double.NaN : y;
        if (BoatGroundTrail.imprint(edge, hull, 0, 5, 0, 0, -1) != null) {
            throw new AssertionError("Both grooves must be supported.");
        }
        System.out.println("Passed ground trail materials, spacing, direction and edge checks.");
    }

    static void main() throws IOException {
        checkGroundTrail();
        FluidSettingsChecks.verify();
        checkFluidCells();
        checkDebugSamples();
        for (boolean physics : new boolean[]{false, true}) {
            for (boolean land : new boolean[]{false, true}) {
                var settings = surfaceSettings(physics, false, land, false);
                String expected = physics ? (land ? "bothOn" : "physicsOnly") : (land ? "landInactive" : "bothOff");
                if (!expected.equals(BoatDebugSystem.statusKey(settings))) {
                    throw new AssertionError("Wrong debug status for physics=" + physics + ", land=" + land);
                }
            }
        }
        for (boolean physics : new boolean[]{false, true}) {
            var state = new BoatPhysicsSettings.State(physics, true, true, BoatPhysicsSettings.IceTuning.DEFAULT,
                    BoatPhysicsSettings.NpcTuning.DEFAULT, BoatPhysicsSettings.FallTuning.DEFAULT,
                    BoatPhysicsSettings.LandTuning.DEFAULT, true, 50, 100, 0, 0, 50, 50, 100, 100, true);
            boolean slime = BoatFluidReader.contact("Slime", "Slime", 1, 1, 0, 1) == Fluid.SLIME;
            checkDebugDecision(state);
            expectPickup("center on slime", state, BoatHull.Support.SOLID, slime, slime, false);
            expectPickup("hull on slime", state, BoatHull.Support.NONE, false, slime, false);
            var hull = BoatHull.forBoat(BOUNDS, Math.PI / 4);
            var position = new Vector3d(0.5, 0, 0.5);
            BoatHull.WaterColumn pool = (x, z, _, _, _) -> x < 0 && z < 0;
            boolean wetCenter = hull.centerTouchesWater(position, pool);
            boolean wetHull = hull.touchesWater(position, pool);
            if (wetCenter || !wetHull) {
                throw new AssertionError("Only the end of the diagonal boat should overlap the pool");
            }
            for (var support : BoatHull.Support.values()) {
                expect("diagonal boat over pool corner, physics=" + physics + ", support=" + support,
                        !physics && support != BoatHull.Support.NONE,
                        BoatPickupSystem.surfaceDecision(false, state, () -> support, () -> true,
                                () -> hull.wetEnd(position, pool)).collectible);
            }
            BoatHull.WaterColumn shore = (x, _, _, _, _) -> x >= 0;
            if (!physics) {
                for (int turn = 0; turn < 4; turn++) {
                    var boat = BoatHull.of(BOUNDS, turn * Math.PI / 2);
                    BoatHull.WaterColumn edge = (x, z, _, _, _) ->
                            (x + 0.5) * boat.sin() + (z + 0.5) * boat.cos() < 0;
                    for (double distance : new double[]{0.84, 0.94}) {
                        var bank = new Vector3d(distance * boat.sin(), 0, distance * boat.cos());
                        expect("stern at " + distance + " from shore, turn=" + turn, distance > 0.9,
                                BoatPickupSystem.surfaceDecision(boat.centerTouchesWater(bank, edge), state,
                                        () -> BoatHull.Support.SOLID, () -> boat.touchesWater(bank, edge),
                                        () -> boat.wetEnd(bank, edge)).collectible);
                    }
                }
            }
            for (double angle : new double[]{-0.3, 0.3}) {
                var stern = BoatHull.forBoat(BOUNDS, Math.PI / 2 + angle);
                var beach = new Vector3d(-0.85, 0, 0.5);
                if (stern.centerTouchesWater(beach, shore) || !stern.touchesWater(beach, shore)) {
                    throw new AssertionError("The stern should touch water while the hull centre is dry");
                }
                expect("reverse off beach, angle=" + angle + ", physics=" + physics, false,
                        BoatPickupSystem.surfaceDecision(false, state, () -> BoatHull.Support.SOLID,
                                () -> stern.touchesWater(beach, shore), () -> stern.wetEnd(beach, shore)).collectible);
                var corner = new Vector3d(-0.90, 0, 0.5);
                var wetPoints = new java.util.ArrayList<Double>();
                stern.debugSamples(corner, shore, false, (x, _, wet, column) -> {
                    if (wet && !column) wetPoints.add(x);
                });
                if (wetPoints.size() != 1 || !stern.touchesWater(corner, shore)) {
                    throw new AssertionError("Expected a single wet stern corner and wet hull columns");
                }
                var reason = BoatPickupSystem.surfaceDecision(stern.centerTouchesWater(corner, shore), state,
                        () -> BoatHull.Support.SOLID, () -> stern.touchesWater(corner, shore),
                        () -> stern.wetEnd(corner, shore));
                if (reason != (physics ? Reason.HULL : Reason.GROUNDED)) {
                    throw new AssertionError("Grounded boat with one wet stern corner: " + reason);
                }
            }
            for (double yaw : new double[]{1.5 * Math.PI - 0.3, 0.5 * Math.PI - 0.3}) {
                var angled = BoatHull.forBoat(BOUNDS, yaw);
                var bank = new Vector3d(-0.15 - angled.z() * angled.sin(), 0, 0.5);
                if (angled.centerTouchesWater(bank, shore)) {
                    throw new AssertionError("The centre should still be on the bank");
                }
                expect("angled boat at straight shore, physics=" + physics + ", yaw=" + yaw, false,
                        BoatPickupSystem.surfaceDecision(false, state, () -> BoatHull.Support.SOLID,
                                () -> angled.touchesWater(bank, shore), () -> angled.wetEnd(bank, shore)).collectible);
            }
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
        checkSnowMovement();
        checkSoftGroundSteps();
        checkMudMovement();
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
        checkParallelBankTurn();
        checkContactReuse();
        System.out.println("Passed shoreline movement scenarios.");
        System.out.println("Passed shoreline, surface interaction, lava contact and heating, and water surface cases.");
    }

    private static void checkContactReuse() {
        var contact = new BoatEnvironment.Contact();
        contact.classify(1, 1, true, true, true, false, false, () -> BoatHull.Support.ICE);
        if (contact.afloat() || contact.support() != BoatHull.Support.ICE) {
            throw new AssertionError("Ice must take precedence at the waterline");
        }
        contact.classify(2, 1.9, true, true, true, false, true, () -> {
            throw new AssertionError("A floating hull below the ice threshold needs no support probe");
        });
        if (!contact.afloat() || contact.waterSurface() != 2 || contact.support() != BoatHull.Support.NONE) {
            throw new AssertionError("Open water must clear the previous ice contact");
        }
    }

    private static void checkParallelBankTurn() {
        for (var type : new Fluid[]{Fluid.WATER, Fluid.POISON}) {
            checkParallelBankTurn(type);
            if (!BoatInertiaSystem.carriesIceSpeed(true, true, type, new Vector3d(15, 0, 0))) {
                throw new AssertionError("Expected ice momentum on " + type);
            }
        }
    }

    private static void checkParallelBankTurn(Fluid type) {
        var hull = BoatHull.forBoat(BOUNDS, 0);
        BoatHull.WaterColumn water = (x, _, _, _, keel) -> x < 0 && keel <= 1;
        var surface = new BoatWaterSurface.Surface(1, type, false);
        for (double x : new double[]{0.25, -0.25}) {
            var position = new Vector3d(x, 1, 0.5);
            var center = x < 0 ? surface : BoatWaterSurface.Surface.NONE;
            if (!hull.touchesWater(position, water) || hull.centerTouchesWater(position, water) != (x < 0)) {
                throw new AssertionError("Expected a hull straddling a straight bank");
            }
            for (int turn : new int[]{-1, 1}) {
                boolean check = BoatInertiaSystem.canStartBankTurn(turn, false, position, position, center, 1);
                var contact = new BoatEnvironment.Contact().classify(center.height(), 1, false, true, false, check, true,
                        () -> BoatHull.Support.SOLID);
                if (!check || contact.support() != BoatHull.Support.SOLID
                        || Math.signum(BoatInertiaSystem.steerBoat(0, turn, 0.05)) != turn) {
                    throw new AssertionError("A parallel bank must allow checking support for either turn");
                }
            }
            if (BoatInertiaSystem.canStartBankTurn(0, true, position, position, center, 1)
                    || BoatInertiaSystem.canStartBankTurn(1, true, new Vector3d(position).add(0, 0, 0.0031), position, center, 1)
                    || BoatInertiaSystem.canStartBankTurn(1, true, new Vector3d(position).add(0, 0.001, 0), position, center, 1)
                    || BoatInertiaSystem.canStartBankTurn(1, false, position, position, surface, 0.75)) {
                throw new AssertionError("Bank turns must not override travel or floating below the waterline");
            }
        }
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
        checkCurrentSpeedHandoff();
        checkDisabledFluidPickup();
        checkGroundedStart(false, true, false);
        checkGroundedStart(true, false, false);
    }

    private static void checkDebugDecision(BoatPhysicsSettings.State settings) {
        var hull = BoatHull.of(BOUNDS, 0);
        var bank = new Vector3d(0.5, 0, 0.25);
        for (int side : new int[]{-1, 1}) {
            for (boolean continuous : new boolean[]{false, true}) {
                BoatHull.WaterColumn sternEdge = (x, z, _, _, _) ->
                        x == side && (z == -1 || continuous && z == 0);
                var reason = BoatPickupSystem.surfaceDecision(hull.centerTouchesWater(bank, sternEdge), settings,
                        () -> BoatHull.Support.SOLID, () -> hull.touchesWater(bank, sternEdge),
                        () -> hull.wetEnd(bank, sternEdge, (_, _, _, _, _) -> false));
                if (reason.collectible != (!settings.enabled() && !continuous)) {
                    throw new AssertionError("Stern side " + side + ", continuous=" + continuous + ": " + reason);
                }
            }
            BoatHull.WaterColumn edge = (x, z, _, _, _) -> x == side && z >= 1;
            for (var fluid : new BoatWaterSurface.Fluid[]{BoatWaterSurface.Fluid.WATER, BoatWaterSurface.Fluid.TAR,
                    BoatWaterSurface.Fluid.SLIME, BoatWaterSurface.Fluid.LAVA, BoatWaterSurface.Fluid.POISON}) {
                var reason = BoatPickupSystem.surfaceDecision(hull.centerTouchesWater(bank, edge), settings,
                        () -> BoatHull.Support.SOLID, () -> hull.touchesWater(bank, edge),
                        () -> hull.wetEnd(bank, edge, fluid.usesWaterHandling() ? edge : (_, _, _, _, _) -> false));
                var expected = settings.enabled() ? Reason.HULL
                        : (fluid == Fluid.WATER || fluid == Fluid.POISON) ? Reason.BOW_SIDE_WATER : Reason.GROUNDED;
                if (reason != expected) throw new AssertionError("Bow side " + side + ", " + fluid + ": " + reason);
            }
        }
        for (var end : BoatHull.WetEnd.values()) {
            var reason = BoatPickupSystem.surfaceDecision(false, settings, () -> BoatHull.Support.SOLID,
                    () -> true, () -> end);
            var expected = settings.enabled() ? Reason.HULL : switch (end) {
                case STERN -> Reason.STERN;
                case STERN_EDGE -> Reason.STERN_EDGE;
                case BOW -> Reason.BOW;
                case BOW_SIDE_WATER -> Reason.BOW_SIDE_WATER;
                case NONE -> Reason.GROUNDED;
            };
            if (reason != expected) throw new AssertionError("Expected " + expected + ", got " + reason);
            var decision = new BoatPickupSystem.Decision(reason, LandInteraction.PICK_UP);
            if (!decision.action().equals(expected == Reason.GROUNDED ? "PICKUP" : "BOARD")) {
                throw new AssertionError("Incorrect debug action for " + reason);
            }
        }
        if (BoatPickupSystem.surfaceDecision(true, settings, () -> BoatHull.Support.ICE,
                () -> true, () -> BoatHull.WetEnd.STERN) != Reason.CENTER
                || !new BoatPickupSystem.Decision(Reason.LAND_DISABLED, LandInteraction.DROP).action().equals("DROP")
                || !new BoatPickupSystem.Decision(Reason.BURNING, LandInteraction.PICK_UP).action().equals("BLOCKED")) {
            throw new AssertionError("Debug overlay lost the interaction priority or player preference");
        }
    }

    private static void checkDebugSamples() {
        var hull = BoatHull.of(BOUNDS, Math.PI / 2);
        var position = new Vector3d(-0.25, 0, -0.5);
        BoatHull.WaterColumn water = (x, _, _, _, _) -> x < 0;
        for (boolean enhanced : new boolean[]{false, true}) {
            var points = new java.util.LinkedHashSet<Vector3d>();
            var columns = new java.util.HashSet<Vector3d>();
            hull.debugSamples(position, water, enhanced, (x, z, wet, column) -> {
                if (wet != (x < 0)) throw new AssertionError("Marker disagrees with its fluid column");
                (column ? columns : points).add(new Vector3d(x, 0, z));
            });
            if (points.size() != (enhanced ? 1 : 7) || columns.isEmpty()) {
                throw new AssertionError("Missing or duplicated hull probes");
            }
            expect("debug centre", hull.centerTouchesWater(position, water), points.getFirst().x < 0);
            if (!enhanced && points.stream().filter(p -> p.x < 0).count() != 3) {
                throw new AssertionError("Expected three wet stern probes and a dry bow");
            }
            expect("debug columns", hull.touchesWater(position, water), columns.stream().anyMatch(p -> p.x < 0));
        }
    }

    private static void checkDisabledFluidPickup() {
        var base = surfaceSettings(true, true, true, true);
        var noIce = surfaceSettings(true, false, true, true);
        for (var disabled : new Fluid[]{Fluid.SLIME, Fluid.LAVA, Fluid.TAR, Fluid.POISON}) {
            for (boolean control : new boolean[]{true, false}) {
                var settings = new BoatPhysicsSettings.State(true, true, true, base.ice(), base.npc(), base.fall(),
                        base.land(), true, base.snowSpeedPercent(), 10, 0, 0, disabled == Fluid.SLIME ? 0 : 10,
                        disabled == Fluid.LAVA ? 0 : 20, disabled == Fluid.TAR ? 0 : 25,
                        disabled == Fluid.POISON ? 0 : 100, control);
                for (var type : Fluid.values()) {
                    var surface = new BoatWaterSurface.Surface(1, type, false);
                    boolean blocked = BoatInertiaSystem.effectiveFluidSpeed(surface, 1, settings) == 0;
                    if (blocked != (control && type == disabled)) {
                        throw new AssertionError("Unexpected rowing restriction on " + type + " with " + disabled + " disabled");
                    }
                    if (blocked) {
                        var ice = BoatHull.Support.ICE;
                        if (BoatPickupSystem.disabledFluidDecision(surface, 1, settings, () -> ice) != Reason.ICE
                                || BoatPickupSystem.disabledFluidDecision(surface, 1, noIce, () -> ice) != Reason.FLUID_DISABLED
                                || BoatPickupSystem.disabledFluidDecision(surface, 1, settings,
                                        () -> BoatHull.Support.NONE) != Reason.FLUID_DISABLED
                                || BoatPickupSystem.disabledFluidDecision(surface, 0.9, settings,
                                        () -> ice) != Reason.FLUID_DISABLED) {
                            throw new AssertionError("Ice support must take precedence only at the waterline on " + type);
                        }
                    }
                }
            }
        }
        if (!new BoatPickupSystem.Decision(Reason.FLUID_DISABLED, LandInteraction.PICK_UP).action().equals("PICKUP")
                || !new BoatPickupSystem.Decision(Reason.FLUID_DISABLED, LandInteraction.DROP).action().equals("DROP")) {
            throw new AssertionError("Disabled fluids must respect the stranded boat preference");
        }
    }

    private static void checkCurrentSpeedHandoff() {
        for (var type : new Fluid[]{Fluid.SLIME, Fluid.LAVA, Fluid.TAR, Fluid.POISON, Fluid.WATER}) {
            var flow = new BoatWaterSurface.WaterBlock(6, 8, type);
            int speed = BoatInertiaSystem.fluidSpeedPercent(type, 50, 25, 100, 100);
            for (double bottom : new double[]{1, 0.8, 0.75}) {
                var surface = BoatWaterSurface.sample(0.5, bottom, 0.5, false, (_, y, _) -> y == 0 ? flow : null);
                var nativeContact = new BoatEnvironment.Contact().classify(surface.height(), bottom, false, true, false,
                        false, true, () -> BoatHull.Support.SOLID);
                var serverContact = new BoatEnvironment.Contact().classify(surface.height(), bottom, true, true, false,
                        false, true, () -> BoatHull.Support.SOLID);
                boolean limit = nativeContact.afloat() && BoatInertiaSystem.canLimitFluidSpeed(surface, bottom, speed);
                int blockedSpeed = BoatInertiaSystem.fluidSpeedPercent(type, 0, 0, 0, 0);
                if (BoatInertiaSystem.canLimitFluidSpeed(surface, bottom, blockedSpeed)
                        != (bottom <= 0.8 && type != Fluid.WATER)) {
                    throw new AssertionError("Unexpected zero-speed handoff for " + type);
                }
                boolean expected = bottom <= 0.8 && (type == Fluid.SLIME || type == Fluid.LAVA);
                if (!nativeContact.afloat() || limit != expected || (limit && !serverContact.afloat())) {
                    throw new AssertionError("Unexpected speed handoff for " + type + " at keel height " + bottom);
                }
            }
        }
        var falling = new BoatWaterSurface.Surface(1, Fluid.LAVA, true);
        if (BoatInertiaSystem.canLimitFluidSpeed(falling, 1, 25)) {
            throw new AssertionError("Falling lava must not trigger the speed limiter");
        }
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

        for (var support : new BoatHull.Support[]{BoatHull.Support.MUD, BoatHull.Support.SNOW, BoatHull.Support.ICE, BoatHull.Support.NONE}) {
            for (boolean contact : new boolean[]{true, false, true}) {
                boolean allowed = BoatInertiaSystem.allowsNativeFluid(support == BoatHull.Support.ICE,
                        support == BoatHull.Support.MUD || support == BoatHull.Support.SNOW);
                boolean control = BoatInertiaSystem.keepsServerControl(true, allowed && contact, support, false);
                if (allowed != (support == BoatHull.Support.NONE) || control == (allowed && contact)) {
                    throw new AssertionError("Unexpected control on " + support + " with fluid contact " + contact);
                }
            }
        }

        var dryBank = new BoatEnvironment.Contact().classify(Double.NaN, 1, false, false, false, false, true,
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
        var probe = new BoatBurnSystem.LavaProbe((x, y, z) -> x == 0 && y == 0 && z == -1 ? 1 : 0);
        boolean inLava = probe.touches(new Vector3d(0.5, 1.05, 1.5), hull);
        boolean outOfLava = probe.touches(new Vector3d(0.5, 1.05, 5), hull);
        if (probe.touches(new Vector3d(0.5, 1.10, 1.5), hull)
                || probe.touches(new Vector3d(0.5, -2, 1.5), hull)
                || !probe.touches(new Vector3d(0.5, 1.05, 1.5), hull)) {
            throw new AssertionError("Reused lava probes must refresh both vertical bounds after each move");
        }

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
        var probe = new BoatBurnSystem.LavaProbe((x, y, z) -> x == 0 && y == 0 && z == -1 ? lavaHeight : 0);
        boolean contact = probe.touches(position, hull);
        if (contact != expected) {
            throw new AssertionError(scenario + ": expected lava contact " + expected + ", got " + contact);
        }
    }

    private static BoatPhysicsSettings.State surfaceSettings(boolean ice, boolean land, boolean mud) {
        return surfaceSettings(true, ice, land, mud);
    }

    private static BoatPhysicsSettings.State surfaceSettings(boolean physics, boolean ice, boolean land, boolean mud) {
        return surfaceSettings(physics, ice, land, mud, true);
    }

    private static BoatPhysicsSettings.State surfaceSettings(boolean physics, boolean ice, boolean land, boolean mud,
                                                             boolean fluidControl) {
        return surfaceSettings(physics, ice, land, mud, fluidControl, 50);
    }

    private static BoatPhysicsSettings.State surfaceSettings(boolean physics, boolean ice, boolean land, boolean mud,
                                                             boolean fluidControl, int snowSpeed) {
        var defaults = BoatPhysicsSettings.IceTuning.DEFAULT;
        return new BoatPhysicsSettings.State(physics, true, true,
                new BoatPhysicsSettings.IceTuning(defaults.acceleration(), ice ? defaults.speedPercent() : 0,
                        defaults.inertia(), defaults.rebound(), defaults.impactSpin()),
                BoatPhysicsSettings.NpcTuning.DEFAULT, BoatPhysicsSettings.FallTuning.DEFAULT,
                new BoatPhysicsSettings.LandTuning(land ? 100 : 0, 100), true,
                snowSpeed, mud ? 80 : 0, 0, 0, 50, 50, 100, 100, fluidControl);
    }

    private static void checkSoftGroundSteps() {
        for (var target : new BoatHull.Support[]{BoatHull.Support.SOLID, BoatHull.Support.ICE}) {
            boolean ice = target == BoatHull.Support.ICE;
            var enabled = surfaceSettings(ice, !ice, true);
            var disabled = surfaceSettings(!ice, ice, true);
            for (int direction : new int[]{-1, 1}) {
                var hit = new BoatTrajectory.DriftHit(0.5, direction, 4, 0, -direction, 0, target, BOUNDS);
                for (double keel : new double[]{4.875, 4.885}) {
                    double lift = BoatInertiaSystem.softGroundLift(keel, hit, enabled);
                    if (Math.abs(keel + lift - 5 - BoatHull.ICE_CONTACT_TOLERANCE) > 1e-9) {
                        throw new AssertionError("Expected clearance over the lip onto " + target);
                    }
                }
                if (BoatInertiaSystem.softGroundLift(4.875, hit, disabled) != 0
                        || BoatInertiaSystem.softGroundLift(4.5, hit, enabled) != 0
                        || BoatInertiaSystem.softGroundLift(4, hit, enabled) != 0
                        || BoatInertiaSystem.softGroundLift(5, hit, enabled) != 0) {
                    throw new AssertionError("Only a small rise onto enabled terrain should lift the hull");
                }
            }
        }
    }

    private static void checkSnowMovement() {
        var snow = BoatHull.Support.NONE.withBlock("Snow");
        if (snow != BoatHull.Support.SNOW || snow.withBlock("Ice") != BoatHull.Support.ICE
                || snow.withBlock("Dirt") != BoatHull.Support.SOLID || BoatHull.Support.SOLID.withBlock("Snow") != BoatHull.Support.SOLID
                || !BoatTrajectory.canStepOnto(snow, false, false, true, 1)) {
            throw new AssertionError("Snow must support shoreline entry and respect mixed terrain");
        }
        for (boolean physics : new boolean[]{true, false}) {
            for (boolean others : new boolean[]{true, false}) {
                for (int speed : new int[]{0, 1, 50, 100}) {
                    var settings = surfaceSettings(physics, others, others, others, others, speed);
                    boolean enabled = physics && speed > 0;
                    var reason = BoatPickupSystem.surfaceDecision(false, settings, () -> snow, () -> false,
                            () -> BoatHull.WetEnd.NONE);
                    if (settings.canDriveOnSnow() != enabled || reason.collectible == enabled
                            || reason != (enabled ? BoatPickupSystem.Reason.SNOW : BoatPickupSystem.Reason.SNOW_DISABLED)) {
                        throw new AssertionError("Snow pickup and movement disagree for " + settings);
                    }
                    expectPickup("Snow with a floating centre", settings, snow, true, true, false);
                }
            }
        }
    }

    private static void checkMudMovement() {
        boolean[] flags = {false, true};
        for (boolean physics : flags) {
            for (boolean fluids : flags) {
                for (boolean land : flags) {
                    for (boolean mud : flags) {
                        var settings = surfaceSettings(physics, false, land, mud, fluids);
                        boolean navigable = physics && mud;
                        var reason = BoatPickupSystem.surfaceDecision(false, settings, () -> BoatHull.Support.MUD,
                                () -> false, () -> BoatHull.WetEnd.NONE);
                        var expected = navigable ? BoatPickupSystem.Reason.MUD : BoatPickupSystem.Reason.MUD_DISABLED;
                        if (settings.canDriveOnMud() != navigable || reason != expected || reason.collectible == navigable) {
                            throw new AssertionError("Mud navigation and pickup disagree for " + settings);
                        }
                        expectPickup("Land independent of mud", settings, BoatHull.Support.SOLID,
                                false, false, !(physics && land));
                        if (physics) {
                            expectPickup("Wet hull on mud", settings, BoatHull.Support.MUD, false, true, false);
                        }
                    }
                }
            }
        }
    }

    private static void checkSurfaceSettings(boolean ice, boolean land, boolean mud) {
        var settings = surfaceSettings(ice, land, mud);
        String scenario = "Ice enabled=" + ice + ", land enabled=" + land + ", mud enabled=" + mud;
        for (var support : BoatHull.Support.values()) {
            boolean stationary = BoatInertiaSystem.allowsStationaryRowing(support, settings);
            boolean expected = (support == BoatHull.Support.ICE && !ice) || (support == BoatHull.Support.SOLID && !land);
            if (stationary != expected) {
                throw new AssertionError(scenario + ": unexpected stationary rowing on " + support);
            }
            if (stationary && (!BoatInertiaSystem.keepsServerControl(false, false, support, stationary)
                    || BoatMovement.piloted(true, false, true, true, support) != BoatMovement.NONE)) {
                throw new AssertionError(scenario + ": stationary rowing must not drive the boat or take over water");
            }
        }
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
        var defaults = new BoatPhysicsSettings.State(true, true, true, BoatPhysicsSettings.IceTuning.DEFAULT,
                BoatPhysicsSettings.NpcTuning.DEFAULT, BoatPhysicsSettings.FallTuning.DEFAULT,
                BoatPhysicsSettings.LandTuning.DEFAULT, true,
                50, 100, 0, 0, 50, 50, 100, 100, true);
        expectPickup(scenario, defaults, support, hull.centerTouchesWater(position, water),
                hull.touchesWater(position, water), collectible);
    }

    private static void expectPickup(String scenario, BoatPhysicsSettings.State settings, BoatHull.Support support,
                                     boolean centerTouchesWater, boolean touchesWater, boolean collectible) {
        expect(scenario, collectible, BoatPickupSystem.surfaceDecision(centerTouchesWater, settings,
                () -> support, () -> touchesWater, () -> BoatHull.WetEnd.NONE).collectible);
    }

    private static void expect(String scenario, boolean expected, boolean actual) {
        if (actual != expected) {
            throw new AssertionError(scenario + ", " + "pickup" + ": expected " + expected + ", got " + actual);
        }
    }
}
