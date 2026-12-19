package org.immersiveboats.boat;

import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.universe.world.accessor.SectionReader;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.FluidSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import org.immersiveboats.boat.BoatWaterSurface.Fluid;
import org.immersiveboats.boat.BoatWaterSurface.WaterBlock;

import javax.annotation.Nullable;

/** Shares section references only within one system update for one boat. */
final class BoatFluidReader implements BoatTrajectory.Storage {
    private final ChunkStore chunks;
    private final SectionReader sections;

    BoatFluidReader(ChunkStore chunks) {
        this.chunks = chunks;
        sections = new SectionReader(chunks);
    }

    @Override
    public boolean loaded(int x, int y, int z) {
        return sections.hasStorageInMemory(x, y, z);
    }

    private Cell read(int x, int y, int z) {
        var ref = sections.sectionAt(x, y, z);
        if (ref == null) {
            return Cell.UNLOADED;
        }
        var store = chunks.getStore();
        var blocks = store.getComponent(ref, BlockSection.getComponentType());
        var block = blocks == null ? null : BlockType.getAssetMap().getAsset(blocks.get(x, y, z));
        if (block != null && "Lava".equals(block.getGroup())) {
            return Cell.BLOCK_LAVA;
        }
        var section = store.getComponent(ref, FluidSection.getComponentType());
        var fluid = section == null ? null : section.getFluid(x, y, z);
        if (fluid == null) {
            return Cell.EMPTY;
        }
        return new Cell(fluid.getId(), fluid.getFluidFXId(), section.getFluidLevel(x, y, z), fluid.getMaxFluidLevel());
    }

    @Nullable
    WaterBlock waterAt(int x, int y, int z) {
        return read(x, y, z).water();
    }

    Fluid contactAt(int x, int y, int z, double keel, boolean assumeWaterInUnloadedSections) {
        return read(x, y, z).contact(y, keel, assumeWaterInUnloadedSections);
    }

    double lavaHeight(int x, int y, int z) {
        return read(x, y, z).lavaHeight();
    }

    enum Layer { UNLOADED, EMPTY, BLOCK, FLUID }

    record Cell(Layer layer, String id, String fx, int level, int maxLevel) {
        Cell(String id, String fx, int level, int maxLevel) {
            this(Layer.FLUID, id, fx, level, maxLevel);
        }

        static final Cell UNLOADED = new Cell(Layer.UNLOADED, "", null, 0, 1);
        static final Cell EMPTY = new Cell(Layer.EMPTY, "", null, 0, 1);
        static final Cell BLOCK_LAVA = new Cell(Layer.BLOCK, "Fluid_Lava", "Lava", 1, 1);

        @Nullable
        WaterBlock water() {
            if (level <= 0) {
                return null;
            }
            var type = BoatWaterSurface.fluidType(id, fx);
            return type == Fluid.NONE ? null : new WaterBlock(level, maxLevel, type);
        }

        Fluid contact(int y, double keel, boolean assumeWaterInUnloadedSections) {
            if (layer == Layer.UNLOADED && assumeWaterInUnloadedSections) {
                return Fluid.WATER;
            }
            // Block-layer lava fills the entire sampled block regardless of fluid level.
            if (layer == Layer.BLOCK) {
                return Fluid.LAVA;
            }
            if (level > 0 && BoatWaterSurface.isNavigable(fx) && y + BoatWaterSurface.height(level, maxLevel) >= keel) {
                return BoatWaterSurface.fluidType(id, fx);
            }
            return Fluid.NONE;
        }

        double lavaHeight() {
            return "Lava".equals(fx) ? BoatWaterSurface.height(level, maxLevel) : 0;
        }
    }
}
