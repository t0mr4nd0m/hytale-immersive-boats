package org.immersiveboats.boat;

import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.RefChangeSystem;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.teleport.Teleport;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

public final class BoatTeleportSystem extends RefChangeSystem<EntityStore, Teleport> {
    private final ComponentType<EntityStore, BoatInertiaSystem.Inertia> inertia;
    private final ComponentType<EntityStore, TransformComponent> transform;
    private final ComponentType<EntityStore, Teleport> teleport;
    private final Query<EntityStore> query;

    public BoatTeleportSystem(ComponentType<EntityStore, BoatInertiaSystem.Inertia> inertia) {
        this(inertia, TransformComponent.getComponentType(), Teleport.getComponentType());
    }

    BoatTeleportSystem(ComponentType<EntityStore, BoatInertiaSystem.Inertia> inertia,
                       ComponentType<EntityStore, TransformComponent> transform,
                       ComponentType<EntityStore, Teleport> teleport) {
        this.inertia = inertia;
        this.transform = transform;
        this.teleport = teleport;
        this.query = Query.and(inertia, transform);
    }

    @Override
    @Nonnull
    public ComponentType<EntityStore, Teleport> componentType() {
        return teleport;
    }

    @Override
    @Nonnull
    public Query<EntityStore> getQuery() {
        return query;
    }

    @Override
    public void onComponentAdded(@Nonnull Ref<EntityStore> ref, @Nonnull Teleport component,
                                 @Nonnull Store<EntityStore> store, @Nonnull CommandBuffer<EntityStore> commands) {
    }

    @Override
    public void onComponentSet(@Nonnull Ref<EntityStore> ref, @Nullable Teleport previous, @Nonnull Teleport component,
                               @Nonnull Store<EntityStore> store, @Nonnull CommandBuffer<EntityStore> commands) {
    }

    @Override
    public void onComponentRemoved(@Nonnull Ref<EntityStore> ref, @Nonnull Teleport component,
                                   @Nonnull Store<EntityStore> store, @Nonnull CommandBuffer<EntityStore> commands) {
        // Hytale consumes the Teleport component after updating the boat's transform.
        var state = store.getComponent(ref, inertia);
        var pose = store.getComponent(ref, transform);
        if (state != null && pose != null) {
            state.resetAfterTeleport(pose.getPosition());
        }
    }
}
