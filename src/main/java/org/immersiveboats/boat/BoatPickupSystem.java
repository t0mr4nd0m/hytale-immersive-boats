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
        var burnState = commands.getComponent(target, burning);
        if (burnState != null && burnState.hasIgnited()) {
            event.setCancelled(true);
            return;
        }
        var player = chunk.getReferenceTo(index);
        var playerRef = commands.getComponent(player, PlayerRef.getComponentType());
        if (playerRef == null) {
            return;
        }
        var interaction = playerSettings.get(playerRef.getUuid()).interaction();
        if (interaction == LandInteraction.BOARD) {
            return;
        }
        if (commands.getComponent(player, MountedComponent.getComponentType()) != null) {
            return;
        }
        var riders = commands.getComponent(target, MountedByComponent.getComponentType());
        if (riders != null && riders.getPassengers().stream().anyMatch(Ref::isValid)) {
            return;
        }
        if (isPickupBlocked(commands, target, store.getExternalData().getWorld())) {
            return;
        }

        event.setCancelled(true);
        // Resolve removal at command-buffer drain so two players cannot collect the same entity.
        commands.run(currentStore -> collectBoat(currentStore, player, target, interaction));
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
                || isPickupBlocked(store, target, store.getExternalData().getWorld())) {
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

    private boolean isPickupBlocked(ComponentAccessor<EntityStore> accessor, Ref<EntityStore> target, World world) {
        var settings = physics.state();
        var transform = accessor.getComponent(target, TransformComponent.getComponentType());
        var model = accessor.getComponent(target, ModelComponent.getComponentType());
        var bounds = BoatHull.bounds(model, accessor.getComponent(target, BoundingBox.getComponentType()));
        if (transform == null || bounds == null) {
            return true;
        }
        var chunks = world.getChunkStore();
        var position = transform.getPosition();
        float yaw = transform.getRotation().yaw();
        var hull = BoatHull.forBoat(bounds, yaw);
        var burnState = accessor.getComponent(target, burning);
        if ((burnState != null && burnState.hasIgnited())
                || (settings.canBurnOnLava() && (burnState != null || BoatBurnSystem.touchesLava(chunks, position, hull)))) {
            return true;
        }
        return isPickupBlocked(hull.centerTouchesWater(chunks, position), settings,
                () -> BoatHull.supportBelow(accessor, position, bounds, yaw),
                () -> hull.touchesWater(chunks, position, true));
    }

    static boolean isPickupBlocked(boolean centerTouchesWater, BoatPhysicsSettings.State settings,
                                   Supplier<BoatHull.Support> support, BooleanSupplier touchesWater) {
        // A grounded bow does not prevent the driver from backing into the fluid.
        if (centerTouchesWater || touchesWater.getAsBoolean()) {
            return true;
        }
        return switch (support.get()) {
            case ICE -> settings.canDriveOnIce();
            case MUD -> settings.canDriveOnMud();
            case SOLID -> settings.canDriveOnLand();
            case NONE -> false;
        };
    }
}
