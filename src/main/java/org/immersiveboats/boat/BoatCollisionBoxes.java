package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.interactions.SpawnBoatInteraction;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.server.core.modules.collision.CollisionResult;

/** Local geometry for one boat while its bounds and heading remain unchanged. */
final class BoatCollisionBoxes {
    private final Box bounds;
    final float yaw;
    final BoatHull hull;
    private Box[] boxes;
    private boolean raised;
    private CollisionResult cachedDrift;
    private boolean driftRaised;

    BoatCollisionBoxes(Box bounds, float yaw) {
        this.bounds = bounds;
        this.yaw = yaw;
        hull = BoatHull.forBoat(bounds, yaw);
    }

    BoatCollisionBoxes turned(float nextYaw) {
        return new BoatCollisionBoxes(bounds, nextYaw);
    }

    CollisionResult beginDrift(boolean clearSupportOverlap) {
        // Other probes call full() between drifts, so compare the two drift heights directly.
        var result = driftRaised == clearSupportOverlap ? cachedDrift : null;
        cachedDrift = null;
        driftRaised = clearSupportOverlap;
        if (result == null) result = new CollisionResult();
        result.getConfig().setCollideWithDamageBlocks(false);
        return result;
    }

    void finishDrift(CollisionResult result, boolean hadContact) {
        // reset() clears the hit lists but leaves slide state on the result.
        if (hadContact) return;
        result.reset();
        result.getConfig().clear();
        cachedDrift = result;
    }

    Box[] full() {
        return boxes(false);
    }

    // Borrowed until the next query. Always derive clearance from the original keel.
    Box[] boxes(boolean clearSupportOverlap) {
        if (boxes == null) {
            boxes = SpawnBoatInteraction.getHullCollisionBoxes(bounds, yaw);
        }
        if (raised != clearSupportOverlap) {
            double bottom = clearSupportOverlap ? hull.bottom() + BoatHull.ICE_CONTACT_TOLERANCE : hull.bottom();
            for (var box : boxes) {
                box.min.y = bottom;
            }
            raised = clearSupportOverlap;
        }
        return boxes;
    }
}
