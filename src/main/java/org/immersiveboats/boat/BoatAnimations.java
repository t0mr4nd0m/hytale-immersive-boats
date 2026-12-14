package org.immersiveboats.boat;

import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.protocol.AnimationSlot;
import com.hypixel.hytale.protocol.packets.entities.PlayAnimation;
import com.hypixel.hytale.server.core.entity.AnimationUtils;
import com.hypixel.hytale.server.core.entity.movement.MovementStatesComponent;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;

import java.util.Objects;
import java.util.function.BiConsumer;

final class BoatAnimations {
    private String boatAnimation;
    private String riderAnimation;

    boolean hasBoatAnimation() {
        return boatAnimation != null;
    }

    BoatAnimations copy() {
        var copy = new BoatAnimations();
        copy.boatAnimation = boatAnimation;
        copy.riderAnimation = riderAnimation;
        return copy;
    }

    void clear(CommandBuffer<EntityStore> commands, Ref<EntityStore> boat, Ref<EntityStore> serverDriver) {
        updateBoatAnimation(commands, boat, null);
        updateRiderAnimation(serverDriver, null, null, (rider, animation) -> sendRiderAnimation(commands, rider, animation));
    }

    void update(CommandBuffer<EntityStore> commands, Ref<EntityStore> boat, Ref<EntityStore> driver,
                Ref<EntityStore> serverDriver, boolean dismountDriver, boolean wantsServerControl,
                boolean serverDriven, boolean grounded, boolean iceEnabled, boolean piloted,
                int throttle, int turn, boolean sprinting, boolean floatingIdle) {
        // Wait for the new controller before replacing the native animation.
        String riderAnimation = null;
        if (dismountDriver) {
            updateBoatAnimation(commands, boat, null);
        } else if (!wantsServerControl || serverDriven) {
            boolean animate = serverDriven || (iceEnabled && grounded
                    && (piloted || hasBoatAnimation() || serverDriver != null));
            String animation = rowingAnimation(throttle, turn, sprinting);
            if (floatingIdle && "Idle".equals(animation)) {
                animation = "FloatIdle";
            }
            updateBoatAnimation(commands, boat, animate ? animation : null);
            if (serverDriven) {
                riderAnimation = riderRowingAnimation(animation);
            }
        }
        updateRiderAnimation(serverDriver, riderAnimation == null ? null : driver, riderAnimation,
                (rider, animation) -> sendRiderAnimation(commands, rider, animation));
    }

    static String rowingAnimation(int throttle, int turn, boolean sprinting) {
        String direction = throttle > 0 ? (sprinting ? "RowForwardFast" : "RowForward")
                : throttle < 0 ? "RowBackward" : "Row";
        if (turn < 0) {
            return direction + "TurnRight";
        }
        if (turn > 0) {
            return direction + "TurnLeft";
        }
        return throttle == 0 ? "Idle" : direction;
    }

    static String riderRowingAnimation(String boatAnimation) {
        return switch (boatAnimation) {
            case "Idle" -> "RowIdleGround";
            case "FloatIdle" -> "RowIdle";
            default -> boatAnimation;
        };
    }

    void updateRiderAnimation(Ref<EntityStore> serverDriver,
                                             Ref<EntityStore> rider, String animation, BiConsumer<Ref<EntityStore>, String> send) {
        if (Objects.equals(serverDriver, rider) && Objects.equals(riderAnimation, animation)) {
            return;
        }
        if (riderAnimation != null && !Objects.equals(serverDriver, rider)) {
            send.accept(serverDriver, null);
        }
        if (rider != null) {
            send.accept(rider, animation);
        }
        riderAnimation = animation;
    }

    private static void sendRiderAnimation(CommandBuffer<EntityStore> commands, Ref<EntityStore> rider,
                                           String animation) {
        if (rider == null || !rider.isValid()) {
            return;
        }
        var player = commands.getComponent(rider, PlayerRef.getComponentType());
        var networkId = commands.getComponent(rider, NetworkId.getComponentType());
        if (player == null || networkId == null) {
            return;
        }
        // The passenger controller owns the rider's Movement slot.
        var slot = AnimationSlot.ServerAction;
        if (animation == null) {
            AnimationUtils.stopAnimation(rider, slot, commands);
        } else {
            AnimationUtils.playAnimation(rider, slot, animation, commands);
        }
        // The rider's own client need not track its player as a visible entity.
        player.getPacketHandler().writeNoCache(new PlayAnimation(networkId.getId(), null, animation, slot));
    }

    void updateBoatAnimation(CommandBuffer<EntityStore> commands, Ref<EntityStore> boat,
                                            String animation) {
        if (Objects.equals(boatAnimation, animation)) {
            return;
        }
        if (animation == null) {
            AnimationUtils.stopAnimation(boat, AnimationSlot.Movement, commands);
        } else {
            if ("Idle".equals(animation)) {
                BoatControllerHandoff.clearRowing(commands.getComponent(boat, MovementStatesComponent.getComponentType()));
            }
            AnimationUtils.playAnimation(boat, AnimationSlot.Movement, animation, commands);
        }
        boatAnimation = animation;
    }
}
