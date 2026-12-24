package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.MountedByComponent;
import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.builtin.mounts.vehicle.BoatComponent;
import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentAccessor;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.EntityEventSystem;
import com.hypixel.hytale.protocol.InteractionType;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.event.events.ecs.UseEntityEvent;
import com.hypixel.hytale.server.core.inventory.InventoryComponent;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.modules.entity.component.BoundingBox;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.item.ItemComponent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.immersiveboats.settings.BoatPlayerSettings;
import org.immersiveboats.settings.BoatPhysicsSettings;
import org.immersiveboats.settings.LandInteraction;
import org.joml.Vector3d;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import javax.annotation.Nonnull;

public final class BoatPickupSystem extends EntityEventSystem<EntityStore, UseEntityEvent.Pre> {
    private final BoatPlayerSettings playerSettings;
    private final BoatPhysicsSettings physics;

    private final ComponentType<EntityStore, BoatBurnSystem.Burning> burning;

    public BoatPickupSystem(BoatPlayerSettings playerSettings, BoatPhysicsSettings physics,
                            ComponentType<EntityStore, BoatBurnSystem.Burning> burning) {
        super(UseEntityEvent.Pre.class);
        this.playerSettings = playerSettings;
        this.physics = physics;
        this.burning = burning;
    }

    @Override
    public Query<EntityStore> getQuery() {
        return Player.getComponentType();
    }

    @Override
    public void handle(int index, @Nonnull ArchetypeChunk<EntityStore> chunk, @Nonnull Store<EntityStore> store,
                       @Nonnull CommandBuffer<EntityStore> commands, @Nonnull UseEntityEvent.Pre event) {
        if (event.getInteractionType() != InteractionType.Use) {
            return;
        }
        var target = event.getTargetEntity();
        if (!target.isValid() || commands.getComponent(target, BoatComponent.getComponentType()) == null) {
            return;
        }
        var player = chunk.getReferenceTo(index);
        var decision = decide(commands, player, target, store.getExternalData().getWorld());
        if (decision.reason() == Reason.BURNING) {
            event.setCancelled(true);
            return;
        }
        if (!decision.reason().collectible) return;
        event.setCancelled(true);
        // Resolve removal at command-buffer drain so two players cannot collect the same entity.
        commands.run(currentStore -> collectBoat(currentStore, player, target, decision.interaction()));
    }

    record Decision(Reason reason, LandInteraction interaction) {
        String action() {
            if (reason == Reason.BURNING) return "BLOCKED";
            if (reason == Reason.MOUNTED) return "MOUNTED";
            if (!reason.collectible) return "BOARD";
            return interaction == LandInteraction.DROP ? "DROP" : "PICKUP";
        }
    }

    enum Reason {
        BURNING, MOUNTED, PREFERENCE, OCCUPIED, UNKNOWN, LAVA, CENTER, STERN, STERN_EDGE, BOW, BOW_SIDE_WATER, HULL, FLOATING,
        ICE, MUD, MUD_NATIVE, LAND, GROUNDED(true), ICE_DISABLED(true), MUD_DISABLED(true), FLUID_DISABLED(true), LAND_DISABLED(true), DRY(true);

        final boolean collectible;
        Reason() { this(false); }
        Reason(boolean collectible) { this.collectible = collectible; }
    }

    Decision decide(ComponentAccessor<EntityStore> commands, Ref<EntityStore> player, Ref<EntityStore> target, World world) {
        var burnState = commands.getComponent(target, burning);
        if (burnState != null && burnState.hasIgnited()) {
            return new Decision(Reason.BURNING, LandInteraction.BOARD);
        }
        var playerRef = commands.getComponent(player, PlayerRef.getComponentType());
        if (playerRef == null) {
            return new Decision(Reason.UNKNOWN, LandInteraction.BOARD);
        }
        var interaction = playerSettings.get(playerRef.getUuid()).interaction();
        if (commands.getComponent(player, MountedComponent.getComponentType()) != null) {
            return new Decision(Reason.MOUNTED, interaction);
        }
        if (interaction == LandInteraction.BOARD) {
            return new Decision(Reason.PREFERENCE, interaction);
        }
        var riders = commands.getComponent(target, MountedByComponent.getComponentType());
        if (riders != null && riders.getPassengers().stream().anyMatch(Ref::isValid)) {
            return new Decision(Reason.OCCUPIED, interaction);
        }
        return new Decision(surfaceDecision(commands, target, world), interaction);
    }

    private void collectBoat(Store<EntityStore> store, Ref<EntityStore> player, Ref<EntityStore> target,
                             LandInteraction interaction) {
        if (!player.isValid() || !target.isValid()) {
            return;
        }
        var riders = store.getComponent(target, MountedByComponent.getComponentType());
        if (riders != null && riders.getPassengers().stream().anyMatch(Ref::isValid)) {
            return;
        }
        var boat = store.getComponent(target, BoatComponent.getComponentType());
        var transform = store.getComponent(target, TransformComponent.getComponentType());
        if (boat == null || boat.getSourceItem() == null || transform == null
                || !surfaceDecision(store, target, store.getExternalData().getWorld()).collectible) {
            return;
        }
        var item = new ItemStack(boat.getSourceItem());
        if (!item.isValid() || item.isEmpty()) {
            return;
        }
        var remainder = item;
        if (interaction == LandInteraction.PICK_UP) {
            var inventory = InventoryComponent.getCombined(store, player, InventoryComponent.HOTBAR_STORAGE_BACKPACK);
            remainder = inventory.addItemStack(item).getRemainder();
        }
        if (!ItemStack.isEmpty(remainder)) {
            var position = new Vector3d(transform.getPosition()).add(0, 0.5, 0);
            var drop = ItemComponent.generateItemDrop(store, remainder, position, transform.getRotation(), 0, 1, 0);
            if (drop == null) {
                return;
            }
            store.addEntity(drop, AddReason.SPAWN);
        }
        store.removeEntity(target, RemoveReason.REMOVE);
    }

    private Reason surfaceDecision(ComponentAccessor<EntityStore> accessor, Ref<EntityStore> target, World world) {
        var settings = physics.state();
        var transform = accessor.getComponent(target, TransformComponent.getComponentType());
        var model = accessor.getComponent(target, ModelComponent.getComponentType());
        var bounds = BoatHull.bounds(model, accessor.getComponent(target, BoundingBox.getComponentType()));
        if (transform == null || bounds == null) {
            return Reason.UNKNOWN;
        }
        var position = transform.getPosition();
        float yaw = transform.getRotation().yaw();
        var hull = BoatHull.forBoat(bounds, yaw);
        var burnState = accessor.getComponent(target, burning);
        if (burnState != null && burnState.hasIgnited()) return Reason.BURNING;
        try (var fluids = BoatFluidReader.acquire(world.getChunkStore())) {
            // Use the same centre sample as steering, before lava heating or wet hull checks.
            if (settings.controlsFluidSpeed()) {
                double bottom = position.y + hull.bottom();
                var surface = BoatWaterSurface.sample(fluids, hull.worldX(position, hull.x(), hull.z()), bottom,
                        hull.worldZ(position, hull.x(), hull.z()), false);
                if (BoatInertiaSystem.effectiveFluidSpeed(surface, bottom, settings) == 0) {
                    return disabledFluidDecision(surface, bottom, settings,
                            () -> BoatHull.supportBelow(accessor, position, bounds, yaw));
                }
            }
            if (settings.canBurnOnLava() && (burnState != null || BoatBurnSystem.touchesLava(fluids, position, hull))) {
                return Reason.LAVA;
            }
            return surfaceDecision(hull.centerTouchesWater(fluids, position), settings,
                    () -> BoatHull.supportBelow(accessor, position, bounds, yaw),
                    () -> hull.touchesWater(fluids, position, true),
                    () -> hull.wetEnd(fluids, position));
        }
    }

    static Reason disabledFluidDecision(BoatWaterSurface.Surface surface, double bottom, BoatPhysicsSettings.State settings,
                                        Supplier<BoatHull.Support> support) {
        // Classify the same waterline contact as a pilot before treating the boat as stranded.
        var contact = new BoatEnvironment.Contact().classify(surface.height(), bottom, false, true,
                settings.canDriveOnIce(), false, false, support);
        return contact.support() == BoatHull.Support.ICE ? Reason.ICE : Reason.FLUID_DISABLED;
    }

    static Reason surfaceDecision(boolean centerTouchesWater, BoatPhysicsSettings.State settings,
                                   Supplier<BoatHull.Support> support, BooleanSupplier touchesWater,
                                   Supplier<BoatHull.WetEnd> wetEnd) {
        if (centerTouchesWater) {
            return Reason.CENTER;
        }
        // The flat stern extends beyond the inset used for enhanced navigation.
        if (!settings.enabled()) {
            var end = wetEnd.get();
            if (end == BoatHull.WetEnd.STERN) return Reason.STERN;
            if (end == BoatHull.WetEnd.STERN_EDGE) return Reason.STERN_EDGE;
            if (end == BoatHull.WetEnd.BOW) return Reason.BOW;
            if (end == BoatHull.WetEnd.BOW_SIDE_WATER) return Reason.BOW_SIDE_WATER;
        }
        if (touchesWater.getAsBoolean()) {
            if (settings.enabled()) return Reason.HULL;
            return support.get() == BoatHull.Support.NONE ? Reason.FLOATING : Reason.GROUNDED;
        }
        return switch (support.get()) {
            case ICE -> settings.canDriveOnIce() ? Reason.ICE : Reason.ICE_DISABLED;
            case MUD -> {
                if (settings.usesNativeMudControl()) yield Reason.MUD_NATIVE;
                yield settings.canDriveOnMud() ? Reason.MUD : Reason.MUD_DISABLED;
            }
            case SOLID -> settings.canDriveOnLand() ? Reason.LAND : Reason.LAND_DISABLED;
            case NONE -> Reason.DRY;
        };
    }
}
