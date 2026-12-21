package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.spatial.SpatialResource;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.server.core.entity.knockback.KnockbackComponent;
import com.hypixel.hytale.server.core.modules.collision.CollisionModule;
import com.hypixel.hytale.server.core.modules.collision.CollisionModuleConfig;
import com.hypixel.hytale.server.core.modules.collision.MovingBoxBoxCollisionEvaluator;
import com.hypixel.hytale.server.core.modules.entity.component.BoundingBox;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageCause;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageSystems;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import org.joml.Vector3d;

import org.immersiveboats.settings.BoatPhysicsSettings.NpcTuning;

import java.util.function.DoubleConsumer;
import java.util.function.Predicate;

final class BoatNpcCollisions {
    private static final double MIN_NPC_IMPACT_SPEED = 3.0;
    private static final double NPC_IMPACT_INTERVAL = 0.4;
    private static final double PUSH_SPEED = 6.5;
    private static final double PUSH_LIFT = 5.2;

    private BoatNpcCollisions() {}

    static Hit resolve(CommandBuffer<EntityStore> commands, Ref<EntityStore> boat, Ref<EntityStore> driver,
                       Box[] boxes, Vector3d position, Vector3d travel, double availableFraction,
                       NpcTuning tuning, ComponentType<EntityStore, BoatKnockdownSystem.Pending> pendingKnockdown,
                       boolean sprinting, double cooldown, Vector3d velocity, DoubleConsumer setCooldown) {
        if (!tuning.collisions()) {
            return null;
        }
        var hit = firstHit(commands, boat, boxes, position, travel,
                npc -> wasLaunchedBy(commands, boat, npc, pendingKnockdown));
        if (hit == null || hit.fraction() >= availableFraction) {
            return null;
        }
        if (!tuning.damageEnabled() || !canDamageNpc(sprinting, cooldown, velocity)) {
            return hit;
        }
        setCooldown.accept(NPC_IMPACT_INTERVAL);
        if (!strike(commands, boat, driver, hit, velocity,
                pendingKnockdown, tuning.damage())) {
            return hit;
        }
        // The launch component may not be visible until the command buffer drains.
        var launched = hit.npc();
        var next = firstHit(commands, boat, boxes, position, travel,
                npc -> npc.equals(launched) || wasLaunchedBy(commands, boat, npc, pendingKnockdown));
        return next != null && next.fraction() < availableFraction ? next : null;
    }

    private static boolean wasLaunchedBy(CommandBuffer<EntityStore> commands, Ref<EntityStore> boat,
                                         Ref<EntityStore> npc, ComponentType<EntityStore, BoatKnockdownSystem.Pending> pendingKnockdown) {
        var knockdown = commands.getComponent(npc, pendingKnockdown);
        return knockdown != null && knockdown.launchedBy(boat);
    }

    static boolean canDamageNpc(boolean sprinting, double cooldown, Vector3d velocity) {
        double horizontalSpeedSquared = velocity.x * velocity.x + velocity.z * velocity.z;
        return sprinting && cooldown == 0 && horizontalSpeedSquared >= MIN_NPC_IMPACT_SPEED * MIN_NPC_IMPACT_SPEED;
    }

    static Hit firstHit(CommandBuffer<EntityStore> commands, Ref<EntityStore> boat, Box[] boxes,
                        Vector3d position, Vector3d travel) {
        return firstHit(commands, boat, boxes, position, travel, _ -> false);
    }

    static Hit firstHit(CommandBuffer<EntityStore> commands, Ref<EntityStore> boat, Box[] boxes,
                        Vector3d position, Vector3d travel, Predicate<Ref<EntityStore>> skip) {
        var npcType = NPCComponent.getComponentType();
        if (npcType == null || travel.lengthSquared() < 1e-10) {
            return null;
        }
        var candidates = SpatialResource.<EntityStore>getThreadLocalReferenceList();
        var midpoint = position.fma(0.5, travel, new Vector3d());
        commands.getResource(CollisionModule.get().getTangibleEntitySpatialResourceType())
                .getSpatialStructure().collect(midpoint, 6 + travel.length() * 0.5, candidates);
        SweptBounds path = null;
        MovingBoxBoxCollisionEvaluator sweep = null;
        Hit first = null;
        double closest = 1;
        for (int i = 0, size = candidates.size(); i < size; i++) {
            var npc = candidates.get(i);
            if (!npc.isValid() || commands.getComponent(npc, npcType) == null
                    || commands.getComponent(npc, DeathComponent.getComponentType()) != null || skip.test(npc)) {
                continue;
            }
            var mounted = commands.getComponent(npc, MountedComponent.getComponentType());
            if (mounted != null && boat.equals(mounted.getMountedToEntity())) {
                continue;
            }
            var transform = commands.getComponent(npc, TransformComponent.getComponentType());
            var bounds = commands.getComponent(npc, BoundingBox.getComponentType());
            if (transform == null || bounds == null) {
                continue;
            }
            var targetBox = bounds.getBoundingBox();
            var targetPosition = transform.getPosition();
            if (path == null) {
                path = SweptBounds.of(boxes, travel);
            }
            if (!path.intersects(position, targetBox, targetPosition)) {
                continue;
            }
            if (sweep == null) {
                sweep = new MovingBoxBoxCollisionEvaluator();
                sweep.setCheckForOnGround(false);
            }
            for (var box : boxes) {
                double contact = contactFraction(sweep, box, position, travel, targetBox, targetPosition);
                if (contact < closest) {
                    closest = contact;
                    double targetX = targetPosition.x + (targetBox.min.x + targetBox.max.x) * 0.5
                            - position.x - contact * travel.x;
                    double targetZ = targetPosition.z + (targetBox.min.z + targetBox.max.z) * 0.5
                            - position.z - contact * travel.z;
                    var normal = sweep.getCollisionNormal();
                    double nx = sweep.isOverlapping() ? (box.min.x + box.max.x) * 0.5 - targetX : normal.x;
                    double nz = sweep.isOverlapping() ? (box.min.z + box.max.z) * 0.5 - targetZ : normal.z;
                    double contactX = nx == 0 ? Math.clamp(targetX, box.min.x, box.max.x)
                            : nx > 0 ? box.min.x : box.max.x;
                    double contactZ = nz == 0 ? Math.clamp(targetZ, box.min.z, box.max.z)
                            : nz > 0 ? box.min.z : box.max.z;
                    first = new Hit(npc, contact, nx, nz, contactX, contactZ);
                }
            }
        }
        return first;
    }

    // Conservative bounds relative to the boat's starting position. Only the native
    // evaluator decides whether a candidate inside this volume actually makes contact.
    static final class SweptBounds {
        // Same lifetime as the thread-local candidate list. Never retain a sweep across queries.
        private static final ThreadLocal<SweptBounds> LOCAL = ThreadLocal.withInitial(SweptBounds::new);
        private double minX, minY, minZ;
        private double maxX, maxY, maxZ;

        private SweptBounds() {}

        static SweptBounds of(Box[] boxes, Vector3d travel) {
            double minX = Double.POSITIVE_INFINITY;
            double minY = Double.POSITIVE_INFINITY;
            double minZ = Double.POSITIVE_INFINITY;
            double maxX = Double.NEGATIVE_INFINITY;
            double maxY = Double.NEGATIVE_INFINITY;
            double maxZ = Double.NEGATIVE_INFINITY;
            for (var box : boxes) {
                minX = Math.min(minX, box.min.x);
                minY = Math.min(minY, box.min.y);
                minZ = Math.min(minZ, box.min.z);
                maxX = Math.max(maxX, box.max.x);
                maxY = Math.max(maxY, box.max.y);
                maxZ = Math.max(maxZ, box.max.z);
            }
            double margin = CollisionModuleConfig.MOVEMENT_THRESHOLD;
            var path = LOCAL.get();
            path.minX = minX + Math.min(0, travel.x) - margin;
            path.minY = minY + Math.min(0, travel.y) - margin;
            path.minZ = minZ + Math.min(0, travel.z) - margin;
            path.maxX = maxX + Math.max(0, travel.x) + margin;
            path.maxY = maxY + Math.max(0, travel.y) + margin;
            path.maxZ = maxZ + Math.max(0, travel.z) + margin;
            return path;
        }

        boolean intersects(Vector3d position, Box npc, Vector3d npcPosition) {
            double x = npcPosition.x - position.x;
            double y = npcPosition.y - position.y;
            double z = npcPosition.z - position.z;
            return x + npc.max.x >= minX && x + npc.min.x <= maxX
                    && z + npc.max.z >= minZ && z + npc.min.z <= maxZ
                    && y + npc.max.y >= minY && y + npc.min.y <= maxY;
        }
    }

    static double contactFraction(MovingBoxBoxCollisionEvaluator sweep, Box hull, Vector3d position, Vector3d travel,
                                  Box npc, Vector3d npcPosition) {
        sweep.setCollider(hull).setMove(position, travel);
        if (sweep.isBoundingBoxColliding(npc, npcPosition.x, npcPosition.y, npcPosition.z)) {
            return Math.clamp(sweep.getCollisionStart(), 0, 1);
        }
        if (sweep.isOverlapping()) {
            // NPCs can walk into the hull. Let the boat back out of an overlap.
            double dx = npcPosition.x - position.x + (npc.min.x + npc.max.x - hull.min.x - hull.max.x) * 0.5;
            double dy = npcPosition.y - position.y + (npc.min.y + npc.max.y - hull.min.y - hull.max.y) * 0.5;
            double dz = npcPosition.z - position.z + (npc.min.z + npc.max.z - hull.min.z - hull.max.z) * 0.5;
            if (travel.x * dx + travel.y * dy + travel.z * dz > 0) {
                return 0;
            }
        }
        return 1;
    }

    static boolean strike(CommandBuffer<EntityStore> commands, Ref<EntityStore> boat, Ref<EntityStore> driver, Hit hit,
                          Vector3d velocity, ComponentType<EntityStore, BoatKnockdownSystem.Pending> pending,
                          int amount) {
        var cause = DamageCause.getAssetMap().getAsset("Physical");
        if (cause == null) {
            return false;
        }
        var push = launchVelocity(velocity, hit.nx(), hit.nz());
        var knockback = new KnockbackComponent();
        knockback.setVelocity(push);
        var damage = new Damage(new Damage.EntitySource(driver), cause, amount);
        damage.putMetaObject(Damage.KNOCKBACK_COMPONENT, knockback);
        DamageSystems.executeDamage(hit.npc(), commands, damage);
        if (damage.isCancelled() || damage.getAmount() <= 0) {
            return false;
        }
        knockback.applyModifiers();
        var launch = knockback.getVelocity();
        boolean launched = launch.lengthSquared() > 0;
        var transform = commands.getComponent(hit.npc(), TransformComponent.getComponentType());
        var position = transform == null ? null : transform.getPosition();
        commands.putComponent(hit.npc(), pending,
                new BoatKnockdownSystem.Pending(launch, launched ? boat : null, position));
        return launched;
    }

    static Vector3d launchVelocity(Vector3d velocity, double normalX, double normalZ) {
        // The collision normal points back at the boat. Launch the NPC in the opposite direction.
        var push = new Vector3d(-normalX, 0, -normalZ);
        if (push.dot(velocity) <= 0) {
            push.set(velocity.x, 0, velocity.z);
        }
        return push.normalize(PUSH_SPEED).setComponent(1, PUSH_LIFT);
    }

    record Hit(Ref<EntityStore> npc, double fraction, double nx, double nz, double contactX, double contactZ) {
        double safeFraction() {
            return Math.max(0, fraction - 0.001);
        }
    }
}
