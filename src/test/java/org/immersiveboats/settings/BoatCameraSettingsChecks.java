package org.immersiveboats.settings;

import java.io.IOException;
import java.nio.file.Files;
import java.util.UUID;

public final class BoatCameraSettingsChecks {
    private BoatCameraSettingsChecks() {}

    public static void run() throws IOException {
        var root = Files.createTempDirectory("boat-camera");
        var player = UUID.randomUUID();
        var directory = Files.createDirectory(root.resolve("players"));
        var file = directory.resolve(player + ".properties");
        try {
            Files.writeString(file, "foam-opacity=50\nland-interaction=board\nhide-driver-held-items=false\n");
            var settings = new BoatPlayerSettings(root);
            settings.load();
            if (!settings.get(player).equals(new BoatPlayerSettings.Values(50, LandInteraction.BOARD, false, true, 50, true))) {
                throw new AssertionError("Older preferences must enable the boat camera without changing other settings.");
            }
            var disabled = new BoatPlayerSettings.Values(50, LandInteraction.BOARD, false, false, 75, false);
            settings.save(player, disabled);
            var reloaded = new BoatPlayerSettings(root);
            reloaded.load();
            var other = reloaded.get(UUID.randomUUID());
            if (!reloaded.get(player).equals(disabled) || !other.autoBoatCamera()
                    || !other.groundOarEffects() || other.trailOpacity() != 50 || other.opacity() != 100) {
                throw new AssertionError("Camera and trail preferences must persist independently per player.");
            }
            System.out.println("Passed boat camera release and preference scenarios.");
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(directory);
            Files.deleteIfExists(root);
        }
    }
}
