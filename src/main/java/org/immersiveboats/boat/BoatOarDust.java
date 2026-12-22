package org.immersiveboats.boat;

import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.protocol.Color;
import com.hypixel.hytale.server.core.universe.world.ParticleUtil;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.joml.Vector3d;

import java.util.List;

final class BoatOarDust {
    // Soil_Grass uses a nearly white particle color before biome tinting.
    private static final Color GRASS_TINT = new Color((byte) 0x67, (byte) 0xb6, (byte) 0x2d);

    private BoatOarDust() {}

    static void emit(CommandBuffer<EntityStore> commands, BoatFluidReader terrain, BoatHull hull,
                     Vector3d position, int throttle, int turn, List<Ref<EntityStore>> viewers) {
        double lateral = hull.halfWidth() * 1.7;
        double reach = hull.halfLength() * 0.3;
        emitBlade(commands, terrain, hull, position, lateral, reach * (throttle == 0 ? -turn : throttle), viewers);
        emitBlade(commands, terrain, hull, position, -lateral, reach * (throttle == 0 ? turn : throttle), viewers);
    }

    private static void emitBlade(CommandBuffer<EntityStore> commands, BoatFluidReader terrain, BoatHull hull,
                                  Vector3d position, double lateral, double reach, List<Ref<EntityStore>> viewers) {
        double x = hull.worldX(position, lateral, reach);
        double z = hull.worldZ(position, lateral, reach);
        double keel = position.y + hull.bottom();
        int bx = (int) Math.floor(x);
        int by = (int) Math.floor(keel - BoatGroundTrail.TOLERANCE);
        int bz = (int) Math.floor(z);
        var block = terrain.trailBlock(bx, by, bz);
        if (block == null) return;
        // Ice sheds chips at the blade but never takes a hull imprint.
        boolean ice = "Ice".equals(block.getGroup());
        double top = ice ? by + 1.0 : BoatGroundTrail.surface(by, keel, block.getGroup(),
                block.getBlockSoundSetId(), block.getHitboxType());
        if (ice && (!"Full".equals(block.getHitboxType()) || Math.abs(top - keel) > BoatGroundTrail.TOLERANCE)) return;
        double surface = terrain.exposedSurface(bx, bz, top);
        if (Double.isNaN(surface)) return;
        String effect = switch (block.getGroup()) {
            case "Ice" -> "Block_Break_Ice";
            case "Dirt" -> "ImmersiveBoats_Oar_Dirt";
            case "Grass" -> "ImmersiveBoats_Oar_Grass";
            case "Mud" -> "ImmersiveBoats_Oar_Mud";
            case "Sand" -> "Block_Land_Sand_Soft";
            case "Snow" -> "ImmersiveBoats_Oar_Snow";
            case null, default -> null;
        };
        if (effect == null) return;
        var tint = switch (block.getGroup()) {
            case "Grass" -> GRASS_TINT;
            case "Mud" -> null; // The splash texture already contains the mud color.
            default -> block.getParticleColor();
        };
        ParticleUtil.spawnParticleEffect(effect, x, surface, z, 0, 0, 0, ice ? 0.55f : 1f, tint, null, viewers, commands);
    }
}
