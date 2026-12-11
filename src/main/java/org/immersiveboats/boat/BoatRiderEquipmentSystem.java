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
import com.hypixel.hytale.server.core.modules.entity.player.PlayerSettings;
import com.hypixel.hytale.server.core.modules.entity.tracker.EntityTrackerSystems;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;

import org.immersiveboats.settings.BoatPlayerSettings;

import javax.annotation.Nonnull;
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
        return Set.of(new SystemDependency<>(Order.AFTER, InventorySystems.SyncEquipmentSystem.class));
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
        boolean wasHidden = chunk.getComponent(index, hiddenHeldItems) != null;
        var visible = chunk.getComponent(index, EntityTrackerSystems.Visible.getComponentType());

        if (hide != wasHidden) {
            if (hide) {
                commands.addComponent(rider, hiddenHeldItems, new HiddenHeldItems());
            } else {
                commands.removeComponent(rider, hiddenHeldItems);
            }
            var equipment = InventoryUtils.createEquipmentUpdate(rider, commands,
                    chunk.getComponent(index, PlayerSettings.getComponentType()),
                    chunk.getComponent(index, InventoryComponent.Armor.getComponentType()),
                    chunk.getComponent(index, InventoryComponent.Utility.getComponentType()));
            if (hide) {
                hideHeldItems(equipment);
            }
            if (visible != null) {
                for (var viewer : visible.visibleTo.values()) {
                    viewer.queueUpdate(rider, equipment);
                }
            }
            if (visible == null || !visible.visibleTo.containsKey(rider)) {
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
        @Override
        @SuppressWarnings("MethodDoesntCallSuperMethod")
        public HiddenHeldItems clone() {
            return new HiddenHeldItems();
        }
    }
}
