package org.immersiveboats.boat;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.math.util.ChunkUtil;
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
    private static final String LAVA_FX = "Lava";
    private final ChunkStore chunks;
    private Ref<ChunkStore> firstSection;
    private int firstX, firstY, firstZ;
    private BoundarySections boundary;

    BoatFluidReader(ChunkStore chunks) {
        this.chunks = chunks;
    }

    // Keep the common single-section path small. A hull crossing one boundary
    // needs just one more reference, not a full section map.
    @Nullable
    Ref<ChunkStore> sectionAt(int x, int y, int z) {
        int sx = ChunkUtil.chunkCoordinate(x);
        int sy = ChunkUtil.chunkCoordinate(y);
        int sz = ChunkUtil.chunkCoordinate(z);
        if (firstSection != null && firstSection.isValid()) {
            if (sx == firstX && sy == firstY && sz == firstZ) {
                return firstSection;
            }
            if (boundary != null && boundary.ref.isValid()) {
                if (boundary.x == sx && boundary.y == sy && boundary.z == sz) {
                    return boundary.ref;
                }
                if (boundary.others == null) {
                    boundary.others = new SectionReader(chunks);
                }
                return boundary.others.sectionAt(x, y, z);
            }
            var second = chunks.getChunkSectionReferenceAtBlock(x, y, z);
            if (second == null || !second.isValid()) return null;
            boundary = new BoundarySections(sx, sy, sz, second);
            return second;
        }
        var ref = chunks.getChunkSectionReferenceAtBlock(x, y, z);
        if (ref == null || !ref.isValid()) {
            return null;
        }
        firstSection = ref;
        firstX = sx;
        firstY = sy;
        firstZ = sz;
        return ref;
    }

    private static final class BoundarySections {
        final int x, y, z;
        final Ref<ChunkStore> ref;
        SectionReader others;

        BoundarySections(int x, int y, int z, Ref<ChunkStore> ref) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.ref = ref;
        }
    }

    @Override
    public boolean loaded(int x, int y, int z) {
        var ref = sectionAt(x, y, z);
        return ref != null && chunks.getStore().getComponent(ref, BlockSection.getComponentType()) != null;
    }

    private boolean isLavaBlock(Ref<ChunkStore> ref, int x, int y, int z) {
        var blocks = chunks.getStore().getComponent(ref, BlockSection.getComponentType());
        var block = blocks == null ? null : BlockType.getAssetMap().getAsset(blocks.get(x, y, z));
        return block != null && "Lava".equals(block.getGroup());
    }

    private Cell read(int x, int y, int z) {
        var ref = sectionAt(x, y, z);
        if (ref == null) {
            return Cell.UNLOADED;
        }
        if (isLavaBlock(ref, x, y, z)) {
            return Cell.BLOCK_LAVA;
        }
        var section = chunks.getStore().getComponent(ref, FluidSection.getComponentType());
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
        var ref = sectionAt(x, y, z);
        if (ref == null) return 0;
        if (isLavaBlock(ref, x, y, z)) return 1;
        return fluidLavaHeight(chunks.getStore().getComponent(ref, FluidSection.getComponentType()), x, y, z);
    }

    // Burn probes only need the height. Avoid building a Cell for every hull sample.
    static double fluidLavaHeight(@Nullable FluidSection section, int x, int y, int z) {
        if (section == null) return 0;
        var fluid = section.getFluid(x, y, z);
        if (fluid == null || !LAVA_FX.equals(fluid.getFluidFXId())) return 0;
        return BoatWaterSurface.height(section.getFluidLevel(x, y, z), fluid.getMaxFluidLevel());
    }

    enum Layer { UNLOADED, EMPTY, BLOCK, FLUID }

    record Cell(Layer layer, Fluid type, Fluid fxType, int level, int maxLevel) {
        static final Cell UNLOADED = new Cell(Layer.UNLOADED, Fluid.NONE, Fluid.NONE, 0, 1);
        static final Cell EMPTY = new Cell(Layer.EMPTY, Fluid.NONE, Fluid.NONE, 0, 1);
        static final Cell BLOCK_LAVA = new Cell(Layer.BLOCK, Fluid.LAVA, Fluid.LAVA, 1, 1);

        Cell(String id, String fx, int level, int maxLevel) {
            this(id, switch (fx) {
                case "Water" -> Fluid.WATER;
                case "Slime" -> Fluid.SLIME;
                case LAVA_FX -> Fluid.LAVA;
                case null, default -> Fluid.NONE;
            }, level, maxLevel);
        }

        // Tar shares water FX. Keep the FX classification for hull contact and burning.
        private Cell(String id, Fluid fxType, int level, int maxLevel) {
            this(Layer.FLUID, switch (id) {
                case "Tar", "Tar_Source", "Tar_Void", "Tar_Void_Source" -> Fluid.TAR;
                default -> fxType;
            }, fxType, level, maxLevel);
        }

        boolean navigable() {
            return level > 0 && fxType != Fluid.NONE;
        }

        @Nullable
        WaterBlock water() {
            if (level <= 0) {
                return null;
            }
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
            if (navigable() && y + BoatWaterSurface.height(level, maxLevel) >= keel) {
                return type;
            }
            return Fluid.NONE;
        }
    }
}
