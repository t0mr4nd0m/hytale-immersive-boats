package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.vehicle.BoatConstants;

import javax.annotation.Nullable;

final class BoatWaterSurface {
    private static final double MAX_SURFACE_DISTANCE = 0.65;

    private BoatWaterSurface() {}

    enum Fluid { NONE, WATER, SLIME, LAVA, TAR }

    static Fluid fluidType(String id, String fluidFX) {
        // Both tar variants use the water FX, so identify them before checking FX.
        return switch (id) {
            case "Tar", "Tar_Source", "Tar_Void", "Tar_Void_Source" -> Fluid.TAR;
            default -> fluidType(fluidFX);
        };
    }

    static Fluid fluidType(String fluidFX) {
        return switch (fluidFX) {
            case "Water" -> Fluid.WATER;
            case "Slime" -> Fluid.SLIME;
            case "Lava" -> Fluid.LAVA;
            case null, default -> Fluid.NONE;
        };
    }

    static boolean isNavigable(String fluidFX) {
        return fluidType(fluidFX) != Fluid.NONE;
    }

    static double find(BoatFluidReader fluids, double x, double hullY, double z, boolean buoyantOnly) {
        return sample(fluids, x, hullY, z, buoyantOnly).height();
    }

    static Surface sample(BoatFluidReader fluids, double x, double hullY, double z, boolean buoyantOnly) {
        return sample(x, hullY, z, buoyantOnly, fluids::waterAt);
    }

    static Surface sample(double x, double hullY, double z, boolean buoyantOnly, WaterColumn column) {
        int blockX = (int) Math.floor(x);
        int blockZ = (int) Math.floor(z);
        int hullBlockY = (int) Math.floor(hullY);
        for (int y = hullBlockY + 1; y >= hullBlockY - 1; y--) {
            var water = column.getWater(blockX, y, blockZ);
            if (water == null || water.level() <= 0) {
                continue;
            }
            // IdlePhysics treats full-flow water as falling fluid, with no buoyancy.
            boolean falling = water.maxLevel() > 1 && water.level() >= water.maxLevel();
            if (buoyantOnly && falling) {
                continue;
            }
            double surface = y + water.height();
            if (Math.abs(surface - hullY) <= MAX_SURFACE_DISTANCE) {
                return new Surface(surface, water.fluid(), falling);
            }
        }
        return Surface.NONE;
    }

    static boolean touchesFlowingWater(BoatFluidReader fluids, double x, double hullY, double z) {
        return touchesFlowingWater(x, hullY, z, fluids::waterAt);
    }

    static boolean touchesFlowingWater(double x, double hullY, double z, WaterColumn column) {
        int blockX = (int) Math.floor(x);
        int blockZ = (int) Math.floor(z);
        double lower = hullY - BoatConstants.SURFACE_PROBE_DEPTH;
        int top = (int) Math.floor(hullY + BoatConstants.SURFACE_PROBE_DEPTH);
        // Include a full block whose surface touches the lower edge of the probe.
        for (int y = (int) Math.ceil(lower) - 1; y <= top; y++) {
            var water = column.getWater(blockX, y, blockZ);
            if (water != null && water.maxLevel() > 1 && water.level() > 0
                    && y + water.height() >= lower) {
                return true;
            }
        }
        return false;
    }

    @FunctionalInterface
    interface WaterColumn {
        @Nullable WaterBlock getWater(int x, int y, int z);
    }

    record Surface(double height, Fluid fluid, boolean falling) {
        static final Surface NONE = new Surface(Double.NaN, Fluid.NONE, false);
    }

    static double height(int level, int maxLevel) {
        return Math.min(1.0, (double) level / maxLevel);
    }

    record WaterBlock(int level, int maxLevel, Fluid fluid) {
        double height() {
            return BoatWaterSurface.height(level, maxLevel);
        }

        WaterBlock(int level, int maxLevel) {
            this(level, maxLevel, Fluid.WATER);
        }
    }
}
