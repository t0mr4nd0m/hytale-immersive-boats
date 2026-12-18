package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.vehicle.BoatConstants;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.FluidSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;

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

    static boolean isLavaBlock(@Nullable BlockSection blocks, int x, int y, int z) {
        // Full lava can be stored as Fluid_Lava in the block layer.
        var block = blocks == null ? null : BlockType.getAssetMap().getAsset(blocks.get(x, y, z));
        return block != null && "Lava".equals(block.getGroup());
    }

    static double find(ChunkStore chunks, double x, double hullY, double z, boolean buoyantOnly) {
        return sample(chunks, x, hullY, z, buoyantOnly).height();
    }

    static Surface sample(ChunkStore chunks, double x, double hullY, double z, boolean buoyantOnly) {
        return sample(x, hullY, z, buoyantOnly, (blockX, y, blockZ) -> readWater(chunks, blockX, y, blockZ));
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
            double surface = y + Math.min(1.0, (double) water.level() / water.maxLevel());
            if (Math.abs(surface - hullY) <= MAX_SURFACE_DISTANCE) {
                return new Surface(surface, water.fluid(), falling);
            }
        }
        return Surface.NONE;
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
        var store = chunks.getStore();
        if (isLavaBlock(store.getComponent(ref, BlockSection.getComponentType()), x, y, z)) {
            return new WaterBlock(1, 1, Fluid.LAVA);
        }
        var section = store.getComponent(ref, FluidSection.getComponentType());
        if (section == null) {
            return null;
        }
        int level = section.getFluidLevel(x, y, z);
        if (level <= 0) {
            return null;
        }
        var fluid = section.getFluid(x, y, z);
        if (fluid == null) {
            return null;
        }
        var type = fluidType(fluid.getId(), fluid.getFluidFXId());
        return type == Fluid.NONE ? null : new WaterBlock(level, fluid.getMaxFluidLevel(), type);
    }

    @FunctionalInterface
    interface WaterColumn {
        @Nullable WaterBlock getWater(int x, int y, int z);
    }

    record Surface(double height, Fluid fluid, boolean falling) {
        static final Surface NONE = new Surface(Double.NaN, Fluid.NONE, false);
    }

    record WaterBlock(int level, int maxLevel, Fluid fluid) {
        WaterBlock(int level, int maxLevel) {
            this(level, maxLevel, Fluid.WATER);
        }
    }
}
