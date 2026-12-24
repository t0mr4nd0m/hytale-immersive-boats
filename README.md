<img src="assets/header.png" alt="Immersive Boats"/>

Immersive Boats adds momentum, collisions and surface-specific handling to Hytale’s boats. Row through wet mud, slide across ice, or pick up a stranded boat with a single interaction.

By T0m.R4nD0m / [t0mr4nd0m@gmail.com](mailto:t0mr4nd0m@gmail.com)

![Platform](https://img.shields.io/badge/platform-Hytale-purple)
![GitHub release](https://img.shields.io/github/v/release/T0mR4nD0m/hytale-immersive-boats)
![GitHub last commit](https://img.shields.io/github/last-commit/T0mR4nD0m/hytale-immersive-boats)
![GitHub repo size](https://img.shields.io/github/repo-size/T0mR4nD0m/hytale-immersive-boats)
![Java](https://img.shields.io/badge/java-25-orange)
![Build](https://img.shields.io/badge/build-maven-green)
![License](https://img.shields.io/github/license/T0mR4nD0m/hytale-immersive-boats)

---

## ⭐ Key features

### One-Click Pickup
- Forget hitting your boat until it breaks — Interact with an empty, stranded boat to put it in your inventory. If your inventory is full, the boat drops as an item. You can change this behaviour in `/boat_settings`.

### Multi-Surface Movement
- Ice: Slide across frozen surfaces at high speeds, trading grip for much more demanding handling.
- Snow: Row without sprinting or spending stamina and glide briefly when you stop rowing.
- Land: Boats can be dragged across solid ground, though high friction makes movement slow and heavy.
- Mud: Push through thick mud, where heavy resistance slows your boat and makes steering sluggish.
- Tar: Struggle through thick, sticky tar that slows your boat to a crawl and makes every stroke feel heavy.
- Poison: Row at water speed by default.
- Slime: Paddle through dense, gooey slime that resists every stroke and makes steering a sluggish challenge.

### Enhanced Physics
- Collisions: Players, creatures and moving boats can push empty boats.
- Inertia & Momentum: Boats keep gliding and gradually slow down after the driver dismounts.
- Fall Ejection: When a boat falls from a great height, everyone aboard is thrown out.
- Ramming Impact: Hitting a creature with a boat at high speed can damage it and knock it down.
- Lava: Boats are not fireproof; placing or steering them into lava will set them ablaze with realistic burning effects until destroyed.

### VFX & Animations
- Dynamic Wake: Boats moving across water leave a foamy wake, even when drifting without a driver.
- Two-Handed Rowing: Rowing takes both hands, so whatever you’re holding gets tucked away in your pockets.
- Stranded Rowing: The rowing animation now plays even when your boat is stranded. At least everyone can now see how hard you’re trying!
- Ground trails: Boats leave two shallow tracks on grass, dirt, sand, snow and mud. They fade over two seconds without changing the terrain.
- Oar strokes kick up dirt, grass, sand, snow, mud or ice particles beneath the blades.

### Language Support

- The mod supports English and Spanish.

---

💡 Tip: Use `/boat_settings` to customize your experience.

---

## ⚡ Quick Start

### 1. Install the mod

- **Hytale Mod Manager (recommended)**
  1. Open Hytale and go to the **Mods** menu.
  2. Search for **Immersive Boats** and install it.
- **CurseForge App**
  1. Install the [CurseForge App](https://www.curseforge.com/download/app).
  2. Search for **Immersive Boats** and install it.
- **Manual installation**
  1. Download the latest `.jar` from the [Releases](https://github.com/t0mr4nd0m/hytale-immersive-boats/releases) page.
  2. Place it in the Hytale `Mods` folder for your operating system.

     | Operating system | Mods folder |
     | --- | --- |
     | Windows | `%APPDATA%\Hytale\UserData\Mods` |
     | Linux | `~/.local/share/Hytale/UserData/Mods` |
     | macOS | `~/Library/Application Support/Hytale/UserData/Mods` |

### 2. Enable the mod for your world

1. Right-click your world in Hytale.
2. Open the **Mods** menu.
3. Find **Immersive Boats** and enable it.

### 3. Play

- Start your world.

---

## ⚙️ Configuration

<img src="assets/config-player.png" alt="Player settings"/>

Open `/boat_settings` to change your preferences. Each player has their own settings.

| Player setting | Default | Property |
| --- | --- | --- |
| Interaction with stranded boats | PICK UP | `land-interaction` |
| Hide held items while driving | On | `hide-driver-held-items` |
| Third-person camera on boats | On | `auto-boat-camera` |
| Foam opacity | 100% | `foam-opacity` |
| Ground trail opacity | 50% | `ground-trail-opacity` |
| Show oar effects on land | On | `ground-oar-effects` |

**Interaction with stranded boats** applies to empty boats when the mod detects no way to move from the current surface.

| Player setting | What happens when you interact |
| --- | --- |
| **PICK UP**  | Collect the boat, or drop it if your inventory is full. |
| **DROP AS AN ITEM** | Drop the boat as an item in the world. |
| **BOARD** | Leave boarding to Hytale, even when stranded. |

>When land movement or ice movement are enabled, this setting will be ignored and player will board in each case. 

- **Restore defaults** resets the editable controls.
- **Save changes** applies them and closes the menu.
- Close the menu without saving to discard pending edits.

### Server settings

<img src="assets/config-server.png" alt="Server settings"/>

Editing server settings requires the `immersiveboats.settings.admin` permission. 

**Enable Immersive Boats physics** (`enhanced-physics`) is on by default. Turn it off to restore Hytale’s boat physics while keeping player preferences active.

#### FALLS

<img src="assets/config-server-falls.png" alt="Fall settings"/>

**Dismount on fall** (`dismount-on-fall`) ejects the driver and passengers after the boat falls the configured distance (`dismount-fall-height`, 0–8 blocks, default 8). A height of 0 ejects riders as soon as the fall begins. Turn off the switch to stay aboard.

#### COLLISIONS

<img src="assets/config-server-collisions.png" alt="Collisions settings"/>

| Setting | Effect | Server property |
| --- | --- | --- |
| Allow pushing boats | Players and other entities can push empty boats. NPCs also need NPC collisions enabled. | `entity-pushing` |
| Boat-to-boat collisions | A moving boat can push an empty boat on impact. | `boat-collisions` |
| NPC collisions | Boats collide with creatures. Turn this off to pass through them. | `npc-collisions` |
| Damage per impact | Set damage from 0 to 40 (default 8). At 0, collisions remain possible without damage or knockdown. | `npc-damage` |

To ram an NPC, enable **NPC collisions**, set damage above zero and sprint at 3 blocks per second or faster. Turning off NPC collisions preserves the configured damage.

#### FLUIDS

<img src="assets/config-server-fluids.png" alt="Fluids Settings"/>

| Setting | Effect | Server property |
| --- | --- | --- |
| Boat ignition in lava | Lava can set boats on fire regardless of their rowing speed. | `boats-burn-on-lava` |
| Fluid speed control | Apply the speeds below. Turn it off to let Hytale handle movement and keep the saved speeds. | `fluid-speed-control` |

Each speed ranges from **0% to 100%** of water speed. Set a speed to **0%** to disable rowing on that surface while fluid speed control is active.

| Surface | Default speed | Server property |
| --- | ---: | --- |
| Lava | 20% | `lava-speed-percent` |
| Red and green slime | 10% | `slime-speed-percent` |
| Tar and void tar | 25% | `tar-speed-percent` |
| Poison | 100% | `poison-speed-percent` |

At 100%, poison handles like water when turning at a bank or gliding off ice. Lower settings still limit rowing speed. If a boat rests on navigable ice at the edge of a disabled fluid, you can board it and move on the ice.

#### ICE MOVEMENT

<img src="assets/config-server-ice-movement.png" alt="Ice movement settings"/>

**Ice speed** (`ice-speed-percent`) sets the top speed from **0% to 200%** of water speed. The default is **167%**. The screenshot shows **100%**, which matches water speed. At 50% the boat travels at half water speed, and at 200% it travels twice as fast.

Set ice speed to 0% to disable movement. The menu dims acceleration (`ice-acceleration`), inertia (`ice-inertia`), rebound strength (`ice-rebound`) and spin from glancing impacts (`ice-impact-spin`). Their saved values apply again when you raise the speed.

#### SNOW MOVEMENT

**Snow speed** (`snow-speed-percent`) ranges from **0% to 100%** of water speed. The default is **50%**, including in worlds without an existing snow setting. With enhanced physics enabled, boats glide farther on snow than on land but stop sooner than on ice. Land speed, mud speed and fluid speed control do not affect snow.

Set the speed to **0%** to disable rowing. An empty boat resting entirely on snow then follows your stranded boat interaction preference.

#### MUD MOVEMENT

<img src="assets/config-server-mud-movement.png" alt="Mud movement settings"/>

**Wet mud speed** (`mud-speed-percent`) ranges from **0% to 100%** of water speed and defaults to **10%**. With enhanced physics enabled, you can row on wet mud without sprinting or spending stamina. Fluid speed control and land speed have no effect on mud.

Set the speed to **0%** to disable rowing on mud. A boat resting entirely on mud then follows your stranded boat interaction preference. The same applies when enhanced physics is off.

#### LAND MOVEMENT

<img src="assets/config-server-land-movement.png" alt="Land movement settings"/>

**Land speed** (`land-speed-percent`) ranges from **0% to 100%** of sprint speed on water and defaults to **5%**. Hold sprint to move on land. Set the speed to **0%** to disable movement and keep the saved stamina cost (`land-stamina-percent`) for later.

---

### Configuration files

The mod stores world settings in `server.properties` and individual preferences in `players/<UUID>.properties` under its data directory.

On a local save, look under `Saves/<world>/mods/T0mR4nD0m_Immersive Boats/`.

#### Checking server settings

The mod reads `server.properties` when the world starts. Restart the world after editing it by hand. Administrators can see the warning count under Server Settings. The server log lists each problem and reports migrations separately.

- Missing settings use their defaults silently. Booleans accept only `true` or `false`, ignoring case and surrounding whitespace.
- Invalid values use defaults. Select **Save Changes** to write the corrected values even if you haven't moved any sliders. The mod creates `server.properties.bak` first unless a backup already exists.
- Malformed Unicode escapes such as `npc-damage=\uZZZZ` affect only the damaged entry. The log identifies its starting line. The settings page shows a recovery notice and keeps valid settings available. **Save Changes** backs up the original, removes damaged entries and writes the recovered settings. If a different backup exists, the mod keeps it and uses `.bak.1`, `.bak.2`, and so on.
- If the backup fails, the original stays intact. If you edit the file outside the game during recovery, restart the world to load your edits before saving.
- Unknown keys trigger warnings at startup. **Save Changes** removes them even if you haven't edited any settings. The original is backed up first, using a numbered backup if needed.

If the mod cannot read `server.properties` at startup, it uses defaults and blocks changes to the file. Check the server log, repair the file and restart the server before saving server settings. Personal preferences can still be saved separately.

#### Upgrading to 1.0.5

The mod reads existing settings automatically. The next time you save server settings, it backs up the original file as `server.properties.bak`, writes the converted values and removes obsolete and unknown keys. It preserves comments and never overwrites an existing backup.

| Previous setting | Equivalent setting |
| --- | --- |
| `boats-on-mud=false` | `mud-speed-percent=0` |
| `boats-on-land=false` | `land-speed-percent=0` |
| `boats-on-ice=false` | `ice-speed-percent=0` |
| `npc-damage-enabled=false` | `npc-damage=0` |

An old switch set to `false` takes precedence even if the corresponding speed or damage is present. If the switch was on or absent, the mod keeps the configured value within the supported range. Legacy mud speeds from 101% to 200% migrate to 100% and trigger a backup. Existing servers without a poison setting use 100%.

- **Ice** — The mod converts `ice-max-speed-level` to the nearest whole percentage. Levels 0, 1, 67 and 100 become 0%, 100%, 167% and 200%. It also reads the older `ice-max-speed` format. An explicit `ice-speed-percent` takes precedence over all older ice speed settings.
- **Land** — The mod converts `land-speed-level` to `land-speed-percent` once. It approximates the old sustained speed at 20 ticks per second, rounds to a whole percentage and caps it at 100%. Levels 0, 1, 50 and 100 become 9%, 33%, 83% and 100%. Acceleration and braking now follow the same rules for all boats. Use `land-speed-percent=0` to disable land movement completely.

---

### Hull debugging

Run `/boat_debug` to toggle a private overlay for the nearest boat within 12 blocks. This requires `immersiveboats.settings.admin`. Look down at the boat to see the markers raised above the hull.

- **Green** means the pickup check treats the location as wet. **Red** means dry.
- **Spheres** mark the centre of the hull. With enhanced physics off, three extra spheres appear at each end. The reverse check passes when the middle stern probe is wet or when a wet stern corner shares an edge with another wet column under the hull. The forward check passes when all three bow probes touch fluid or either outer bow probe touches water.
- **Small cubes** mark the centres of block columns checked for fluid under the hull.

The label shows the predicted action and the first rule that determined it. **PICKUP** and **DROP** follow your stranded boat preference. **BOARD** leaves mounting to Hytale, which still checks seat availability. **MOUNTED** means you are already riding. **BLOCKED** means the boat is on fire.

With mod physics off, the shoreline checks estimate whether Hytale will let you row away. If the prediction is wrong, include a screenshot showing the markers, label and shoreline in your bug report.

The third line shows mod physics and land movement. **Land inactive** means land movement is enabled in the settings but suspended while mod physics are off.

The overlay shows all candidate samples, even when the first contact settles the pickup decision. Run `/boat_debug` again to hide it.

---

## 📁 Project Structure

```text
.
├── pom.xml                                       # Maven build, Hytale API and test executions
├── assets/                                       # Documentation images
├── build/
│   └── GenerateFoamOpacity.java                  # Generates wake and ground trail opacity variants
├── src/
│   ├── main/
│   │   ├── java/org/immersiveboats/
│   │   │   ├── Plugin.java                       # Registers systems, components and commands
│   │   │   ├── boat/                             # Movement, interactions, hazards and visuals
│   │   │   └── settings/                         # Player preferences, physics settings and menu
│   │   └── resources/
│   │       ├── Common/UI/Custom/ImmersiveBoats/  # In-game settings page layout
│   │       ├── Server/
│   │       │   ├── Entity/Effects/               # Boat fire, impact stun and knockdown
│   │       │   ├── InputActions/                 # Forward, reverse, steering and sprint
│   │       │   ├── Languages/                    # English and Spanish translations
│   │       │   └── Particles/ImmersiveBoats/    # Wake, splash, fire, tracks and oar particles
│   │       ├── icon-256.png                      # Mod icon
│   │       └── manifest.json                     # Hytale plugin metadata
│   └── test/java/org/immersiveboats/
│       ├── boat/                                 # Inertia, controller and shoreline checks
│       └── settings/                             # Server settings and migration checks
├── CHANGELOG.md                                  # Project change log
└── LICENSE.md                                    # Project licence
```

---

## 🔧 Build

Install JDK 25 and Maven 3.9 or later. If you use IntelliJ IDEA, import the project from `pom.xml` and select JDK 25.

Run the following command from the project root.

```sh
mvn clean verify
```

The build produces `target/immersive-boats-<version>.jar` using the version in [pom.xml](pom.xml). The default build targets Hytale API 0.8.3.

For Hytale 0.9.0-pre.2, install a full JDK 27 alongside JDK 25. Maven can keep running on JDK 25. The `pre-release` profile selects JDK 27 for asset generation, compilation and tests using Maven Toolchains. The game’s bundled JRE lacks the Java compiler.

```sh
mvn -Ppre-release clean verify
```

The profile writes to `target/pre-release/`. Build the stable version first if you want both JARs, since a stable `clean` removes the entire `target/` directory.

If Maven cannot find JDK 27, run `mvn org.apache.maven.plugins:maven-toolchains-plugin:3.2.0:display-discovered-jdk-toolchains` to check the detected installations. Install the JDK under `~/.jdks/` or set `JAVA27_HOME` to its root directory and restart your terminal or IDE.

Maven resolves the API from the Hytale release repository. The server provides the API when it loads the plugin.

---

## 🗺️ Roadmap

These ideas are under consideration for future releases. None has a target version yet.

- **Further performance improvements.** Continue reducing allocations during boat updates and collision checks.
- **Player collisions.** Let server admins decide whether moving boats can knock other players back, including swimmers. This would be separate from players pushing empty boats.
- **Configurable player damage.** If player collisions are enabled, let admins choose whether impacts deal damage and how much. Both knockback and damage would respect the server’s PvP rules.

---

## 📢 Contributing

Contributions, suggestions, and feedback are welcome.

- **Report a bug.** Open an issue with steps to reproduce it, what you expected to happen, what happened instead, and any relevant logs.
- **Suggest a feature.** Open an issue describing the change you’d like to see.

---

> [!WARNING]
> This mod has yet to be tested in multiplayer. If you use it on a server, you may encounter bugs or unexpected behaviour.
