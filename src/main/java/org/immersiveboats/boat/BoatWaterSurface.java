package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.vehicle.BoatConstants;
import com.hypixel.hytale.server.core.universe.world.chunk.section.FluidSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;

import javax.annotation.Nullable;

final class BoatWaterSurface {
    private static final double MAX_SURFACE_DISTANCE = 0.65;

    private BoatWaterSurface() {}

    static double find(ChunkStore chunks, double x, double hullY, double z, boolean buoyantOnly) {
        return find(x, hullY, z, buoyantOnly, (blockX, y, blockZ) -> readWater(chunks, blockX, y, blockZ));
    }

    static double find(double x, double hullY, double z, boolean buoyantOnly, WaterColumn column) {
        int blockX = (int) Math.floor(x);
        int blockZ = (int) Math.floor(z);
        int hullBlockY = (int) Math.floor(hullY);
        for (int y = hullBlockY + 1; y >= hullBlockY - 1; y--) {
            var water = column.getWater(blockX, y, blockZ);
            if (water == null || water.level() <= 0) {
                continue;
            }
            // IdlePhysics treats full-flow water as falling fluid, with no buoyancy.
            if (buoyantOnly && water.maxLevel() > 1 && water.level() >= water.maxLevel()) {
                continue;
            }
            double surface = y + Math.min(1.0, (double) water.level() / water.maxLevel());
            if (Math.abs(surface - hullY) <= MAX_SURFACE_DISTANCE) {
                return surface;
            }
        }
        return Double.NaN;
    }

    static boolean touchesFlowingWater(ChunkStore chunks, double x, double hullY, double z) {
        return touchesFlowingWater(x, hullY, z, (blockX, y, blockZ) -> readWater(chunks, blockX, y, blockZ));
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
                    && y + Math.min(1.0, (double) water.level() / water.maxLevel()) >= lower) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static WaterBlock readWater(ChunkStore chunks, int x, int y, int z) {
        var ref = chunks.getChunkSectionReferenceAtBlock(x, y, z);
        if (ref == null || !ref.isValid()) {
            return null;
        }
        var section = chunks.getStore().getComponent(ref, FluidSection.getComponentType());
        if (section == null) {
            return null;
        }
        int level = section.getFluidLevel(x, y, z);
        if (level <= 0) {
            return null;
        }
        var fluid = section.getFluid(x, y, z);
        return fluid != null && "Water".equals(fluid.getFluidFXId()) ? new WaterBlock(level, fluid.getMaxFluidLevel()) : null;
    }

    @FunctionalInterface
    interface WaterColumn {
        @Nullable WaterBlock getWater(int x, int y, int z);
    }

    record WaterBlock(int level, int maxLevel) {}
}
