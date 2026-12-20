package org.immersiveboats.boat;

import com.hypixel.hytale.builtin.mounts.interactions.SpawnBoatInteraction;
import com.hypixel.hytale.math.shape.Box;

/** Local geometry for one boat while its bounds and heading remain unchanged. */
final class BoatCollisionBoxes {
    private final Box bounds;
    final float yaw;
    final BoatHull hull;
    private Box[] boxes;
    private boolean raised;

    BoatCollisionBoxes(Box bounds, float yaw) {
        this.bounds = bounds;
        this.yaw = yaw;
        hull = BoatHull.forBoat(bounds, yaw);
    }

    BoatCollisionBoxes turned(float nextYaw) {
        return new BoatCollisionBoxes(bounds, nextYaw);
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
