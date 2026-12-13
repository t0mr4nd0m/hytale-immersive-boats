package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.vehicle.BoatComponent;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.spatial.SpatialResource;
import com.hypixel.hytale.component.system.tick.DelayedEntitySystem;
import com.hypixel.hytale.server.core.modules.entity.EntityModule;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.ParticleUtil;
import com.hypixel.hytale.server.core.universe.world.chunk.section.FluidSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.immersiveboats.settings.BoatPlayerSettings;
import org.joml.Vector3d;

import java.util.List;
import javax.annotation.Nonnull;

public final class BoatWakeSystem extends DelayedEntitySystem<EntityStore> {
    private static final String PARTICLE = "ImmersiveBoats_Boat_Wake";
    private static final double HULL_END_FOAM_OFFSET = 1.0;
    private static final double MIN_TRAVEL = 0.04;
    private static final double MAX_TRAVEL = 3.0;
    private static final double MIN_SIDE_TRAVEL = 0.035;
    private static final double MIN_TURN = Math.toRadians(1.5);
    private static final double LEADING_FOAM_HALF_WIDTH = 0.45;
    private static final double SIDE_OFFSET = 1.0;
    private static final double TURN_OFFSET = 0.65;
    private static final float TURN_SPLASH_SCALE = 1.25f;

    private final ComponentType<EntityStore, WakeState> wakeState;
    private final BoatPlayerSettings playerSettings;
    private final Query<EntityStore> query = Query.and(
            BoatComponent.getComponentType(), TransformComponent.getComponentType());

    public BoatWakeSystem(ComponentType<EntityStore, WakeState> wakeState, BoatPlayerSettings playerSettings) {
        super(0.10f);
        this.wakeState = wakeState;
        this.playerSettings = playerSettings;
    }

    @Override
    public Query<EntityStore> getQuery() {
        return query;
    }

    @Override
    public void tick(float dt, int index, ArchetypeChunk<EntityStore> chunk,
                     @Nonnull Store<EntityStore> store, @Nonnull CommandBuffer<EntityStore> commands) {
        var boat = chunk.getReferenceTo(index);
        var state = chunk.getComponent(index, wakeState);

        var transform = chunk.getComponent(index, TransformComponent.getComponentType());
        if (transform == null) {
            return;
        }
        var position = transform.getPosition();
        double yaw = transform.getRotation().yaw();
        if (state == null) {
            state = new WakeState();
            state.previous.set(position);
            state.previousYaw = yaw;
            commands.addComponent(boat, wakeState, state);
            return;
        }

        double dx = position.x - state.previous.x;
        double dz = position.z - state.previous.z;
        double dy = position.y - state.previous.y;
        double turn = Math.IEEEremainder(yaw - state.previousYaw, 2 * Math.PI);
        state.previous.set(position);
        state.previousYaw = yaw;
        double travel = Math.hypot(dx, dz);
        double headingX = Math.sin(yaw);
        double headingZ = Math.cos(yaw);
        var chunks = store.getExternalData().getWorld().getChunkStore();
        if (travel > MAX_TRAVEL || Math.abs(dy) > 1.0) {
            return;
        }

        double sideZ = -headingX;
        double longitudinalTravel = dx * headingX + dz * headingZ;
        boolean advancing = Math.abs(longitudinalTravel) >= MIN_TRAVEL;
        double sideTravel = dx * headingZ + dz * sideZ;
        boolean turning = Math.abs(turn) >= MIN_TURN;
        if (advancing) {
            double foamOffset = Math.copySign(HULL_END_FOAM_OFFSET, longitudinalTravel);
            double foamX = position.x + headingX * foamOffset;
            double foamZ = position.z + headingZ * foamOffset;
            emitFoam(chunks, commands, foamX - headingZ * LEADING_FOAM_HALF_WIDTH,
                    position.y, foamZ - sideZ * LEADING_FOAM_HALF_WIDTH, 1.0f);
            emitFoam(chunks, commands, foamX + headingZ * LEADING_FOAM_HALF_WIDTH,
                    position.y, foamZ + sideZ * LEADING_FOAM_HALF_WIDTH, 1.0f);
        }

        // As the hull pivots, opposite ends sweep water on opposite sides.
        double turnOffset = turning ? Math.copySign(TURN_OFFSET, turn) : 0;
        float sideScale = turning ? TURN_SPLASH_SCALE : 1.0f;
        if (turning || sideTravel >= MIN_SIDE_TRAVEL) {
            emitFoam(chunks, commands, position.x + headingZ * SIDE_OFFSET + headingX * turnOffset,
                    position.y, position.z + sideZ * SIDE_OFFSET + headingZ * turnOffset, sideScale);
        }
        if (turning || sideTravel <= -MIN_SIDE_TRAVEL) {
            emitFoam(chunks, commands, position.x - headingZ * SIDE_OFFSET - headingX * turnOffset,
                    position.y, position.z - sideZ * SIDE_OFFSET - headingZ * turnOffset, sideScale);
        }
    }

    void emitImpact(ChunkStore chunks, CommandBuffer<EntityStore> commands, BoatHull hull,
                    Vector3d position, Vector3d impulse) {
        // The water next to the side facing the impact is opposite the impulse.
        double localX = -impulse.x * hull.cos() + impulse.z * hull.sin();
        double localZ = -impulse.x * hull.sin() - impulse.z * hull.cos();
        double edge = 1 / Math.max(Math.abs(localX) / hull.halfWidth(), Math.abs(localZ) / hull.halfLength());
        double x = hull.worldX(position, hull.x() + localX * edge, hull.z() + localZ * edge);
        double z = hull.worldZ(position, hull.x() + localX * edge, hull.z() + localZ * edge);
        emitFoam(chunks, commands, x, position.y + hull.bottom(), z, 1.0f);
    }

    private void emitFoam(ChunkStore chunks, CommandBuffer<EntityStore> commands,
                          double x, double hullY, double z, float scale) {
        double surface = waterSurface(chunks, x, hullY, z);
        if (!Double.isNaN(surface)) {
            spawnFoam(new Vector3d(x, surface + 0.03, z), scale, commands);
        }
    }

    private void spawnFoam(Vector3d position, float scale, CommandBuffer<EntityStore> commands) {
        var viewers = SpatialResource.<EntityStore>getThreadLocalReferenceList();
        commands.getResource(EntityModule.get().getPlayerSpatialResourceType()).getSpatialStructure()
                .collect(position, ParticleUtil.DEFAULT_PARTICLE_DISTANCE, viewers);
        for (var viewer : viewers) {
            if (!viewer.isValid()) {
                continue;
            }
            var player = commands.getComponent(viewer, PlayerRef.getComponentType());
            if (player == null) {
                continue;
            }
            int opacity = playerSettings.get(player.getUuid()).opacity();
            if (opacity > 0) {
                String effect = opacity == BoatPlayerSettings.MAX_PERCENT ? PARTICLE : PARTICLE + "_" + opacity;
                ParticleUtil.spawnParticleEffect(effect, position.x, position.y, position.z,
                        0, 0, 0, scale, null, null, List.of(viewer), commands);
            }
        }
    }

    static double waterSurface(ChunkStore chunks, double x, double hullY, double z) {
        return waterSurface(chunks, x, hullY, z, false);
    }

    static double waterSurface(ChunkStore chunks, double x, double hullY, double z, boolean buoyantOnly) {
        int blockX = (int) Math.floor(x);
        int blockZ = (int) Math.floor(z);
        int hullBlockY = (int) Math.floor(hullY);
        for (int y = hullBlockY + 1; y >= hullBlockY - 1; y--) {
            var ref = chunks.getChunkSectionReferenceAtBlock(blockX, y, blockZ);
            if (ref == null || !ref.isValid()) {
                continue;
            }
            var section = chunks.getStore().getComponent(ref, FluidSection.getComponentType());
            if (section == null) {
                continue;
            }
            int level = section.getFluidLevel(blockX, y, blockZ);
            if (level <= 0) {
                continue;
            }
            var fluid = section.getFluid(blockX, y, blockZ);
            if (fluid != null && "Water".equals(fluid.getFluidFXId())) {
                // IdlePhysics treats full-flow water as falling fluid, with no buoyancy.
                if (buoyantOnly && fluid.getMaxFluidLevel() > 1 && level >= fluid.getMaxFluidLevel()) {
                    continue;
                }
                double surface = y + Math.min(1.0, (double) level / fluid.getMaxFluidLevel());
                if (Math.abs(surface - hullY) <= 0.65) {
                    return surface;
                }
            }
        }
        return Double.NaN;
    }

    public static final class WakeState implements Component<EntityStore> {
        private final Vector3d previous = new Vector3d();
        private double previousYaw;
        @Override
        @SuppressWarnings("MethodDoesntCallSuperMethod")
        public WakeState clone() {
            // Allocate a separate position vector for the copy.
            var copy = new WakeState();
            copy.previous.set(previous);
            copy.previousYaw = previousYaw;
            return copy;
        }
    }
}
