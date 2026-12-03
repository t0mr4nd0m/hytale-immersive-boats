package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.MountSystems;
import com.hypixel.hytale.builtin.mounts.MountedByComponent;
import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.builtin.mounts.interactions.SpawnBoatInteraction;
import com.hypixel.hytale.builtin.mounts.vehicle.BoatComponent;
import com.hypixel.hytale.builtin.mounts.vehicle.BoatSystems;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.dependency.Dependency;
import com.hypixel.hytale.component.dependency.Order;
import com.hypixel.hytale.component.dependency.SystemDependency;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.spatial.SpatialResource;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.server.core.modules.collision.CollisionModule;
import com.hypixel.hytale.server.core.modules.collision.CollisionResult;
import com.hypixel.hytale.server.core.modules.collision.TangiableEntitySpatialSystem;
import com.hypixel.hytale.server.core.modules.entity.component.BoundingBox;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.immersiveboats.settings.BoatPhysicsSettings;
import org.joml.Vector3d;

import javax.annotation.Nonnull;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public final class BoatInertiaSystem extends EntityTickingSystem<EntityStore> {
    private static final double WATER_DRAG = 0.85;
    private static final double STOP_SPEED = 0.12;
    private static final double MAX_SPEED = 12.0;
    private static final double MAX_SAMPLE_DISTANCE = 1.5;
    private static final double CONTACT_STEP = 0.10;
    private static final double CONTACT_MARGIN = 0.22;
    private static final double MIN_CLOSING_SPEED = 0.25;
    private static final double IMPACT_TRANSFER = 0.55;
    private static final double BOAT_IMPACT_TRANSFER = 0.80;
    private static final double IMPACT_SPLASH_INTERVAL = 0.10;

    private final ComponentType<EntityStore, Inertia> inertia;
    private final BoatPhysicsSettings physics;
    private final BoatWakeSystem wake;
    private final Query<EntityStore> query = Query.and(BoatComponent.getComponentType(),
            TransformComponent.getComponentType(), BoundingBox.getComponentType());
    private final Set<Dependency<EntityStore>> dependencies = Set.of(
            new SystemDependency<>(Order.AFTER, MountSystems.HandleMountInput.class),
            new SystemDependency<>(Order.AFTER, BoatSystems.IdlePhysics.class),
            new SystemDependency<>(Order.AFTER, TangiableEntitySpatialSystem.class),
            new SystemDependency<>(Order.BEFORE, BoatWakeSystem.class));

    public BoatInertiaSystem(ComponentType<EntityStore, Inertia> inertia, BoatPhysicsSettings physics,
                             BoatWakeSystem wake) {
        this.inertia = inertia;
        this.physics = physics;
        this.wake = wake;
    }

    @Override
    public Query<EntityStore> getQuery() {
        return query;
    }

    @Override
    @Nonnull
    public Set<Dependency<EntityStore>> getDependencies() {
        return dependencies;
    }

    @Override
    public void tick(float dt, int index, @Nonnull ArchetypeChunk<EntityStore> chunk,
                     @Nonnull Store<EntityStore> store, @Nonnull CommandBuffer<EntityStore> commands) {
        if (dt <= 0) {
            return;
        }
        var boat = chunk.getReferenceTo(index);
        var settings = physics.state();
        var state = chunk.getComponent(index, inertia);
        if (!settings.enabled()) {
            if (state != null) {
                commands.removeComponent(boat, inertia);
            }
            return;
        }
        var transform = chunk.getComponent(index, TransformComponent.getComponentType());
        assert transform != null;
        var position = transform.getPosition();
        var riders = chunk.getComponent(index, MountedByComponent.getComponentType());
        var driver = riders == null ? null : riders.getPassengerInSeat(MountedComponent.DRIVER_SEAT_INDEX, commands);
        boolean piloted = driver != null && driver.isValid();
        if (state == null || state.settings != settings) {
            var fresh = new Inertia();
            fresh.settings = settings;
            fresh.previous.set(position);
            fresh.piloted = piloted;
            if (state == null) {
                commands.addComponent(boat, inertia, fresh);
            } else {
                commands.replaceComponent(boat, inertia, fresh);
            }
            return;
        }

        state.splashCooldown = Math.max(0, state.splashCooldown - dt);
        if (piloted) {
            if (state.piloted) {
                sampleVelocity(state.previous, position, dt, state.velocity);
            } else {
                state.velocity.zero();
            }
            state.neighbors.clear();
        } else {
            if (position.distanceSquared(state.previous) > MAX_SAMPLE_DISTANCE * MAX_SAMPLE_DISTANCE) {
                state.velocity.zero();
                state.neighbors.clear();
            }
            var bounds = BoatHull.bounds(chunk.getComponent(index, ModelComponent.getComponentType()),
                    chunk.getComponent(index, BoundingBox.getComponentType()));
            float yaw = transform.getRotation().yaw();
            var hull = BoatHull.forBoat(bounds, yaw);
            var chunks = store.getExternalData().getWorld().getChunkStore();
            double centerX = hull.worldX(position, hull.x(), hull.z());
            double centerZ = hull.worldZ(position, hull.x(), hull.z());
            boolean afloat = !Double.isNaN(BoatWakeSystem.waterSurface(chunks, centerX,
                    position.y + hull.bottom(), centerZ));
            if (afloat) {
                if (riders == null || riders.getPassengers().stream().noneMatch(Ref::isValid)) {
                    var impulse = receiveImpact(commands, boat, state, hull, position, dt);
                    if (impulse.lengthSquared() > 0 && state.splashCooldown == 0) {
                        wake.emitImpact(chunks, commands, hull, position, impulse);
                        state.splashCooldown = IMPACT_SPLASH_INTERVAL;
                    }
                } else {
                    state.neighbors.clear();
                }
                drift(commands, state.velocity, position, bounds, yaw, dt);
            } else {
                state.velocity.zero();
                state.neighbors.clear();
            }
        }

        state.piloted = piloted;
        state.previous.set(position);
    }

    static void sampleVelocity(Vector3d before, Vector3d after, double dt, Vector3d out) {
        out.set(after.x - before.x, 0, after.z - before.z);
        double distance = out.length();
        if (distance > MAX_SAMPLE_DISTANCE || Math.abs(after.y - before.y) > 1) {
            out.zero();
            return;
        }
        out.mul(Math.min(1 / dt, MAX_SPEED / Math.max(distance, 1e-9)));
    }

    private static Vector3d receiveImpact(CommandBuffer<EntityStore> commands, Ref<EntityStore> boat, Inertia state,
                                          BoatHull hull, Vector3d position, double dt) {
        var refs = SpatialResource.<EntityStore>getThreadLocalReferenceList();
        commands.getResource(CollisionModule.get().getTangibleEntitySpatialResourceType())
                .getSpatialStructure().collect(position, 6, refs);
        var previous = state.neighbors;
        var current = state.nextNeighbors;
        current.clear();
        var strongest = new Vector3d();
        var impulse = new Vector3d();
        for (var other : refs) {
            if (!other.isValid() || other.equals(boat)) {
                continue;
            }
            var mounted = commands.getComponent(other, MountedComponent.getComponentType());
            var transform = commands.getComponent(other, TransformComponent.getComponentType());
            var bounds = commands.getComponent(other, BoundingBox.getComponentType());
            if ((mounted != null && !mounted.isBlockMount()) || transform == null || bounds == null) {
                continue;
            }
            var point = new Vector3d(transform.getPosition());
            current.put(other, point);
            var before = previous.get(other);
            if (before == null) {
                continue;
            }
            boolean otherBoat = commands.getComponent(other, BoatComponent.getComponentType()) != null;
            var source = otherBoat
                    ? BoatHull.forBoat(BoatHull.bounds(commands.getComponent(other, ModelComponent.getComponentType()),
                            bounds), transform.getRotation().yaw())
                    : BoatHull.of(bounds.getBoundingBox(), 0);
            // Riders stepping off or walking on the deck should not push the boat.
            if (!otherBoat && (hull.isOnBoard(position, point, source.bottom())
                    || hull.isOnBoard(state.previous, before, source.bottom()))) {
                continue;
            }
            impact(source, before, point, hull, position, state.velocity, dt, otherBoat, impulse);
            if (impulse.lengthSquared() > strongest.lengthSquared()) {
                strongest.set(impulse);
            }
        }
        state.neighbors = current;
        state.nextNeighbors = previous;
        state.velocity.add(strongest);
        if (state.velocity.lengthSquared() > MAX_SPEED * MAX_SPEED) {
            state.velocity.normalize(MAX_SPEED);
        }
        return strongest;
    }

    static void impact(BoatHull source, Vector3d before, Vector3d after, BoatHull target, Vector3d targetPosition,
                       Vector3d targetVelocity, double dt, boolean boat, Vector3d out) {
        out.zero();
        var velocity = new Vector3d();
        sampleVelocity(before, after, dt, velocity);
        if (velocity.lengthSquared() < MIN_CLOSING_SPEED * MIN_CLOSING_SPEED) {
            return;
        }
        var travel = after.sub(before, new Vector3d());
        int steps = (int) Math.ceil(Math.hypot(travel.x, travel.z) / CONTACT_STEP);
        var sample = new Vector3d();
        var normal = new Vector3d();
        var delta = new Vector3d();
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
                out.set(normal).mul(closingSpeed * (boat ? BOAT_IMPACT_TRANSFER : IMPACT_TRANSFER));
                return;
            }
        }
    }

    private static void drift(CommandBuffer<EntityStore> commands, Vector3d velocity, Vector3d position,
                              Box bounds, float yaw, double dt) {
        if (velocity.lengthSquared() < STOP_SPEED * STOP_SPEED) {
            velocity.zero();
            return;
        }
        // IdlePhysics owns vertical motion and clears the vanilla horizontal velocity each tick.
        var travel = velocity.mul(Math.min(dt, 0.25), new Vector3d());
        double fraction = 1;
        for (var box : SpawnBoatInteraction.getHullCollisionBoxes(bounds, yaw)) {
            var result = new CollisionResult();
            result.getConfig().setCollideWithDamageBlocks(false);
            CollisionModule.findCollisions(box, position, travel, true, result, commands);
            var collision = result.getFirstBlockCollision();
            if (collision != null) {
                fraction = Math.clamp(collision.collisionStart - 0.001, 0, fraction);
            }
        }
        position.fma(fraction, travel);
        if (fraction < 1) {
            velocity.zero();
        } else {
            velocity.mul(Math.exp(-WATER_DRAG * dt));
        }
    }

    public static final class Inertia implements Component<EntityStore> {
        private BoatPhysicsSettings.State settings;
        private final Vector3d previous = new Vector3d();
        private final Vector3d velocity = new Vector3d();
        private boolean piloted;
        private double splashCooldown;
        private Map<Ref<EntityStore>, Vector3d> neighbors = new HashMap<>();
        private Map<Ref<EntityStore>, Vector3d> nextNeighbors = new HashMap<>();

        @Override
        @SuppressWarnings("MethodDoesntCallSuperMethod")
        public Inertia clone() {
            var copy = new Inertia();
            copy.settings = settings;
            copy.previous.set(previous);
            copy.velocity.set(velocity);
            copy.piloted = piloted;
            copy.splashCooldown = splashCooldown;
            neighbors.forEach((entity, point) -> copy.neighbors.put(entity, new Vector3d(point)));
            return copy;
        }
    }
}
