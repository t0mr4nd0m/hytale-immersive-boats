package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.interactions.SpawnBoatInteraction;
import com.hypixel.hytale.builtin.mounts.vehicle.BoatConstants;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.server.core.modules.collision.BlockCollisionData;
import com.hypixel.hytale.server.core.modules.collision.CollisionConfig;
import com.hypixel.hytale.server.core.modules.collision.CollisionModule;
import com.hypixel.hytale.server.core.modules.collision.CollisionResult;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import javax.annotation.Nullable;

final class BoatTrajectory {
    static final double STOP_SPEED = 0.12;
    static final double SHORE_COAST_SPEED = 1.5;
    private static final double MAX_SURFACE_STEP = BoatConstants.DRAFT + BoatConstants.SURFACE_PROBE_DEPTH;
    private static final double SURFACE_STEP_TIME = 0.10;

    private BoatTrajectory() {}

    @Nullable
    static SurfaceStep planSurfaceStep(CommandBuffer<EntityStore> commands, Vector3d position, BoatCollisionBoxes collisionBoxes,
                                       Vector3d velocity, int throttle, boolean iceEnabled, boolean serverFluid) {
        var travel = velocity.mul(SURFACE_STEP_TIME, new Vector3d());
        boolean hasMomentum = velocity.lengthSquared() >= STOP_SPEED * STOP_SPEED;
        if ((iceEnabled || serverFluid) && throttle != 0 && !hasMomentum) {
            travel.set(-Math.sin(collisionBoxes.yaw) * throttle * 0.1, 0, -Math.cos(collisionBoxes.yaw) * throttle * 0.1);
        }
        if (travel.lengthSquared() < 1e-6) {
            return null;
        }
        var boxes = collisionBoxes.full();
        var result = surfaceStepCollisions();
        BoatHull.Support targetSupport = BoatHull.Support.NONE;
        double contact = Double.POSITIVE_INFINITY;
        double blockTop = Double.NEGATIVE_INFINITY;
        for (var box : boxes) {
            CollisionModule.findCollisions(box, position, travel, true, result, commands);
            var hit = result.getFirstBlockCollision();
            if (hit != null && hit.blockType != null && hit.collisionStart < contact) {
                targetSupport = BoatHull.Support.NONE.withBlock(hit.blockType.getGroup());
                contact = hit.collisionStart;
                blockTop = hit.y + 1.0;
            }
        }
        if (!canStepOnto(targetSupport, false, iceEnabled, hasMomentum || (serverFluid && throttle > 0), throttle)) {
            return null;
        }
        double rise = blockTop - (position.y + collisionBoxes.hull.bottom());
        if (rise <= 0 || rise > MAX_SURFACE_STEP) {
            return null;
        }
        double distance = travel.length();
        double lipFraction = Math.min(1, Math.max(0, contact) + BoatHull.ICE_CONTACT_TOLERANCE / distance);
        double distanceLimit = targetSupport.isBank() ? SHORE_COAST_SPEED * SURFACE_STEP_TIME : distance;
        if (lipFraction * distance > distanceLimit) {
            return null;
        }
        var lift = new Vector3d(0, rise + BoatHull.ICE_CONTACT_TOLERANCE, 0);
        var lifted = position.add(lift, new Vector3d());
        if (isLiftBlocked(commands, boxes, position, lift, result)) {
            return null;
        }
        double forwardFraction = surfaceStepTravelFraction(commands, boxes, lifted, travel, result);
        var lip = lifted.fma(lipFraction, travel, new Vector3d());
        if (forwardFraction < lipFraction || BoatHull.supportBelow(commands, lip, boxes) != targetSupport) {
            return null;
        }
        var destination = lifted.fma(Math.min(forwardFraction, distanceLimit / distance), travel, new Vector3d());
        return new SurfaceStep(new Vector3d(position),
                BoatHull.supportBelow(commands, destination, boxes) == targetSupport ? destination : lip,
                SURFACE_STEP_TIME, targetSupport);
    }

    static boolean canStepOnto(BoatHull.Support support, boolean piloted, boolean iceEnabled,
                               boolean hasMomentum, int throttle) {
        return switch (support) {
            case ICE -> !piloted && iceEnabled;
            case SOLID, SNOW -> !piloted && hasMomentum && throttle >= 0;
            default -> false;
        };
    }

    static StepMotion stepMotion(SurfaceStep step, Vector3d position, double dt) {
        double fraction = surfaceStepFraction(dt, step.remaining());
        var destination = step.destination();
        var lift = new Vector3d(0, Math.max(0, destination.y() - position.y) * fraction, 0);
        double dx = destination.x() - position.x;
        double dz = destination.z() - position.z;
        // The native controller can carry the hull past the planned landing point before the handoff applies.
        boolean hasForwardTravel = dx * (destination.x() - step.start().x())
                + dz * (destination.z() - step.start().z()) > 0;
        var travel = hasForwardTravel ? new Vector3d(dx, 0, dz).mul(fraction) : new Vector3d();
        var remaining = fraction == 1 || (!hasForwardTravel && lift.y == 0) ? null
                : new SurfaceStep(step.start(), destination, step.remaining() - dt, step.support());
        return new StepMotion(lift, travel, remaining);
    }

    static boolean isLiftBlocked(CommandBuffer<EntityStore> commands, Box[] boxes, Vector3d position,
                                 Vector3d lift, CollisionResult result) {
        for (var box : boxes) {
            CollisionModule.findCollisions(box, position, lift, true, result, commands);
            if (result.getFirstBlockCollision() != null) {
                return true;
            }
        }
        return false;
    }

    static double surfaceStepTravelFraction(CommandBuffer<EntityStore> commands, Box[] boxes, Vector3d position,
                                            Vector3d travel, CollisionResult result) {
        double allowed = 1;
        for (var box : boxes) {
            CollisionModule.findCollisions(box, position, travel, true, result, commands);
            var hit = result.getFirstBlockCollision();
            if (hit != null) {
                allowed = Math.clamp(hit.collisionStart - 0.001, 0, allowed);
            }
        }
        return allowed;
    }

    private static double surfaceStepFraction(double dt, double remaining) {
        return Math.min(1, dt / remaining);
    }

    static CollisionResult surfaceStepCollisions() {
        var result = new CollisionResult();
        result.getConfig().setCollideWithDamageBlocks(false);
        result.getConfig().extraBlockCollisionFilter = config -> SpawnBoatInteraction.isHardBlock(config.blockType);
        return result;
    }

    record SurfaceStep(Vector3dc start, Vector3dc destination, double remaining, BoatHull.Support support) {}

    record StepMotion(Vector3d lift, Vector3d travel, @Nullable SurfaceStep remaining) {}

    enum StepStatus { COMPLETED, BLOCKED, IN_PROGRESS }

    record StepResult(StepStatus status, @Nullable SurfaceStep remaining) {}

    static StepResult stepResult(StepMotion motion, double allowed, boolean interrupted, boolean landed) {
        if (interrupted || (motion.remaining() == null && allowed < 1 && !landed)) {
            return new StepResult(StepStatus.BLOCKED, null);
        }
        return motion.remaining() == null ? new StepResult(StepStatus.COMPLETED, null)
                : new StepResult(StepStatus.IN_PROGRESS, motion.remaining());
    }

    @FunctionalInterface
    interface Storage {
        boolean loaded(int x, int y, int z);
    }

    // Check the swept bounds of each hull box. A face resting on a section edge
    // does not occupy the adjacent section until it crosses that edge.
    static boolean pathLoaded(Storage storage, Box[] boxes, Vector3d position, Vector3d travel) {
        double lowX = position.x + Math.min(0, travel.x);
        double lowY = position.y + Math.min(0, travel.y);
        double lowZ = position.z + Math.min(0, travel.z);
        double highX = position.x + Math.max(0, travel.x);
        double highY = position.y + Math.max(0, travel.y);
        double highZ = position.z + Math.max(0, travel.z);
        // Adjacent hull boxes usually occupy the same section. Only reuse a successful
        // lookup within this sweep, so a later movement always checks storage again.
        boolean checked = false;
        int lastX = 0, lastY = 0, lastZ = 0;
        for (var box : boxes) {
            int minX = ChunkUtil.chunkCoordinate(lowX + box.min.x);
            int minY = ChunkUtil.chunkCoordinate(lowY + box.min.y);
            int minZ = ChunkUtil.chunkCoordinate(lowZ + box.min.z);
            int maxX = ChunkUtil.chunkCoordinate(Math.nextDown(highX + box.max.x));
            int maxY = ChunkUtil.chunkCoordinate(Math.nextDown(highY + box.max.y));
            int maxZ = ChunkUtil.chunkCoordinate(Math.nextDown(highZ + box.max.z));
            for (int x = minX; x <= maxX; x++) {
                for (int y = minY; y <= maxY; y++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        if (checked && x == lastX && y == lastY && z == lastZ) {
                            continue;
                        }
                        if (!storage.loaded(ChunkUtil.minBlock(x), ChunkUtil.minBlock(y), ChunkUtil.minBlock(z))) {
                            return false;
                        }
                        checked = true;
                        lastX = x;
                        lastY = y;
                        lastZ = z;
                    }
                }
            }
        }
        return true;
    }

    @Nullable
    static DriftPath driftPath(CommandBuffer<EntityStore> commands, Storage storage, Vector3d position, BoatCollisionBoxes collisionBoxes,
                               Vector3d velocity, double dt, boolean clearSupportOverlap) {
        // IdlePhysics owns vertical motion and clears the vanilla horizontal velocity each tick.
        var travel = velocity.mul(Math.min(dt, 0.25), new Vector3d());
        if (!pathLoaded(storage, collisionBoxes.full(), position, travel)) {
            return null;
        }
        var result = collisionBoxes.beginDrift(clearSupportOverlap);
        boolean slid = false;
        DriftHit firstHit = null;
        var boxes = collisionBoxes.boxes(clearSupportOverlap);
        for (var box : boxes) {
            CollisionModule.findCollisions(box, position, travel, true, result, commands);
            slid |= result.isSliding;
            firstHit = DriftHit.nearest(firstHit, result.getFirstBlockCollision(), box);
        }
        collisionBoxes.finishDrift(result, firstHit != null || slid);
        double fraction = firstHit == null ? 1 : Math.clamp(firstHit.start - 0.001, 0, 1);
        double npcTravelLimit = firstHit == null ? 1 : firstHit.start;
        return new DriftPath(boxes, travel, fraction, npcTravelLimit, firstHit);
    }

    // findCollisions resets the result and recycles its block data, including the normal.
    record DriftHit(double start, int x, int y, int z, double nx, double nz, BoatHull.Support support, Box box) {
        @Nullable
        static DriftHit nearest(@Nullable DriftHit current, @Nullable BlockCollisionData hit, Box box) {
            if (hit != null && (current == null || hit.collisionStart < current.start)) {
                var support = hit.blockType == null ? BoatHull.Support.NONE
                        : BoatHull.Support.NONE.withBlock(hit.blockType.getGroup());
                return new DriftHit(hit.collisionStart, hit.x, hit.y, hit.z, hit.collisionNormal.x,
                        hit.collisionNormal.z, support, box);
            }
            return current;
        }
    }

    record DriftPath(Box[] boxes, Vector3d travel, double fraction, double npcTravelLimit, @Nullable DriftHit firstHit) {
        @Nullable
        BlockContact contactAt(Vector3d position) {
            if (firstHit == null || firstHit.support == BoatHull.Support.NONE) {
                return null;
            }
            var box = firstHit.box;
            double x = firstHit.nx == 0 ? Math.clamp(firstHit.x + 0.5 - position.x, box.min.x, box.max.x)
                    : firstHit.nx > 0 ? box.min.x : box.max.x;
            double z = firstHit.nz == 0 ? Math.clamp(firstHit.z + 0.5 - position.z, box.min.z, box.max.z)
                    : firstHit.nz > 0 ? box.min.z : box.max.z;
            return new BlockContact(firstHit.nx, firstHit.nz, x, z);
        }
    }

    record BlockContact(double nx, double nz, double x, double z) {}

    static boolean canTurn(CommandBuffer<EntityStore> commands, Vector3d position, BoatCollisionBoxes collisionBoxes) {
        var world = commands.getExternalData().getWorld();
        var result = new CollisionResult();
        for (var box : collisionBoxes.boxes(true)) {
            if (CollisionModule.get().validatePosition(world, box, position, CollisionConfig.MATERIAL_SOLID, null,
                    (_, _, _, config) -> SpawnBoatInteraction.isHardBlock(config.blockType), result)
                    == CollisionModule.VALIDATE_INVALID) {
                return false;
            }
        }
        return true;
    }
}
