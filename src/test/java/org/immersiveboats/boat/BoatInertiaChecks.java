package org.immersiveboats.boat;

import com.hypixel.hytale.math.shape.Box;
import org.joml.Vector3d;

public final class BoatInertiaChecks {
    static void main() {
        var result = new Vector3d();
        BoatInertiaSystem.sampleVelocity(new Vector3d(), new Vector3d(0.2, 0.1, -0.1), 0.05, result);
        expect("dismount momentum follows horizontal travel", new Vector3d(4, 0, -2), result);
        BoatInertiaSystem.sampleVelocity(new Vector3d(), new Vector3d(8, 0, 0), 0.05, result);
        expect("teleport carries no momentum", new Vector3d(), result);

        var entity = BoatHull.of(new Box(-0.3, 0, -0.3, 0.3, 1.8, 0.3), 0);
        var boat = BoatHull.of(new Box(-0.9, 0, -1, 0.9, 0.5, 1), 0);
        var origin = new Vector3d();
        var incoming = new Vector3d(-1.45, 0, 0);
        var contact = new Vector3d(-1.25, 0, 0);
        BoatInertiaSystem.impact(entity, incoming, contact, boat, origin, origin, 0.1, false, result);
        expect("side impact pushes an empty boat", new Vector3d(1.1, 0, 0), result);
        BoatInertiaSystem.impact(entity, contact, incoming, boat, origin, origin, 0.1, false, result);
        expect("departing entity adds no impulse", origin, result);
        BoatInertiaSystem.impact(entity, incoming, contact, boat, origin, new Vector3d(2, 0, 0), 0.1,
                false, result);
        expect("entity traveling at the same speed adds no impulse", origin, result);
        BoatInertiaSystem.impact(boat, new Vector3d(0, 0, -2.3), new Vector3d(0, 0, -2.1), boat, origin,
                origin, 0.1, true, result);
        expect("boat-to-boat impact transfers momentum", new Vector3d(0, 0, 1.6), result);
        System.out.println("Passed 6 boat inertia and impact cases.");
    }

    private static void expect(String scenario, Vector3d expected, Vector3d actual) {
        if (!expected.equals(actual, 1e-9)) {
            throw new AssertionError(scenario + ": expected " + expected + ", got " + actual);
        }
    }
}
