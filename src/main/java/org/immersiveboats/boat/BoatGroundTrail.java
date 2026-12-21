package org.immersiveboats.boat;

import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.joml.Vector3d;

import javax.annotation.Nullable;

final class BoatGroundTrail {
    static final double TOLERANCE = 0.04;
    static final double SPACING = 0.15;
    private static final double ABOVE_GROUND = 0.015;

    private BoatGroundTrail() {}

    @FunctionalInterface
    interface Terrain {
        double trailSurface(double x, double keel, double z);
    }

    static double surface(int y, double keel, String group, String sound, String hitbox) {
        // Clay bricks and beams can share the Dirt group with natural soil.
        boolean soft = switch (group) {
            case "Grass", "Sand", "Snow", "Mud" -> true;
            case "Dirt" -> "Dirt".equals(sound) || "Grass".equals(sound);
            case null, default -> false;
        };
        if (!soft) return Double.NaN;
        double support = y + switch (hitbox) {
            case "Full" -> 1.0;
            case "Block_Seven_Eighth" -> 0.875;
            case "Block_Half" -> 0.5;
            case null, default -> Double.NaN;
        };
        if (Double.isNaN(support) || Math.abs(keel - support) > TOLERANCE) return Double.NaN;
        // Soil_Snow and Soil_Mud render as full cubes even though the keel sinks by 1/8 block.
        if ("Block_Seven_Eighth".equals(hitbox) && ("Snow".equals(group) || "Mud".equals(group))) {
            return y + 1.0;
        }
        return support;
    }

    static double advance(double remainder, double travel, double dy) {
        if (travel > BoatWakeSystem.MAX_TRAVEL || Math.abs(dy) > TOLERANCE) return 0;
        return remainder + travel;
    }

    static void emit(BoatWakeSystem wake, BoatFluidReader terrain, CommandBuffer<EntityStore> commands,
                     Box bounds, Vector3d position, double yaw, double turn, double dx, double dz,
                     double travel, double accumulated) {
        // Walk back from the latest position to keep spacing independent of speed and tick rate.
        double keel = position.y + bounds.min.y;
        for (double offset = accumulated % SPACING; offset < travel; offset += SPACING) {
            double fraction = offset / travel;
            double x = position.x - dx * fraction;
            double z = position.z - dz * fraction;
            if (Double.isNaN(terrain.trailSurface(x, keel, z))) continue;
            double angle = yaw - turn * fraction;
            var hull = BoatHull.forBoat(bounds, angle);
            var mark = imprint(terrain, hull, x, keel, z, dx, dz);
            if (mark != null) wake.spawnTrail(mark, (float) angle, (float) hull.baseWidth(), commands);
        }
    }

    @Nullable
    static Vector3d imprint(Terrain terrain, BoatHull hull, double x, double keel, double z, double dx, double dz) {
        // Start the fade as the trailing edge uncovers the track, including under the long bow in reverse.
        double forward = dx * hull.sin() + dz * hull.cos();
        double end = hull.z() - Math.copySign(hull.halfLength(), forward);
        x += hull.x() * hull.cos() + end * hull.sin();
        z += end * hull.cos() - hull.x() * hull.sin();
        double sideX = hull.baseWidth() * 0.33 * hull.cos();
        double sideZ = -hull.baseWidth() * 0.33 * hull.sin();
        double top = terrain.trailSurface(x, keel, z);
        if (Double.isNaN(top) || terrain.trailSurface(x + sideX, keel, z + sideZ) != top
                || terrain.trailSurface(x - sideX, keel, z - sideZ) != top) return null;
        return new Vector3d(x, top + ABOVE_GROUND, z);
    }
}
