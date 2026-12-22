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
final class BoatFluidReader implements BoatTrajectory.Storage, BoatGroundTrail.Terrain, AutoCloseable {
    private static final ThreadLocal<BoatFluidReader> LOCAL = ThreadLocal.withInitial(BoatFluidReader::new);
    private static final String LAVA_FX = "Lava";
    static final WaterBlock BLOCK_LAVA = new WaterBlock(1, 1, Fluid.LAVA);
    final BoatBurnSystem.LavaProbe lavaProbe = new BoatBurnSystem.LavaProbe(this::lavaHeight);
    private ChunkStore chunks;
    private Ref<ChunkStore> firstSection;
    private int firstX, firstY, firstZ;
    private BoundarySections boundary;

    private BoatFluidReader() {}

    /** Borrow for synchronous use in a try-with-resources block. */
    static BoatFluidReader acquire(ChunkStore chunks) {
        var reader = LOCAL.get();
        // A nested query must not replace the outer update's world or cached sections.
        if (reader.chunks != null) reader = new BoatFluidReader();
        reader.chunks = chunks;
        return reader;
    }

    @Override
    public void close() {
        firstSection = null;
        boundary = null;
        chunks = null;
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

    @Nullable
    BlockType trailBlock(int bx, int by, int bz) {
        var ref = sectionAt(bx, by, bz);
        if (ref == null) return null;
        var blocks = chunks.getStore().getComponent(ref, BlockSection.getComponentType());
        return blocks == null ? null : BlockType.getAssetMap().getAsset(blocks.get(bx, by, bz));
    }

    // Sample only loaded terrain at the keel. A fluid covering the imprint takes precedence.
    @Override
    public double trailSurface(double x, double keel, double z) {
        int bx = (int) Math.floor(x);
        int by = (int) Math.floor(keel - BoatGroundTrail.TOLERANCE);
        int bz = (int) Math.floor(z);
        var block = trailBlock(bx, by, bz);
        if (block == null) return Double.NaN;
        return exposedSurface(bx, bz, BoatGroundTrail.surface(by, keel, block.getGroup(),
                block.getBlockSoundSetId(), block.getHitboxType()));
    }

    double exposedSurface(int bx, int bz, double surface) {
        if (Double.isNaN(surface)) return Double.NaN;
        int above = (int) Math.floor(surface);
        if (!loaded(bx, above, bz) || waterAt(bx, above, bz) != null) return Double.NaN;
        return surface;
    }

    private boolean isLavaBlock(Ref<ChunkStore> ref, int x, int y, int z) {
        var blocks = chunks.getStore().getComponent(ref, BlockSection.getComponentType());
        var block = blocks == null ? null : BlockType.getAssetMap().getAsset(blocks.get(x, y, z));
        return block != null && "Lava".equals(block.getGroup());
    }

    @Nullable
    WaterBlock waterAt(int x, int y, int z) {
        var ref = sectionAt(x, y, z);
        if (ref == null) return null;
        if (isLavaBlock(ref, x, y, z)) return BLOCK_LAVA;
        var section = chunks.getStore().getComponent(ref, FluidSection.getComponentType());
        if (section == null) return null;
        var fluid = section.getFluid(x, y, z);
        if (fluid == null) return null;
        return water(fluid.getId(), fluid.getFluidFXId(), section.getFluidLevel(x, y, z), fluid.getMaxFluidLevel());
    }

    Fluid contactAt(int x, int y, int z, double keel, boolean assumeWaterInUnloadedSections) {
        var ref = sectionAt(x, y, z);
        if (ref == null) return assumeWaterInUnloadedSections ? Fluid.WATER : Fluid.NONE;
        // Block-layer lava fills the sampled block regardless of the fluid level.
        if (isLavaBlock(ref, x, y, z)) return Fluid.LAVA;
        var section = chunks.getStore().getComponent(ref, FluidSection.getComponentType());
        if (section == null) return Fluid.NONE;
        var fluid = section.getFluid(x, y, z);
        if (fluid == null) return Fluid.NONE;
        return contact(fluid.getId(), fluid.getFluidFXId(), section.getFluidLevel(x, y, z),
                fluid.getMaxFluidLevel(), y, keel);
    }

    double lavaHeight(int x, int y, int z) {
        var ref = sectionAt(x, y, z);
        if (ref == null) return 0;
        if (isLavaBlock(ref, x, y, z)) return 1;
        return fluidLavaHeight(chunks.getStore().getComponent(ref, FluidSection.getComponentType()), x, y, z);
    }

    // Burn probes only need the height.
    static double fluidLavaHeight(@Nullable FluidSection section, int x, int y, int z) {
        if (section == null) return 0;
        var fluid = section.getFluid(x, y, z);
        if (fluid == null || !LAVA_FX.equals(fluid.getFluidFXId())) return 0;
        return BoatWaterSurface.height(section.getFluidLevel(x, y, z), fluid.getMaxFluidLevel());
    }

    private static Fluid effectType(@Nullable String fx) {
        return switch (fx) {
            case "Water" -> Fluid.WATER;
            case "Slime" -> Fluid.SLIME;
            case LAVA_FX -> Fluid.LAVA;
            case null, default -> Fluid.NONE;
        };
    }

    // Tar and poison share water FX, but their IDs determine the boat's speed settings.
    private static Fluid type(String id, Fluid effect) {
        return switch (id) {
            case "Tar", "Tar_Source", "Tar_Void", "Tar_Void_Source" -> Fluid.TAR;
            case "Poison", "Poison_Source" -> Fluid.POISON;
            default -> effect;
        };
    }

    @Nullable
    static WaterBlock water(String id, @Nullable String fx, int level, int maxLevel) {
        if (level <= 0) return null;
        var fluid = type(id, effectType(fx));
        return fluid == Fluid.NONE ? null : new WaterBlock(level, maxLevel, fluid);
    }

    static Fluid contact(String id, @Nullable String fx, int level, int maxLevel, int y, double keel) {
        if (level <= 0) return Fluid.NONE;
        var effect = effectType(fx);
        return effect != Fluid.NONE && y + BoatWaterSurface.height(level, maxLevel) >= keel
                ? type(id, effect) : Fluid.NONE;
    }
}
