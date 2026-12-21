package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.builtin.mounts.vehicle.BoatComponent;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.spatial.SpatialResource;
import com.hypixel.hytale.server.core.modules.collision.CollisionModule;
import com.hypixel.hytale.server.core.modules.entity.component.BoundingBox;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import org.immersiveboats.settings.BoatPhysicsSettings;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

final class BoatImpacts {
    private static final double CONTACT_STEP = 0.10;
    private static final double CONTACT_MARGIN = 0.22;
    static final double MIN_CLOSING_SPEED = 0.25;
    private static final double IMPACT_TRANSFER = 0.55;
    private static final double BOAT_IMPACT_TRANSFER = 0.80;

    private Positions neighbors = new Positions();
    private Positions nextNeighbors = new Positions();

    // Each tick buffer owns its vectors. Only the map associates a slot with an entity.
    static final class Positions {
        private final Map<Ref<EntityStore>, Vector3d> byEntity = new HashMap<>();
        private final ArrayList<Vector3d> slots = new ArrayList<>();
        private int used;

        Vector3d record(Ref<EntityStore> entity, Vector3d position) {
            if (used == slots.size()) slots.add(new Vector3d());
            var point = slots.get(used++).set(position);
            byEntity.put(entity, point);
            return point;
        }

        Vector3d get(Ref<EntityStore> entity) {
            return byEntity.get(entity);
        }

        void clear() {
            byEntity.clear();
            used = 0;
        }

        void copyFrom(Positions source) {
            source.byEntity.forEach(this::record);
        }
    }

    // Scratch data belongs to this boat only and is never part of its position history.
    private ImpactSolver solver;

    void clearHistory() {
        neighbors.clear();
        nextNeighbors.clear();
    }

    void copyHistoryFrom(BoatImpacts source) {
        neighbors.copyFrom(source.neighbors);
    }

    Vector3d receiveImpact(CommandBuffer<EntityStore> commands, Ref<EntityStore> boat,
                                          BoatHull hull, Vector3d previousPosition, Vector3d position, Vector3d velocity, double dt,
                                          BoatPhysicsSettings.State settings) {
        var refs = SpatialResource.<EntityStore>getThreadLocalReferenceList();
        commands.getResource(CollisionModule.get().getTangibleEntitySpatialResourceType())
                .getSpatialStructure().collect(position, 6, refs);
        var previous = neighbors;
        var current = nextNeighbors;
        current.clear();
        var strongest = new Vector3d();
        var npcType = settings.npc().collisions() ? null : NPCComponent.getComponentType();
        for (int i = 0, size = refs.size(); i < size; i++) {
            var other = refs.get(i);
            if (!other.isValid() || other.equals(boat)
                    || (npcType != null && commands.getComponent(other, npcType) != null)) {
                continue;
            }
            boolean otherBoat = commands.getComponent(other, BoatComponent.getComponentType()) != null;
            if (otherBoat ? !settings.boatCollisions() : !settings.entityPushing()) {
                continue;
            }
            var mounted = commands.getComponent(other, MountedComponent.getComponentType());
            var transform = commands.getComponent(other, TransformComponent.getComponentType());
            var bounds = commands.getComponent(other, BoundingBox.getComponentType());
            if ((mounted != null && !mounted.isBlockMount()) || transform == null || bounds == null) {
                continue;
            }
            var point = current.record(other, transform.getPosition());
            var before = previous.get(other);
            if (before == null) {
                continue;
            }
            // Keep every position in the history, even when no contact sweep is needed.
            var entityBox = otherBoat ? null : bounds.getBoundingBox();
            if (!otherBoat && isDeckMovement(hull, previousPosition, position, before, point, entityBox.min.y)) {
                continue;
            }
            if (solver == null) {
                solver = new ImpactSolver();
            }
            if (!solver.prepare(before, point, dt)) {
                continue;
            }
            var source = otherBoat
                    ? BoatHull.forBoat(BoatHull.bounds(commands.getComponent(other, ModelComponent.getComponentType()),
                            bounds), transform.getRotation().yaw())
                    : BoatHull.of(entityBox, 0);
            var impulse = solver.preparedImpact(source, before, point, hull, position, velocity, otherBoat);
            if (impulse.lengthSquared() > strongest.lengthSquared()) {
                strongest.set(impulse);
            }
        }
        neighbors = current;
        nextNeighbors = previous;
        double limit = Math.max(BoatInertiaSystem.MAX_SPEED, velocity.length());
        velocity.add(strongest);
        if (velocity.lengthSquared() > limit * limit) {
            velocity.normalize(limit);
        }
        return strongest;
    }

    static boolean isDeckMovement(BoatHull hull, Vector3d previousPosition, Vector3d position,
                                  Vector3d before, Vector3d after, double sourceBottom) {
        // Riders stepping off or walking on the deck should not push the boat.
        return hull.isOnBoard(position, after, sourceBottom)
                || hull.isOnBoard(previousPosition, before, sourceBottom);
    }

    static final class ImpactSolver {
        private final Vector3d velocity = new Vector3d();
        private final Vector3d travel = new Vector3d();
        private final Vector3d sample = new Vector3d();
        private final Vector3d normal = new Vector3d();
        private final Vector3d delta = new Vector3d();
        private final Vector3d impulse = new Vector3d();

        // The caller copies the strongest impulse before processing the next candidate.
        Vector3d impact(BoatHull source, Vector3d before, Vector3d after, BoatHull target, Vector3d targetPosition,
                           Vector3d targetVelocity, double dt, boolean boat) {
            if (!prepare(before, after, dt)) {
                return impulse;
            }
            return preparedImpact(source, before, after, target, targetPosition, targetVelocity, boat);
        }

        boolean prepare(Vector3d before, Vector3d after, double dt) {
            impulse.zero();
            BoatInertiaSystem.sampleVelocity(before, after, dt, velocity);
            return velocity.lengthSquared() >= MIN_CLOSING_SPEED * MIN_CLOSING_SPEED;
        }

        private Vector3d preparedImpact(BoatHull source, Vector3d before, Vector3d after, BoatHull target,
                                        Vector3d targetPosition, Vector3d targetVelocity, boolean boat) {
            after.sub(before, travel);
            int steps = (int) Math.ceil(Math.hypot(travel.x, travel.z) / CONTACT_STEP);
            double targetX = target.worldX(targetPosition, target.x(), target.z());
            double targetZ = target.worldZ(targetPosition, target.x(), target.z());
            for (int step = 1; step <= steps; step++) {
                before.fma((double) step / steps, travel, sample);
                delta.set(targetX - source.worldX(sample, source.x(), source.z()), 0,
                        targetZ - source.worldZ(sample, source.x(), source.z()));
                if (source.contactDepth(sample, target, targetPosition, delta, velocity, normal) < -CONTACT_MARGIN) {
                    continue;
                }
                double closingSpeed = velocity.dot(normal) - targetVelocity.dot(normal);
                if (closingSpeed > MIN_CLOSING_SPEED) {
                    impulse.set(normal).mul(closingSpeed * (boat ? BOAT_IMPACT_TRANSFER : IMPACT_TRANSFER));
                    return impulse;
                }
            }
            return impulse;
        }
    }
}
