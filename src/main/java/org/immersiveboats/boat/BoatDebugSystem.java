package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.vehicle.BoatComponent;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.spatial.SpatialResource;
import com.hypixel.hytale.component.system.tick.DelayedEntitySystem;
import com.hypixel.hytale.math.matrix.Matrix4dUtil;
import com.hypixel.hytale.protocol.DebugFlags;
import com.hypixel.hytale.protocol.DebugShape;
import com.hypixel.hytale.protocol.packets.player.DisplayDebug;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.command.system.CommandContext;
import com.hypixel.hytale.server.core.command.system.basecommands.AbstractPlayerCommand;
import com.hypixel.hytale.server.core.modules.collision.CollisionModule;
import com.hypixel.hytale.server.core.modules.debug.DebugUtils;
import com.hypixel.hytale.server.core.modules.entity.component.BoundingBox;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.i18n.I18nModule;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.immersiveboats.settings.BoatPhysicsSettings;
import org.joml.Matrix4d;

import javax.annotation.Nonnull;

public final class BoatDebugSystem extends DelayedEntitySystem<EntityStore> {
    private static final double RANGE = 12;
    private final Query<EntityStore> query;
    private final BoatPhysicsSettings physics;
    private final BoatPickupSystem pickup;

    public BoatDebugSystem(ComponentType<EntityStore, Enabled> enabled, BoatPhysicsSettings physics,
                           BoatPickupSystem pickup) {
        super(0.10f);
        this.physics = physics;
        this.pickup = pickup;
        query = Query.and(enabled, PlayerRef.getComponentType(), TransformComponent.getComponentType());
    }

    @Override
    public Query<EntityStore> getQuery() {
        return query;
    }

    @Override
    public void tick(float dt, int index, ArchetypeChunk<EntityStore> chunk,
                     @Nonnull Store<EntityStore> store, @Nonnull CommandBuffer<EntityStore> commands) {
        var viewer = chunk.getComponent(index, PlayerRef.getComponentType());
        var viewerTransform = chunk.getComponent(index, TransformComponent.getComponentType());
        if (viewer == null || viewerTransform == null) return;
        var origin = viewerTransform.getPosition();
        var nearby = SpatialResource.<EntityStore>getThreadLocalReferenceList();
        commands.getResource(CollisionModule.get().getTangibleEntitySpatialResourceType())
                .getSpatialStructure().collect(origin, RANGE, nearby);
        Ref<EntityStore> nearest = null;
        TransformComponent nearestTransform = null;
        double best = RANGE * RANGE;
        for (var ref : nearby) {
            if (!ref.isValid() || commands.getComponent(ref, BoatComponent.getComponentType()) == null) continue;
            var transform = commands.getComponent(ref, TransformComponent.getComponentType());
            if (transform == null) continue;
            double distance = origin.distanceSquared(transform.getPosition());
            if (distance <= best) {
                nearest = ref;
                nearestTransform = transform;
                best = distance;
            }
        }
        if (nearest == null) return;
        var bounds = BoatHull.bounds(commands.getComponent(nearest, ModelComponent.getComponentType()),
                commands.getComponent(nearest, BoundingBox.getComponentType()));
        if (bounds == null) return;
        var hull = BoatHull.forBoat(bounds, nearestTransform.getRotation().yaw());
        var position = nearestTransform.getPosition();
        var world = store.getExternalData().getWorld();
        var decision = pickup.decide(commands, chunk.getReferenceTo(index), nearest, world);
        String key = "immersive_boats.debug.reason." + decision.reason().name();
        String reason = I18nModule.get().getMessage(viewer.getLanguage(), key);
        if (reason == null) reason = decision.reason().name().replace('_', ' ');
        var settings = physics.state();
        String status = I18nModule.get().getMessage(viewer.getLanguage(),
                "immersive_boats.debug.status." + statusKey(settings));
        if (status == null) status = "Physics " + settings.enabled() + " | Land " + settings.canDriveOnLand();
        var label = new Matrix4d().translation(hull.worldX(position, hull.x(), hull.z()),
                position.y + hull.top() + 1.98, hull.worldZ(position, hull.x(), hull.z())).scale(0.18);
        viewer.getPacketHandler().writeNoCache(new DisplayDebug(DebugShape.Text, Matrix4dUtil.asFloatData(label),
                decision.reason().collectible ? DebugUtils.COLOR_YELLOW : DebugUtils.COLOR_CYAN,
                0.14f, DebugFlags.None, null, 1f, decision.action() + "\n" + reason + "\n" + status));
        try (var fluids = BoatFluidReader.acquire(world.getChunkStore())) {
            hull.debugSamples(fluids, position, settings.enabled(), (x, z, wet, column) -> {
                double y = position.y + hull.top() + (column ? 0.65 : 0.95);
                var matrix = new Matrix4d().translation(x, y, z).scale(column ? 0.09 : 0.16);
                viewer.getPacketHandler().writeNoCache(new DisplayDebug(
                        column ? DebugShape.Cube : DebugShape.Sphere, Matrix4dUtil.asFloatData(matrix),
                        wet ? DebugUtils.COLOR_LIME : DebugUtils.COLOR_RED, 0.14f,
                        DebugFlags.NoWireframe, null, 1f, null));
            });
        }
    }

    static String statusKey(BoatPhysicsSettings.State settings) {
        if (settings.enabled()) return settings.canDriveOnLand() ? "bothOn" : "physicsOnly";
        return settings.land().enabled() ? "landInactive" : "bothOff";
    }

    public static final class Enabled implements Component<EntityStore>, Cloneable {
        @Override
        public Enabled clone() {
            try {
                return (Enabled) super.clone();
            } catch (CloneNotSupportedException e) {
                throw new AssertionError(e);
            }
        }
    }

    public static final class Toggle extends AbstractPlayerCommand {
        private final ComponentType<EntityStore, Enabled> enabled;

        public Toggle(ComponentType<EntityStore, Enabled> enabled) {
            super("boat_debug", "immersive_boats.debug.description");
            this.enabled = enabled;
            requirePermission(BoatPhysicsSettings.EDIT_PERMISSION);
        }

        @Override
        protected void execute(@Nonnull CommandContext context, @Nonnull Store<EntityStore> store,
                               @Nonnull Ref<EntityStore> ref, @Nonnull PlayerRef playerRef, @Nonnull World world) {
            boolean activate = store.getComponent(ref, enabled) == null;
            if (activate) store.addComponent(ref, enabled, new Enabled());
            else store.removeComponent(ref, enabled);
            context.sendMessage(Message.translation(activate ? "immersive_boats.debug.on" : "immersive_boats.debug.off"));
        }
    }
}
