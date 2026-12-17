package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.interactions.SpawnBoatInteraction;
import com.hypixel.hytale.component.ComponentAccessor;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.server.core.modules.collision.CollisionModule;
import com.hypixel.hytale.server.core.modules.collision.CollisionResult;
import com.hypixel.hytale.server.core.modules.entity.component.BoundingBox;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.FluidSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.joml.Vector3d;

import javax.annotation.Nullable;

record BoatHull(double x, double z, double halfWidth, double halfLength,
                    double bottom, double top, double cos, double sin) {
    static final double ICE_CONTACT_TOLERANCE = 0.01;
    static final double FLUID_CONTACT_DEPTH = 0.09;
    private static final double NAVIGATION_INSET = 0.3;
    private static final double SUPPORT_PROBE_DEPTH = 0.06;

    static Support supportBelow(ComponentAccessor<EntityStore> accessor, Vector3d position, Box bounds, float yaw) {
        // Start slightly above the resting position to account for rounding in the client position.
        var start = new Vector3d(position).add(0, ICE_CONTACT_TOLERANCE, 0);
        var down = new Vector3d(0, -SUPPORT_PROBE_DEPTH, 0);
        var result = new CollisionResult();
        result.getConfig().setCollideWithDamageBlocks(false);
        result.getConfig().extraBlockCollisionFilter = config -> SpawnBoatInteraction.isHardBlock(config.blockType);
        var surface = Support.NONE;
        for (var box : SpawnBoatInteraction.getHullCollisionBoxes(bounds, yaw)) {
            CollisionModule.findCollisions(box, start, down, false, result, accessor);
            var support = result.getFirstBlockCollision();
            if (support != null && support.blockType != null) {
                if ("Ice".equals(support.blockType.getGroup())) {
                    return Support.ICE;
                }
                if (surface != Support.SOLID) {
                    surface = "Mud".equals(support.blockType.getGroup()) ? Support.MUD : Support.SOLID;
                }
            }
        }
        return surface;
    }

    enum Support {
        NONE, ICE, MUD, SOLID
    }

    @Nullable
    static Box bounds(@Nullable ModelComponent model, @Nullable BoundingBox collisionBounds) {
        // The model bounds already include the model scale.
        var modelBounds = model == null ? null : model.getModel().getBoundingBox();
        return modelBounds != null ? modelBounds : collisionBounds == null ? null : collisionBounds.getBoundingBox();
    }

    static BoatHull forBoat(Box box, double bodyYaw) {
        // Hytale draws the hull half a turn away from the entity's body yaw.
        return of(box, bodyYaw - Math.PI);
    }

    static BoatHull of(Box box, double yaw) {
        return new BoatHull((box.min.x + box.max.x) / 2, (box.min.z + box.max.z) / 2,
                (box.max.x - box.min.x) / 2, (box.max.z - box.min.z) / 2,
                box.min.y, box.max.y, Math.cos(yaw), Math.sin(yaw));
    }

    boolean touchesWater(ChunkStore chunks, Vector3d position, boolean assumeWaterInUnloadedSections) {
        return touchesWater(position, (x, z, minY, maxY, keel) ->
                waterInColumn(chunks, x, z, minY, maxY, keel, assumeWaterInUnloadedSections));
    }

    boolean centerTouchesWater(ChunkStore chunks, Vector3d position) {
        return centerTouchesWater(position, (x, z, minY, maxY, keel) ->
                waterInColumn(chunks, x, z, minY, maxY, keel, true));
    }

    boolean centerTouchesWater(Vector3d position, WaterColumn water) {
        int centerX = (int) Math.floor(worldX(position, x, z));
        int centerZ = (int) Math.floor(worldZ(position, x, z));
        return waterContact(position, water).test(centerX, centerZ);
    }

    boolean touchesWater(Vector3d position, WaterColumn water) {
        // Ignore the model overhang for navigation and pickup, but keep it for lava heating.
        return anyColumn(position, waterContact(position, water), NAVIGATION_INSET);
    }

    private ColumnCheck waterContact(Vector3d position, WaterColumn water) {
        double keel = position.y + bottom - FLUID_CONTACT_DEPTH;
        // A full water block immediately below the keel can touch it at an integer height.
        int minY = (int) Math.ceil(keel) - 1;
        int maxY = (int) Math.ceil(position.y + top);
        return (x, z) -> water.test(x, z, minY, maxY, keel);
    }

    private static boolean waterInColumn(ChunkStore chunks, int x, int z, int minY, int maxY, double keel,
                                         boolean assumeWaterInUnloadedSections) {
        for (int y = minY; y < maxY; y++) {
            var ref = chunks.getChunkSectionReferenceAtBlock(x, y, z);
            if (ref == null || !ref.isValid()) {
                if (assumeWaterInUnloadedSections) {
                    return true;
                }
                continue;
            }
            var store = chunks.getStore();
            if (BoatWaterSurface.isLavaBlock(store.getComponent(ref, BlockSection.getComponentType()), x, y, z)) {
                return true;
            }
            var section = store.getComponent(ref, FluidSection.getComponentType());
            var fluid = section == null ? null : section.getFluid(x, y, z);
            if (fluid != null && BoatWaterSurface.isNavigable(fluid.getFluidFXId())) {
                int level = section.getFluidLevel(x, y, z);
                if (level > 0 && y + Math.min(1.0, (double) level / fluid.getMaxFluidLevel()) >= keel) {
                    return true;
                }
            }
        }
        return false;
    }

    @FunctionalInterface
    interface WaterColumn {
        boolean test(int x, int z, int minY, int maxY, double keel);
    }

    double worldX(Vector3d position, double localX, double localZ) {
        return position.x + (localX * cos + localZ * sin);
    }

    double worldZ(Vector3d position, double localX, double localZ) {
        return position.z + (localZ * cos - localX * sin);
    }

    boolean anyColumn(Vector3d position, ColumnCheck check) {
        return anyColumn(position, check, 0);
    }

    private boolean anyColumn(Vector3d position, ColumnCheck check, double inset) {
        double widthRadius = Math.max(0, halfWidth - inset);
        double lengthRadius = Math.max(0, halfLength - inset);
        double centerX = worldX(position, x, z);
        double centerZ = worldZ(position, x, z);
        double absCos = Math.abs(cos);
        double absSin = Math.abs(sin);
        double extentX = widthRadius * absCos + lengthRadius * absSin;
        double extentZ = widthRadius * absSin + lengthRadius * absCos;
        double blockRadius = 0.5 * (absCos + absSin);
        int maxX = (int) Math.ceil(centerX + extentX);
        int maxZ = (int) Math.ceil(centerZ + extentZ);
        for (int blockX = (int) Math.floor(centerX - extentX); blockX < maxX; blockX++) {
            for (int blockZ = (int) Math.floor(centerZ - extentZ); blockZ < maxZ; blockZ++) {
                double dx = blockX + 0.5 - centerX;
                double dz = blockZ + 0.5 - centerZ;
                if (Math.abs(dx * cos - dz * sin) < widthRadius + blockRadius
                        && Math.abs(dx * sin + dz * cos) < lengthRadius + blockRadius
                        && check.test(blockX, blockZ)) {
                    return true;
                }
            }
        }
        return false;
    }

    @FunctionalInterface
    interface ColumnCheck {
        boolean test(int x, int z);
    }

    boolean isOnBoard(Vector3d position, Vector3d entityPosition, double entityBottom) {
        double dx = entityPosition.x - position.x;
        double dz = entityPosition.z - position.z;
        return entityPosition.y + entityBottom >= position.y + bottom - 0.01
                && Math.abs(dx * cos - dz * sin - x) <= halfWidth
                && Math.abs(dx * sin + dz * cos - z) <= halfLength;
    }

    double contactDepth(Vector3d position, BoatHull other, Vector3d otherPosition, Vector3d delta,
                        Vector3d velocity, Vector3d normal) {
        if (position.y + top <= otherPosition.y + other.bottom
                || otherPosition.y + other.top <= position.y + bottom) {
            return Double.NEGATIVE_INFINITY;
        }
        // The shallowest overlap identifies the face in contact, even when the centres are far offset.
        double minDepth = Double.POSITIVE_INFINITY;
        double bestSpeed = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < 4; i++) {
            var axes = i < 2 ? this : other;
            boolean lateral = i % 2 == 0;
            double ax = lateral ? axes.cos : axes.sin;
            double az = lateral ? -axes.sin : axes.cos;
            double projection = delta.x * ax + delta.z * az;
            double depth = radius(ax, az) + other.radius(ax, az) - Math.abs(projection);
            double sign = projection < 0 ? -1 : 1;
            double speed = velocity == null ? 0 : sign * (velocity.x * ax + velocity.z * az);
            if (depth < minDepth - 1e-9 || (Math.abs(depth - minDepth) <= 1e-9 && speed > bestSpeed)) {
                bestSpeed = speed;
                if (normal != null) {
                    normal.set(sign * ax, 0, sign * az);
                }
            }
            minDepth = Math.min(minDepth, depth);
        }
        return minDepth;
    }

    private double radius(double ax, double az) {
        return halfWidth * Math.abs(ax * cos - az * sin) + halfLength * Math.abs(ax * sin + az * cos);
    }
}
