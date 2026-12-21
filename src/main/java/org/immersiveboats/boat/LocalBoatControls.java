package org.immersiveboats.boat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hypixel.hytale.protocol.InputActionConfig;
import com.hypixel.hytale.protocol.InputKey;
import com.hypixel.hytale.protocol.InputKeyModifiers;
import com.hypixel.hytale.protocol.UpdateType;
import com.hypixel.hytale.protocol.packets.assets.UpdateInputActionConfigs;
import com.hypixel.hytale.server.core.Constants;
import com.hypixel.hytale.server.core.asset.type.inputaction.InputActionDefinition;
import com.hypixel.hytale.server.core.modules.singleplayer.SingleplayerModule;
import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import org.immersiveboats.settings.BoatPhysicsSettings;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

public final class LocalBoatControls {
    private static final Map<String, String> ACTIONS = Map.of(
            "MoveForwards", "ImmersiveBoats_BoatForward",
            "MoveBackwards", "ImmersiveBoats_BoatReverse",
            "StrafeLeft", "ImmersiveBoats_BoatLeft",
            "StrafeRight", "ImmersiveBoats_BoatRight",
            "Sprint", "ImmersiveBoats_BoatSprint");

    private final InputSettings settings;
    private final BoatPhysicsSettings physics;
    private PlayerRef owner;
    private Map<Integer, InputActionConfig> sent = Map.of();

    private LocalBoatControls(Path settings, BoatPhysicsSettings physics) {
        this.settings = new InputSettings(settings);
        this.physics = physics;
    }

    public static void start(JavaPlugin plugin, BoatPhysicsSettings physics) {
        if (!Constants.SINGLEPLAYER || SingleplayerModule.getUuid() == null) {
            return;
        }
        var candidates = settingsFiles(System.getProperty("os.name"), Path.of(System.getProperty("user.home")),
                System.getenv(), Path.of("").toAbsolutePath());
        if (!candidates.isEmpty()) {
            var settings = candidates.stream().filter(Files::isRegularFile).findFirst().orElse(candidates.getFirst());
            var sync = new LocalBoatControls(settings, physics);
            plugin.getTaskRegistry().scheduleWithFixedDelay(sync::update, 1, 1, TimeUnit.SECONDS);
        }
    }

    static List<Path> settingsFiles(String osName, Path home, Map<String, String> environment, Path worldDirectory) {
        var saves = worldDirectory.getParent();
        if (saves != null && saves.getParent() != null && "Saves".equalsIgnoreCase(saves.getFileName().toString())) {
            // The local server runs from its world directory. This also covers other patchlines.
            return List.of(saves.getParent().resolve("Settings.json"));
        }

        String os = osName.toLowerCase(Locale.ROOT);
        if (os.startsWith("windows")) {
            String appData = environment.get("APPDATA");
            if (appData == null || appData.isBlank()) {
                return List.of();
            }
            return List.of(Path.of(appData, "Hytale", "UserData", "Settings.json"));
        }
        if (os.startsWith("mac") || os.equals("darwin")) {
            return List.of(home.resolve("Library/Application Support/Hytale/UserData/Settings.json"));
        }
        if (os.startsWith("linux")) {
            var candidates = new ArrayList<Path>();
            String xdgDataHome = environment.get("XDG_DATA_HOME");
            if (xdgDataHome != null && !xdgDataHome.isBlank()) {
                var dataHome = Path.of(xdgDataHome);
                if (dataHome.isAbsolute()) {
                    candidates.add(dataHome.resolve("Hytale/UserData/Settings.json"));
                }
            }
            candidates.add(home.resolve(".local/share/Hytale/UserData/Settings.json"));
            candidates.add(home.resolve(".var/app/com.hypixel.HytaleLauncher/data/Hytale/UserData/Settings.json"));
            return candidates;
        }
        return List.of();
    }

    // Only the scheduled update accesses this cache. Asset definitions can change independently.
    static final class InputSettings {
        private final Path path;
        private BasicFileAttributes cachedFile;
        private JsonObject cachedInputs;

        InputSettings(Path path) {
            this.path = path;
        }

        private static boolean sameFileVersion(BasicFileAttributes a, BasicFileAttributes b) {
            return a.size() == b.size() && a.lastModifiedTime().equals(b.lastModifiedTime())
                    && a.creationTime().equals(b.creationTime()) && Objects.equals(a.fileKey(), b.fileKey());
        }

        @Nullable
        JsonObject read(boolean forceReload) {
            try {
                var before = Files.readAttributes(path, BasicFileAttributes.class);
                if (!forceReload && cachedFile != null && sameFileVersion(cachedFile, before)) return cachedInputs;
                cachedFile = null;
                JsonObject inputs;
                try (var reader = Files.newBufferedReader(path)) {
                    inputs = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("InputActions");
                }
                if (inputs == null || !sameFileVersion(before, Files.readAttributes(path, BasicFileAttributes.class))) {
                    return null;
                }
                cachedInputs = inputs;
                cachedFile = before;
                return inputs;
            } catch (IOException | RuntimeException ignored) {
                // The client may still be writing the file. Keep the current bindings and retry.
                cachedFile = null;
                return null;
            }
        }
    }

    private void update() {
        var client = Universe.get().getPlayer(SingleplayerModule.getUuid());
        var ref = client == null ? null : client.getReference();
        if (ref == null || !ref.isValid() || !physics.state().enabled()) {
            owner = null;
            sent = Map.of();
            return;
        }

        var inputs = settings.read(client != owner);
        if (inputs == null) {
            return;
        }

        var assets = InputActionDefinition.getAssetMap();
        var current = new Int2ObjectOpenHashMap<InputActionConfig>();
        var changed = new Int2ObjectOpenHashMap<InputActionConfig>();
        for (var action : ACTIONS.entrySet()) {
            var definition = assets.getAsset(action.getValue());
            if (definition == null || definition.isUnknown()) {
                continue;
            }
            int index = assets.getIndex(action.getValue());
            var config = definition.toPacket();
            config.packName = "Immersive Boats";
            var binding = inputs.get(action.getKey());
            if (binding != null && binding.isJsonObject()) {
                applyKeyboardBinding(config, binding.getAsJsonObject());
            }
            current.put(index, config);
            if (client != owner || !config.equals(sent.get(index))) {
                changed.put(index, config);
            }
        }
        if (!changed.isEmpty()) {
            client.getPacketHandler().writeNoCache(
                    new UpdateInputActionConfigs(UpdateType.AddOrUpdate, assets.getNextIndex(), changed));
        }
        owner = client;
        sent = current;
    }

    static void applyKeyboardBinding(InputActionConfig config, JsonObject action) {
        var bindings = action.get("Bindings");
        if (bindings == null || !bindings.isJsonArray()) {
            return;
        }
        for (var entry : bindings.getAsJsonArray()) {
            if (!entry.isJsonObject() || number(entry.getAsJsonObject(), "SourceType", -1) != 0) {
                continue;
            }
            var key = entry.getAsJsonObject();
            int scancode = number(key, "Scancode", -1);
            InputKey symbolicKey = scancode >= 0 ? physicalKey(scancode) : logicalKey(number(key, "Keycode", -1));
            int modifiers = number(key, "RequiredModifiers", 0);
            if (symbolicKey != null && (modifiers & ~InputKeyModifiers.ALL) == 0) {
                config.scancode = scancode >= 0 ? symbolicKey : null;
                config.keycode = scancode < 0 ? symbolicKey : null;
                config.modifiers = (byte) modifiers;
                return;
            }
        }
        config.scancode = null;
        config.keycode = null;
        config.modifiers = InputKeyModifiers.None;
    }

    private static int number(JsonObject object, String property, int fallback) {
        var value = object.get(property);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()
                ? value.getAsInt() : fallback;
    }

    private static InputKey logicalKey(int code) {
        if (code >= 0 && (code & 0x40000000) != 0) {
            return physicalKey(code & 0x3fffffff);
        }
        if (code >= 'a' && code <= 'z') {
            return InputKey.fromValue(code - 'a');
        }
        if (code >= 'A' && code <= 'Z') {
            return InputKey.fromValue(code - 'A');
        }
        if (code >= '1' && code <= '9') {
            return InputKey.fromValue(InputKey.Number1.getValue() + code - '1');
        }
        return switch (code) {
            case '0' -> InputKey.Number0;
            case ' ' -> InputKey.Space;
            case '\r' -> InputKey.Return;
            case '\t' -> InputKey.Tab;
            case '\b' -> InputKey.Backspace;
            case '-' -> InputKey.Minus;
            case '=' -> InputKey.Equals;
            case '[' -> InputKey.LeftBracket;
            case ']' -> InputKey.RightBracket;
            case '\\' -> InputKey.Backslash;
            case ';' -> InputKey.Semicolon;
            case '\'' -> InputKey.Apostrophe;
            case ',' -> InputKey.Comma;
            case '.' -> InputKey.Period;
            default -> null;
        };
    }

    private static InputKey physicalKey(int code) {
        if (code >= 4 && code <= 29) {
            return InputKey.fromValue(code - 4);
        }
        if (code >= 30 && code <= 39) {
            return InputKey.fromValue(InputKey.Number1.getValue() + code - 30);
        }
        if (code >= 58 && code <= 69) {
            return InputKey.fromValue(InputKey.F1.getValue() + code - 58);
        }
        if (code >= 73 && code <= 99) {
            return InputKey.fromValue(InputKey.Insert.getValue() + code - 73);
        }
        if (code >= 224 && code <= 231) {
            return InputKey.fromValue(InputKey.LCtrl.getValue() + code - 224);
        }
        return switch (code) {
            case 40 -> InputKey.Return;
            case 42 -> InputKey.Backspace;
            case 43 -> InputKey.Tab;
            case 44 -> InputKey.Space;
            case 45 -> InputKey.Minus;
            case 46 -> InputKey.Equals;
            case 47 -> InputKey.LeftBracket;
            case 48 -> InputKey.RightBracket;
            case 49 -> InputKey.Backslash;
            case 51 -> InputKey.Semicolon;
            case 52 -> InputKey.Apostrophe;
            case 54 -> InputKey.Comma;
            case 55 -> InputKey.Period;
            case 57 -> InputKey.CapsLock;
            default -> null;
        };
    }
}
