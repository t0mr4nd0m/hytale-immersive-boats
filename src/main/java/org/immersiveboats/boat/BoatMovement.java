package org.immersiveboats.boat;

enum BoatMovement {
    NONE, STEP, DRIVE, COAST, DRIFT_WITH_IMPACTS, AIR;

    static BoatMovement piloted(boolean serverDriven, boolean nativeNpcHit, boolean steppingAshore,
                                boolean landDriveBlocked, boolean canGlide, BoatHull.Support support) {
        if (!serverDriven || nativeNpcHit) {
            return NONE;
        }
        if (steppingAshore) {
            return STEP;
        }
        if (!landDriveBlocked && canGlide) {
            return DRIVE;
        }
        return support == BoatHull.Support.NONE ? AIR : NONE;
    }

    static BoatMovement unpiloted(boolean steppingAshore, boolean coastingOnLand,
                                  boolean canGlide, boolean iceMomentum) {
        if (steppingAshore) {
            return STEP;
        }
        if (coastingOnLand) {
            return COAST;
        }
        if (canGlide) {
            return DRIFT_WITH_IMPACTS;
        }
        return iceMomentum ? AIR : NONE;
    }
}
