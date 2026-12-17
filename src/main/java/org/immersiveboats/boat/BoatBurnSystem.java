package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.MountedByComponent;
import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.builtin.mounts.vehicle.BoatComponent;
import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.dependency.Dependency;
import com.hypixel.hytale.component.dependency.Order;
import com.hypixel.hytale.component.dependency.SystemDependency;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.protocol.packets.interaction.Dismount;
import com.hypixel.hytale.server.core.asset.type.entityeffect.config.EntityEffect;
import com.hypixel.hytale.server.core.entity.effect.EffectControllerComponent;
import com.hypixel.hytale.server.core.modules.entity.component.BoundingBox;
import com.hypixel.hytale.server.core.modules.entity.component.Interactable;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.system.TransformSystems;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.modules.physics.component.Velocity;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.ParticleUtil;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.FluidSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.immersiveboats.settings.BoatPhysicsSettings;
import org.joml.Vector3d;

import javax.annotation.Nonnull;
import java.util.Set;

public final class BoatBurnSystem extends EntityTickingSystem<EntityStore> {
    private static final float IGNITION_DELAY = 1.5f;
    private static final float BURN_SECONDS = 3.0f;
    private static final float FLAME_INTERVAL = 0.15f;
    private static final String FIRE_EFFECT = "ImmersiveBoats_BoatFire";
    private static final String FLAME_PARTICLES = "ImmersiveBoats_Boat_Flames";
    private static final String FINAL_FLAME = "ImmersiveBoats_Boat_Final_Flame";
    private static final Set<Dependency<EntityStore>> DEPENDENCIES = Set.of(
            new SystemDependency<>(Order.AFTER, BoatInertiaSystem.class),
            new SystemDependency<>(Order.BEFORE, TransformSystems.EntityTrackerUpdate.class));

    private final ComponentType<EntityStore, Burning> burning;
    private final ComponentType<EntityStore, BoatInertiaSystem.Inertia> inertia;
    private final BoatPhysicsSettings physics;
    private final Query<EntityStore> query = Query.and(
            BoatComponent.getComponentType(), TransformComponent.getComponentType());

    public BoatBurnSystem(ComponentType<EntityStore, Burning> burning,
                          ComponentType<EntityStore, BoatInertiaSystem.Inertia> inertia, BoatPhysicsSettings physics) {
        this.burning = burning;
        this.inertia = inertia;
        this.physics = physics;
    }

    @Override
    public Query<EntityStore> getQuery() {
        return query;
    }

    @Override
    @Nonnull
    public Set<Dependency<EntityStore>> getDependencies() {
        return DEPENDENCIES;
    }

    @Override
    public void tick(float dt, int index, @Nonnull ArchetypeChunk<EntityStore> chunk,
                     @Nonnull Store<EntityStore> store, @Nonnull CommandBuffer<EntityStore> commands) {
        var boat = chunk.getReferenceTo(index);
        var state = chunk.getComponent(index, burning);
        if (!physics.state().canBurnOnLava() && (state == null || !state.hasIgnited())) {
            if (state != null) {
                commands.tryRemoveComponent(boat, burning);
            }
            return;
        }
        var transform = chunk.getComponent(index, TransformComponent.getComponentType());
        if (transform == null) {
            return;
        }
        var position = transform.getPosition();
        var chunks = store.getExternalData().getWorld().getChunkStore();
        var hull = hullAt(index, chunk, transform);
        if (state == null) {
            if (hull != null && touchesLava(chunks, position, hull)) {
                commands.addComponent(boat, burning, Burning.startHeating());
            }
            return;
        }

        if (!state.hasIgnited()) {
            var result = state.advanceHeating(dt, hull != null && touchesLava(chunks, position, hull));
            if (result == HeatingResult.CANCELLED) {
                commands.tryRemoveComponent(boat, burning);
                return;
            }
            if (result == HeatingResult.HEATING) {
                return;
            }
            applyFireEffect(boat, index, chunk, commands);
        } else {
            state.secondsLeft -= dt;
        }

        disableBoarding(boat, index, chunk, commands);
        if (state.secondsLeft <= 0) {
            var surface = finalFlamePosition(chunks, position, hull);
            commands.tryRemoveEntity(boat, RemoveReason.REMOVE);
            commands.run(currentStore -> ParticleUtil.spawnParticleEffect(FINAL_FLAME, surface, currentStore));
            return;
        }
        if (hull == null) {
            return;
        }
        double surfaceY = lavaSurfaceY(chunks, hull.worldX(position, hull.x(), hull.z()),
                hull.worldZ(position, hull.x(), hull.z()), position.y + hull.bottom(), position.y + hull.top());
        if (Double.isFinite(surfaceY) || touchesLava(chunks, position, hull)) {
            if (state.sinkDepth == 0) {
                state.sinkStartY = position.y;
                double surface = Double.isFinite(surfaceY) ? surfaceY : position.y + hull.bottom();
                state.sinkDepth = Math.max(hull.top() - hull.bottom(),
                        position.y + hull.top() - surface) + 0.15;
            }
            // Use the ignition height as a baseline so vanilla buoyancy cannot undo the descent.
            double progress = 1.0 - state.secondsLeft / BURN_SECONDS;
            position.y = Math.min(position.y, state.sinkStartY - progress * state.sinkDepth);
            var velocity = chunk.getComponent(index, Velocity.getComponentType());
            if (velocity != null) {
                velocity.setY(0);
            }
        }
        state.secondsUntilFlames -= dt;
        if (state.secondsUntilFlames <= 0) {
            spawnFlames(position, hull, surfaceY, state, commands);
        }
    }

    private void disableBoarding(Ref<EntityStore> boat, int index, ArchetypeChunk<EntityStore> chunk,
                                 CommandBuffer<EntityStore> commands) {
        var interactableType = Interactable.getComponentType();
        if (chunk.getComponent(index, interactableType) != null) {
            commands.tryRemoveComponent(boat, interactableType);
        }

        var riders = chunk.getComponent(index, MountedByComponent.getComponentType());
        if (riders == null) {
            return;
        }
        var networkId = chunk.getComponent(index, NetworkId.getComponentType());
        for (var rider : riders.getPassengers()) {
            commands.run(store -> {
                if (!rider.isValid() || rider.getStore() != store) return;
                var mountedType = MountedComponent.getComponentType();
                var mounted = store.getComponent(rider, mountedType);
                if (mounted == null || !boat.equals(mounted.getMountedToEntity())) return;
                var state = boat.isValid() ? store.getComponent(boat, inertia) : null;
                if (state != null && rider.equals(state.serverDriver())) {
                    state.stopRowing(store, boat);
                    state.setServerDriver(null);
                }
                var player = store.getComponent(rider, PlayerRef.getComponentType());
                store.removeComponent(rider, mountedType);
                // Notify the local rider directly, even if they don't track their own entity.
                if (player != null && networkId != null) {
                    player.getPacketHandler().writeNoCache(new Dismount(networkId.getId()));
                }
            });
        }
    }

    private static void applyFireEffect(Ref<EntityStore> boat, int index, ArchetypeChunk<EntityStore> chunk,
                                        CommandBuffer<EntityStore> commands) {
        var effect = EntityEffect.getAssetMap().getAsset(FIRE_EFFECT);
        if (effect != null) {
            var controllerType = EffectControllerComponent.getComponentType();
            var controller = chunk.getComponent(index, controllerType);
            if (controller == null) {
                controller = new EffectControllerComponent();
                commands.addComponent(boat, controllerType, controller);
            }
            controller.addEffect(boat, effect, commands);
        }
    }

    private static Vector3d finalFlamePosition(ChunkStore chunks, Vector3d position, BoatHull hull) {
        double x = hull == null ? position.x : hull.worldX(position, hull.x(), hull.z());
        double z = hull == null ? position.z : hull.worldZ(position, hull.x(), hull.z());
        double keel = hull == null ? position.y : position.y + hull.bottom();
        double top = hull == null ? position.y : position.y + hull.top();
        double surfaceY = lavaSurfaceY(chunks, x, z, keel, top);
        return new Vector3d(x, (Double.isFinite(surfaceY) ? surfaceY : keel) + 0.05, z);
    }

    private static double lavaSurfaceY(ChunkStore chunks, double x, double z, double keel, double top) {
        int blockX = (int) Math.floor(x);
        int blockZ = (int) Math.floor(z);
        int y = (int) Math.ceil(keel - BoatHull.FLUID_CONTACT_DEPTH) - 1;
        for (; y <= (int) Math.floor(top); y++) {
            double height = lavaHeight(chunks, blockX, y, blockZ);
            if (height <= 0) {
                continue;
            }
            double above;
            while ((above = lavaHeight(chunks, blockX, y + 1, blockZ)) > 0) {
                y++;
                height = above;
            }
            return y + height;
        }
        return Double.NaN;
    }

    private static BoatHull hullAt(int index, ArchetypeChunk<EntityStore> chunk, TransformComponent transform) {
        var bounds = BoatHull.bounds(chunk.getComponent(index, ModelComponent.getComponentType()),
                chunk.getComponent(index, BoundingBox.getComponentType()));
        return bounds == null ? null : BoatHull.forBoat(bounds, transform.getRotation().yaw());
    }

    private static void spawnFlames(Vector3d position, BoatHull hull, double surfaceY, Burning state,
                                    CommandBuffer<EntityStore> commands) {
        state.secondsUntilFlames = FLAME_INTERVAL;
        // Emit above the hull so the surface of the lava cannot hide the first flames.
        double flameY = position.y + hull.top();
        if (Double.isFinite(surfaceY)) {
            flameY = Math.max(flameY, surfaceY);
        }
        var flame = new Vector3d(0, flameY + 0.2, 0);
        for (int section = -1; section <= 1; section++) {
            double z = hull.z() + section * hull.halfLength() * 0.6;
            flame.x = hull.worldX(position, hull.x(), z);
            flame.z = hull.worldZ(position, hull.x(), z);
            ParticleUtil.spawnParticleEffect(FLAME_PARTICLES, flame, commands);
        }
    }

    static boolean touchesLava(ChunkStore chunks, Vector3d position, BoatHull hull) {
        return touchesLava(position, hull, (x, y, z) -> lavaHeight(chunks, x, y, z));
    }

    private static double lavaHeight(ChunkStore chunks, int x, int y, int z) {
        var ref = chunks.getChunkSectionReferenceAtBlock(x, y, z);
        if (ref == null || !ref.isValid()) {
            return 0;
        }
        var store = chunks.getStore();
        if (BoatWaterSurface.isLavaBlock(store.getComponent(ref, BlockSection.getComponentType()), x, y, z)) {
            return 1;
        }
        var section = store.getComponent(ref, FluidSection.getComponentType());
        var fluid = section == null ? null : section.getFluid(x, y, z);
        if (fluid != null && "Lava".equals(fluid.getFluidFXId())) {
            return Math.min(1.0, (double) section.getFluidLevel(x, y, z) / fluid.getMaxFluidLevel());
        }
        return 0;
    }

    static boolean touchesLava(Vector3d position, BoatHull hull, LavaHeight lava) {
        double bottom = position.y + hull.bottom() - BoatHull.FLUID_CONTACT_DEPTH;
        int minY = (int) Math.ceil(bottom) - 1;
        int maxY = (int) Math.ceil(position.y + hull.top());
        return hull.anyColumn(position, (x, z) -> {
            for (int y = minY; y < maxY; y++) {
                double height = lava.at(x, y, z);
                if (height > 0 && y + height >= bottom) {
                    return true;
                }
            }
            return false;
        });
    }

    @FunctionalInterface
    interface LavaHeight {
        double at(int x, int y, int z);
    }

    enum HeatingResult {
        CANCELLED, HEATING, IGNITED
    }

    public static final class Burning implements Component<EntityStore> {
        public static final BuilderCodec<Burning> CODEC = BuilderCodec.builder(Burning.class, Burning::new)
                .append(new KeyedCodec<>("SecondsLeft", Codec.FLOAT),
                        (state, seconds) -> state.secondsLeft = seconds, state -> state.secondsLeft).add()
                .append(new KeyedCodec<>("SecondsUntilIgnition", Codec.FLOAT),
                        (state, seconds) -> state.secondsUntilIgnition = seconds,
                        state -> state.secondsUntilIgnition).add()
                .append(new KeyedCodec<>("SinkStartY", Codec.DOUBLE),
                        (state, y) -> state.sinkStartY = y, state -> state.sinkStartY).add()
                .append(new KeyedCodec<>("SinkDepth", Codec.DOUBLE),
                        (state, depth) -> state.sinkDepth = depth, state -> state.sinkDepth).add()
                .build();

        private float secondsUntilIgnition;
        private float secondsLeft = BURN_SECONDS;
        private float secondsUntilFlames;
        private double sinkStartY;
        private double sinkDepth;

        static Burning startHeating() {
            var state = new Burning();
            state.secondsUntilIgnition = IGNITION_DELAY;
            return state;
        }

        HeatingResult advanceHeating(float dt, boolean touchingLava) {
            if (!touchingLava) {
                return HeatingResult.CANCELLED;
            }
            secondsUntilIgnition -= dt;
            return hasIgnited() ? HeatingResult.IGNITED : HeatingResult.HEATING;
        }

        boolean hasIgnited() {
            return secondsUntilIgnition <= 0;
        }

        @Override
        public Burning clone() {
            try {
                return (Burning) super.clone();
            } catch (CloneNotSupportedException e) {
                throw new AssertionError(e);
            }
        }
    }
}
