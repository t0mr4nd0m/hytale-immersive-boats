package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.vehicle.BoatConstants;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.joml.Vector3d;

import java.util.function.Supplier;

final class BoatEnvironment {
    private final BoatFluidReader fluids;
    private final CommandBuffer<EntityStore> commands;
    private final BoatHull hull;
    private final Vector3d position;
    private final Box bounds;
    private final float yaw;
    private final double centerX;
    private final double centerZ;
    private final double hullBottom;

    BoatEnvironment(BoatFluidReader fluids, CommandBuffer<EntityStore> commands, BoatHull hull,
                    Vector3d position, Box bounds, float yaw) {
        this.fluids = fluids;
        this.commands = commands;
        this.hull = hull;
        this.position = position;
        this.bounds = bounds;
        this.yaw = yaw;
        centerX = hull.worldX(position, hull.x(), hull.z());
        centerZ = hull.worldZ(position, hull.x(), hull.z());
        hullBottom = position.y + hull.bottom();
    }

    BoatWaterSurface.Surface sampleSurface(boolean buoyantOnly) {
        return BoatWaterSurface.sample(fluids, centerX, hullBottom, centerZ, buoyantOnly);
    }

    Contact observe(BoatWaterSurface.Surface surface, boolean serverDriver, boolean checkIceHeight, boolean iceEnabled,
                    boolean checkSupport, boolean checkDrySupport) {
        return classify(surface.height(), hullBottom, serverDriver, checkIceHeight, iceEnabled,
                checkSupport, checkDrySupport, this::supportBelow);
    }

    static Contact classify(double surface, double bottom, boolean serverDriver, boolean checkIceHeight,
                            boolean iceEnabled, boolean checkSupport, boolean checkDrySupport,
                            Supplier<BoatHull.Support> probeSupport) {
        boolean afloat = !Double.isNaN(surface) && (!serverDriver || isBuoyant(surface, bottom));
        boolean atIceHeight = checkIceHeight && bottom >= surface - BoatHull.ICE_CONTACT_TOLERANCE;
        var support = checkSupport || (!afloat && checkDrySupport) || (iceEnabled && atIceHeight)
                ? probeSupport.get() : BoatHull.Support.NONE;
        if (iceEnabled && support == BoatHull.Support.ICE) {
            afloat = false;
        }
        return new Contact(surface, afloat, support);
    }

    boolean hasBuoyantWater(boolean serverDriver, Contact contact) {
        double surface = serverDriver ? contact.waterSurface()
                : BoatWaterSurface.find(fluids, centerX, hullBottom, centerZ, true);
        return !(Double.isNaN(surface) || hullBottom - surface > BoatConstants.SURFACE_PROBE_DEPTH);
    }

    private static boolean isBuoyant(double surface, double bottom) {
        return !Double.isNaN(surface) && bottom - surface <= BoatConstants.SURFACE_PROBE_DEPTH;
    }

    boolean touchesCurrent() {
        return BoatWaterSurface.touchesFlowingWater(fluids, centerX, hullBottom, centerZ);
    }

    boolean hullTouchesWater() {
        return hull.touchesWater(fluids, position, false);
    }

    BoatHull.Support supportBelow() {
        return BoatHull.supportBelow(commands, position, bounds, yaw);
    }

    record Contact(double waterSurface, boolean afloat, BoatHull.Support support) {}
}
