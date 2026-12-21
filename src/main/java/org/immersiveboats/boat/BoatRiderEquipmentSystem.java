package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.builtin.mounts.vehicle.BoatComponent;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.SystemGroup;
import com.hypixel.hytale.component.dependency.Dependency;
import com.hypixel.hytale.component.dependency.Order;
import com.hypixel.hytale.component.dependency.SystemDependency;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.protocol.ComponentUpdate;
import com.hypixel.hytale.protocol.EntityUpdate;
import com.hypixel.hytale.protocol.EquipmentUpdate;
import com.hypixel.hytale.protocol.packets.entities.EntityUpdates;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.inventory.InventoryComponent;
import com.hypixel.hytale.server.core.inventory.InventorySystems;
import com.hypixel.hytale.server.core.inventory.InventoryUtils;
import com.hypixel.hytale.server.core.modules.entity.player.PlayerSendInventorySystem;
import com.hypixel.hytale.server.core.modules.entity.player.PlayerSettings;
import com.hypixel.hytale.server.core.modules.entity.tracker.EntityTrackerSystems;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;

import org.immersiveboats.settings.BoatPlayerSettings;

import javax.annotation.Nonnull;
import java.util.Objects;
import java.util.Set;

public final class BoatRiderEquipmentSystem extends EntityTickingSystem<EntityStore> {
    private final ComponentType<EntityStore, HiddenHeldItems> hiddenHeldItems;
    private final Query<EntityStore> query;
    private final BoatPlayerSettings playerSettings;

    public BoatRiderEquipmentSystem(ComponentType<EntityStore, HiddenHeldItems> hiddenHeldItems,
                                    BoatPlayerSettings playerSettings) {
        this.hiddenHeldItems = hiddenHeldItems;
        this.playerSettings = playerSettings;
        query = Query.and(PlayerRef.getComponentType(), NetworkId.getComponentType(),
                Query.or(MountedComponent.getComponentType(), hiddenHeldItems));
    }

    @Override
    public Query<EntityStore> getQuery() {
        return query;
    }

    @Override
    public SystemGroup<EntityStore> getGroup() {
        return EntityTrackerSystems.QUEUE_UPDATE_GROUP;
    }

    @Override
    @Nonnull
    public Set<Dependency<EntityStore>> getDependencies() {
        return Set.of(new SystemDependency<>(Order.AFTER, InventorySystems.SyncEquipmentSystem.class),
                new SystemDependency<>(Order.AFTER, PlayerSendInventorySystem.class));
    }

    @Override
    public void tick(float dt, int index, @Nonnull ArchetypeChunk<EntityStore> chunk,
                     @Nonnull Store<EntityStore> store, @Nonnull CommandBuffer<EntityStore> commands) {
        var rider = chunk.getReferenceTo(index);
        var mounted = chunk.getComponent(index, MountedComponent.getComponentType());
        var mount = mounted == null ? null : mounted.getMountedToEntity();
        var player = chunk.getComponent(index, PlayerRef.getComponentType());
        var networkId = chunk.getComponent(index, NetworkId.getComponentType());
        if (player == null || networkId == null) {
            return;
        }
        boolean hide = mount != null && mount.isValid() && mount.getStore() == store
                && mounted.getSeatIndex() == MountedComponent.DRIVER_SEAT_INDEX
                && playerSettings.get(player.getUuid()).hideDriverHeldItems()
                && commands.getComponent(mount, BoatComponent.getComponentType()) != null;
        var hidden = chunk.getComponent(index, hiddenHeldItems);
        boolean wasHidden = hidden != null;
        if (!hide && !wasHidden) return;
        boolean visibilityChanged = hide != wasHidden;
        var visible = chunk.getComponent(index, EntityTrackerSystems.Visible.getComponentType());
        var utility = chunk.getComponent(index, InventoryComponent.Utility.getComponentType());

        // Inventory packets can equip a pickup locally without a slot change or a self-tracker update.
        boolean refreshHands = false;
        if (hide) {
            if (hidden == null) {
                hidden = new HiddenHeldItems();
                commands.addComponent(rider, hiddenHeldItems, hidden);
            }
            var right = InventoryComponent.getItemInHand(commands, rider);
            var left = utility == null ? null : utility.getActiveItem();
            refreshHands = hidden.refreshHands(right == null ? null : right.getItemId(),
                    left == null ? null : left.getItemId(), dt);
        } else {
            commands.removeComponent(rider, hiddenHeldItems);
        }

        if (visibilityChanged || refreshHands) {
            var equipment = InventoryUtils.createEquipmentUpdate(rider, commands,
                    chunk.getComponent(index, PlayerSettings.getComponentType()),
                    chunk.getComponent(index, InventoryComponent.Armor.getComponentType()), utility);
            if (hide) {
                hideHeldItems(equipment);
            }
            if (visibilityChanged && visible != null) {
                for (var viewer : visible.visibleTo.values()) {
                    viewer.queueUpdate(rider, equipment);
                }
            }
            if (!visibilityChanged || visible == null || !visible.visibleTo.containsKey(rider)) {
                player.getPacketHandler().writeNoCache(new EntityUpdates(null,
                        new EntityUpdate[]{new EntityUpdate(networkId.getId(), null,
                                new ComponentUpdate[]{equipment.clone()})}));
            }
        }

        if (hide && visible != null) {
            // Equipment changes and newly visible riders are queued by the vanilla inventory system.
            for (var viewer : visible.visibleTo.values()) {
                var queued = viewer.updates.get(rider);
                var updates = queued == null ? null : queued.toUpdatesArray();
                if (updates != null) {
                    for (var update : updates) {
                        if (update instanceof EquipmentUpdate equipment) {
                            hideHeldItems(equipment);
                        }
                    }
                }
            }
        }
    }

    private static void hideHeldItems(EquipmentUpdate equipment) {
        equipment.rightHandItemId = BlockType.EMPTY_KEY;
        equipment.leftHandItemId = BlockType.EMPTY_KEY;
    }

    public static final class HiddenHeldItems implements Component<EntityStore> {
        private static final float REFRESH_DELAY = 0.15f;
        private String rightHand;
        private String leftHand;
        private float refreshIn;

        boolean refreshHands(String right, String left, float dt) {
            if (!Objects.equals(rightHand, right) || !Objects.equals(leftHand, left)) {
                rightHand = right;
                leftHand = left;
                // Reassert the mask once after the client has processed the pickup.
                refreshIn = right == null && left == null ? 0 : REFRESH_DELAY;
                return true;
            }
            if (refreshIn <= 0) return false;
            refreshIn -= dt;
            return refreshIn <= 0;
        }

        @Override
        @SuppressWarnings("MethodDoesntCallSuperMethod")
        public HiddenHeldItems clone() {
            var copy = new HiddenHeldItems();
            copy.rightHand = rightHand;
            copy.leftHand = leftHand;
            copy.refreshIn = refreshIn;
            return copy;
        }
    }
}
