package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.vehicle.BoatConstants;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.joml.Vector3d;

import java.util.function.Supplier;

final class BoatEnvironment implements AutoCloseable {
    private static final ThreadLocal<BoatEnvironment> LOCAL = ThreadLocal.withInitial(BoatEnvironment::new);
    private BoatFluidReader fluids;
    private CommandBuffer<EntityStore> commands;
    private Vector3d position;
    private BoatCollisionBoxes collisionBoxes;
    private double centerX;
    private double centerZ;
    private double hullBottom;

    private BoatEnvironment() {}

    static BoatEnvironment acquire(BoatFluidReader fluids, CommandBuffer<EntityStore> commands) {
        var environment = LOCAL.get();
        // A nested update must leave the outer boat's probes intact.
        if (environment.fluids != null) environment = new BoatEnvironment();
        environment.fluids = fluids;
        environment.commands = commands;
        return environment;
    }

    @Override
    public void close() {
        fluids = null;
        commands = null;
        position = null;
        collisionBoxes = null;
    }

    void prepare(Vector3d position, BoatCollisionBoxes collisionBoxes) {
        var hull = collisionBoxes.hull;
        this.position = position;
        this.collisionBoxes = collisionBoxes;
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

    static boolean isBuoyant(double surface, double bottom) {
        return !Double.isNaN(surface) && bottom - surface <= BoatConstants.SURFACE_PROBE_DEPTH;
    }

    boolean touchesCurrent() {
        return BoatWaterSurface.touchesFlowingWater(fluids, centerX, hullBottom, centerZ);
    }

    boolean hullTouchesWater() {
        return collisionBoxes.hull.touchesWater(fluids, position, false);
    }

    BoatHull.Support supportBelow() {
        return BoatHull.supportBelow(commands, position, collisionBoxes.full());
    }

    record Contact(double waterSurface, boolean afloat, BoatHull.Support support) {}
}
