package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.interactions.SpawnBoatInteraction;
import com.hypixel.hytale.component.ComponentAccessor;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.server.core.modules.collision.CollisionModule;
import com.hypixel.hytale.server.core.modules.collision.CollisionResult;
import com.hypixel.hytale.server.core.modules.entity.component.BoundingBox;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.joml.Vector3d;

import javax.annotation.Nullable;

record BoatHull(double x, double z, double halfWidth, double halfLength,
                    double bottom, double top, double cos, double sin) {
    static final double ICE_CONTACT_TOLERANCE = 0.01;
    static final double FLUID_CONTACT_DEPTH = 0.09;
    private static final double NAVIGATION_INSET = 0.3;
    // Boat.blockymodel: the flat Base is 35 x 61 model units, stretched by 1.02 on X,
    // centred at Z=1.75. At scale 2, 32 units span a block. Normalize to the model hitbox.
    private static final double BASE_WIDTH_RATIO = (35 * 1.02 / 32) / 1.8;
    // Models/Vehicles/Boat.json at scale 2 spans [-1.08, 2.0] along Z.
    private static final double BASE_STERN_FRACTION = ((1.75 - 61 / 2.0) / 32 + 1.08) / 3.08;
    private static final double BASE_FRONT_FRACTION = ((1.75 + 61 / 2.0) / 32 + 1.08) / 3.08;
    private static final double SUPPORT_PROBE_DEPTH = 0.06;

    static Support supportBelow(ComponentAccessor<EntityStore> accessor, Vector3d position, Box bounds, float yaw) {
        return supportBelow(accessor, position, SpawnBoatInteraction.getHullCollisionBoxes(bounds, yaw));
    }

    static Support supportBelow(ComponentAccessor<EntityStore> accessor, Vector3d position, Box[] boxes) {
        var probe = SupportProbe.prepare(position);
        var surface = Support.NONE;
        for (var box : boxes) {
            CollisionModule.findCollisions(box, probe.start, probe.down, false, probe.result, accessor);
            var support = probe.result.getFirstBlockCollision();
            if (support != null && support.blockType != null) {
                surface = surface.withBlock(support.blockType.getGroup());
                if (surface == Support.ICE) return surface;
            }
        }
        return surface;
    }

    // Borrowed only for the synchronous hull checks on the current world thread.
    static final class SupportProbe {
        private static final ThreadLocal<SupportProbe> LOCAL = ThreadLocal.withInitial(SupportProbe::new);
        final Vector3d start = new Vector3d();
        final Vector3d down = new Vector3d();
        final CollisionResult result = new CollisionResult();

        private SupportProbe() {}

        static SupportProbe prepare(Vector3d position) {
            var probe = LOCAL.get();
            // Account for rounding of the resting position sent by the client.
            probe.start.set(position).add(0, ICE_CONTACT_TOLERANCE, 0);
            probe.down.set(0, -SUPPORT_PROBE_DEPTH, 0);
            probe.result.reset();
            // Hytale clears the extra filter after a sweep. Restore it for each new probe.
            var config = probe.result.getConfig();
            config.setCollideWithDamageBlocks(false);
            config.extraBlockCollisionFilter = c -> SpawnBoatInteraction.isHardBlock(c.blockType);
            return probe;
        }
    }

    enum Support {
        NONE, ICE, MUD, SNOW, SOLID;

        // Mixed contacts favour ice, then solid ground, mud and finally snow.
        Support withBlock(String group) {
            if (this == ICE || "Ice".equals(group)) return ICE;
            if (this == SOLID) return SOLID;
            if ("Snow".equals(group)) return this == MUD ? MUD : SNOW;
            return "Mud".equals(group) ? MUD : SOLID;
        }

        boolean isBank() {
            return this == SOLID || this == SNOW;
        }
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

    boolean touchesWater(BoatFluidReader fluids, Vector3d position, boolean assumeWaterInUnloadedSections) {
        return touchesWater(position, (x, z, minY, maxY, keel) ->
                waterInColumn(fluids, x, z, minY, maxY, keel, assumeWaterInUnloadedSections));
    }

    boolean centerTouchesWater(BoatFluidReader fluids, Vector3d position) {
        return centerTouchesWater(position, (x, z, minY, maxY, keel) ->
                waterInColumn(fluids, x, z, minY, maxY, keel, true));
    }

    boolean centerTouchesWater(Vector3d position, WaterColumn water) {
        return probe(position, waterContact(position, water), x, z, null);
    }

    enum WetEnd { NONE, STERN, STERN_EDGE, BOW, BOW_SIDE_WATER }

    WetEnd wetEnd(BoatFluidReader fluids, Vector3d position) {
        return wetEnd(position, (x, z, minY, maxY, keel) ->
                waterInColumn(fluids, x, z, minY, maxY, keel, true),
                (x, z, minY, maxY, keel) -> fluidInColumn(fluids, x, z, minY, maxY, keel, false)
                        .usesWaterHandling());
    }

    WetEnd wetEnd(Vector3d position, WaterColumn water) {
        return wetEnd(position, water, water);
    }

    WetEnd wetEnd(Vector3d position, WaterColumn fluid, WaterColumn waterOnly) {
        var contact = waterContact(position, fluid);
        // Approximate rowing contact at the back and front of the flat base, excluding the pointed bow.
        if (wetCrossSection(position, contact, false, null)) return WetEnd.STERN;
        if (wetCrossSection(position, contact, true, null)) return WetEnd.BOW;
        // A lateral water contact can allow rowing along a bank even with a dry centre.
        var water = waterContact(position, waterOnly);
        double width = halfWidth * BASE_WIDTH_RATIO;
        double bow = sectionZ(true);
        if (probe(position, water, x - width, bow, null) || probe(position, water, x + width, bow, null)) {
            return WetEnd.BOW_SIDE_WATER;
        }
        return continuousSternEdge(position, contact, x - width) || continuousSternEdge(position, contact, x + width)
                ? WetEnd.STERN_EDGE : WetEnd.NONE;
    }

    private boolean continuousSternEdge(Vector3d position, ColumnCheck contact, double lateral) {
        double stern = sectionZ(false);
        int sx = (int) Math.floor(worldX(position, lateral, stern));
        int sz = (int) Math.floor(worldZ(position, lateral, stern));
        // Require a shared block edge. A diagonal contact or a separate pool does not count.
        return contact.test(sx, sz) && anyColumn(position, (cx, cz) ->
                Math.abs(cx - sx) + Math.abs(cz - sz) == 1 && contact.test(cx, cz), NAVIGATION_INSET);
    }

    double baseWidth() {
        return 2 * halfWidth * BASE_WIDTH_RATIO;
    }

    private double sectionZ(boolean front) {
        return z - halfLength + 2 * halfLength * (front ? BASE_FRONT_FRACTION : BASE_STERN_FRACTION);
    }

    private boolean wetCrossSection(Vector3d position, ColumnCheck contact, boolean front, SampleSink sink) {
        double localZ = sectionZ(front);
        double width = halfWidth * BASE_WIDTH_RATIO;
        // Only the middle stern probe is sufficient by itself.
        boolean matches = true;
        for (int side = -1; side <= 1; side++) {
            if (!front && side != 0 && sink == null) continue;
            boolean wet = probe(position, contact, x + side * width, localZ, sink);
            if (front || side == 0) matches &= wet;
            if (sink == null && !matches) break;
        }
        return matches;
    }

    private boolean probe(Vector3d position, ColumnCheck contact, double localX, double localZ, SampleSink sink) {
        double px = worldX(position, localX, localZ);
        double pz = worldZ(position, localX, localZ);
        boolean wet = contact.test((int) Math.floor(px), (int) Math.floor(pz));
        if (sink != null) sink.mark(px, pz, wet, false);
        return wet;
    }

    interface SampleSink {
        void mark(double x, double z, boolean wet, boolean column);
    }

    void debugSamples(BoatFluidReader fluids, Vector3d position, boolean enhanced, SampleSink sink) {
        debugSamples(position, (x, z, minY, maxY, keel) ->
                waterInColumn(fluids, x, z, minY, maxY, keel, true), enhanced, sink);
    }

    void debugSamples(Vector3d position, WaterColumn water, boolean enhanced, SampleSink sink) {
        var contact = waterContact(position, water);
        probe(position, contact, x, z, sink);
        if (!enhanced) {
            wetCrossSection(position, contact, false, sink);
            wetCrossSection(position, contact, true, sink);
        }
        anyColumn(position, (cx, cz) -> {
            sink.mark(cx + 0.5, cz + 0.5, contact.test(cx, cz), true);
            return false;
        }, NAVIGATION_INSET);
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

    private static boolean waterInColumn(BoatFluidReader fluids, int x, int z, int minY, int maxY, double keel,
                                         boolean assumeWaterInUnloadedSections) {
        return fluidInColumn(fluids, x, z, minY, maxY, keel, assumeWaterInUnloadedSections)
                != BoatWaterSurface.Fluid.NONE;
    }

    private static BoatWaterSurface.Fluid fluidInColumn(BoatFluidReader fluids, int x, int z, int minY, int maxY,
                                                        double keel, boolean assumeWaterInUnloadedSections) {
        for (int y = minY; y < maxY; y++) {
            var type = fluids.contactAt(x, y, z, keel, assumeWaterInUnloadedSections);
            if (type != BoatWaterSurface.Fluid.NONE) {
                return type;
            }
        }
        return BoatWaterSurface.Fluid.NONE;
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
