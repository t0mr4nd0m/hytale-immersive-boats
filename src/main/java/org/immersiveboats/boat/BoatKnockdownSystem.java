package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.interactions.SpawnBoatInteraction;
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
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.server.core.asset.type.entityeffect.config.EntityEffect;
import com.hypixel.hytale.server.core.entity.effect.EffectControllerComponent;
import com.hypixel.hytale.server.core.modules.collision.CollisionModule;
import com.hypixel.hytale.server.core.modules.collision.CollisionResult;
import com.hypixel.hytale.server.core.modules.entity.component.BoundingBox;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.modules.entity.system.TransformSystems;
import com.hypixel.hytale.server.core.modules.physics.util.PhysicsConstants;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import com.hypixel.hytale.server.npc.systems.SteeringSystem;
import org.joml.Vector3d;

import javax.annotation.Nonnull;
import java.util.Map;
import java.util.Set;

public final class BoatKnockdownSystem extends EntityTickingSystem<EntityStore> {
    private static final float MAX_FLIGHT_TIME = 0.65f;
    private static final double FOOT_CLEARANCE = 0.035;
    private static final Set<Dependency<EntityStore>> DEPENDENCIES = Set.of(
            new SystemDependency<>(Order.AFTER, SteeringSystem.class),
            new SystemDependency<>(Order.BEFORE, TransformSystems.EntityTrackerUpdate.class));

    private final ComponentType<EntityStore, Pending> pending;

    public BoatKnockdownSystem(ComponentType<EntityStore, Pending> pending) {
        this.pending = pending;
    }

    @Override
    public Query<EntityStore> getQuery() {
        return pending;
    }

    @Nonnull
    @Override
    public Set<Dependency<EntityStore>> getDependencies() {
        return DEPENDENCIES;
    }

    @Override
    public void tick(float dt, int index, @Nonnull ArchetypeChunk<EntityStore> chunk,
                     @Nonnull Store<EntityStore> store, @Nonnull CommandBuffer<EntityStore> commands) {
        var target = chunk.getReferenceTo(index);
        var state = chunk.getComponent(index, pending);
        assert state != null;
        var npcType = NPCComponent.getComponentType();
        var npc = npcType == null ? null : chunk.getComponent(index, npcType);
        if (npc == null || chunk.getComponent(index, DeathComponent.getComponentType()) != null) {
            commands.removeComponent(target, pending);
            return;
        }
        var transform = chunk.getComponent(index, TransformComponent.getComponentType());
        var bounds = chunk.getComponent(index, BoundingBox.getComponentType());
        if (transform != null && bounds != null && state.velocity.lengthSquared() > 0) {
            if (state.position == null) {
                state.position = new Vector3d(transform.getPosition());
            }
            double step = Math.min(Math.min(dt, 0.05), MAX_FLIGHT_TIME - state.elapsed);
            state.elapsed += step;
            boolean landed = moveThroughImpact(commands, bounds.getBoundingBox(), state, step);
            transform.setPosition(state.position);
            if (!landed) {
                if (state.elapsed >= MAX_FLIGHT_TIME) {
                    // A real drop off a ledge must return to native NPC gravity before the stun.
                    commands.removeComponent(target, pending);
                }
                return;
            }
        }

        var controller = chunk.getComponent(index, EffectControllerComponent.getComponentType());
        var model = chunk.getComponent(index, ModelComponent.getComponentType());
        var animations = model == null ? Map.of() : model.getModel().getAnimationSetMap();
        String effectId = animations.containsKey("Laydown") ? "ImmersiveBoats_Knockdown"
                : animations.containsKey("Sleep") ? "ImmersiveBoats_KnockdownSleep" : "ImmersiveBoats_ImpactStun";
        var effect = EntityEffect.getAssetMap().getAsset(effectId);
        if (controller != null && effect != null) {
            controller.addEffect(target, effect, commands);
        }
        commands.removeComponent(target, pending);
    }

    private static boolean moveThroughImpact(CommandBuffer<EntityStore> commands, Box bounds, Pending state, double dt) {
        var result = new CollisionResult(false, false);
        result.getConfig().setCollideWithDamageBlocks(false);
        result.getConfig().extraBlockCollisionFilter = config -> SpawnBoatInteraction.isHardBlock(config.blockType);
        var position = state.position;
        var flightBounds = new Box(bounds.min.x, Math.min(bounds.min.y + FOOT_CLEARANCE, bounds.max.y),
                bounds.min.z, bounds.max.x, bounds.max.y, bounds.max.z);
        // Sweep from the last accepted position even if NPC steering already moved the live transform.
        double travelY = verticalTravel(state.velocity.y, dt);
        state.velocity.y -= PhysicsConstants.GRAVITY_ACCELERATION * dt;
        var travel = new Vector3d(0, travelY, 0);
        if (travelY < 0) {
            // Resolve horizontal travel first and test the floor under the full hitbox at the new location.
            moveHorizontally(commands, flightBounds, state, dt, result);
            result.getMovingBoxBoxCollision().setComputeOverlaps(true);
            double verticalFraction = availableTravel(commands, bounds, position, travel, result);
            position.fma(verticalFraction, travel);
            return verticalFraction < 1;
        }

        double verticalFraction = availableTravel(commands, flightBounds, position, travel, result);
        position.fma(verticalFraction, travel);
        if (verticalFraction < 1 && travelY > 0) {
            state.velocity.y = Math.min(0, state.velocity.y);
        }
        moveHorizontally(commands, flightBounds, state, dt, result);
        return false;
    }

    private static void moveHorizontally(CommandBuffer<EntityStore> commands, Box bounds, Pending state, double dt,
                                         CollisionResult result) {
        var travel = new Vector3d(state.velocity.x * dt, 0, state.velocity.z * dt);
        if (travel.lengthSquared() < 1e-10) {
            return;
        }
        // A floor or ceiling contact can share the sweep, but only a wall should stop the shove.
        CollisionModule.findCollisions(bounds, state.position, travel, false, result, commands);
        double fraction = 1;
        for (int i = 0; i < result.getBlockCollisionCount(); i++) {
            var hit = result.getBlockCollision(i);
            var normal = hit.collisionNormal;
            if (hit.blockType == null || blocksHorizontalLaunch(normal, travel)) {
                fraction = Math.clamp(hit.collisionStart - 0.001, 0, fraction);
            }
        }
        state.position.fma(fraction, travel);
    }

    static boolean blocksHorizontalLaunch(Vector3d normal, Vector3d travel) {
        return normal.lengthSquared() < 1e-10 || normal.x * travel.x + normal.z * travel.z < 0;
    }

    static double verticalTravel(double velocityY, double dt) {
        return dt * (velocityY - PhysicsConstants.GRAVITY_ACCELERATION * dt * 0.5);
    }

    private static double availableTravel(CommandBuffer<EntityStore> commands, Box bounds, Vector3d position,
                                          Vector3d travel, CollisionResult result) {
        if (travel.lengthSquared() < 1e-10) {
            return 1;
        }
        CollisionModule.findCollisions(bounds, position, travel, true, result, commands);
        var hit = result.getFirstBlockCollision();
        return hit == null ? 1 : Math.clamp(hit.collisionStart - 0.001, 0, 1);
    }

    public static final class Pending implements Component<EntityStore> {
        private final Vector3d velocity = new Vector3d();
        private Ref<EntityStore> sourceBoat;
        private double elapsed;
        private Vector3d position;

        public Pending() {}

        Pending(Vector3d velocity, Ref<EntityStore> sourceBoat, Vector3d position) {
            this.velocity.set(velocity);
            this.sourceBoat = sourceBoat;
            this.position = position == null ? null : new Vector3d(position);
        }

        boolean launchedBy(Ref<EntityStore> boat) {
            return boat.equals(sourceBoat);
        }

        @Override
        @SuppressWarnings("MethodDoesntCallSuperMethod")
        public Pending clone() {
            var copy = new Pending(velocity, sourceBoat, position);
            copy.elapsed = elapsed;
            return copy;
        }
    }
}
