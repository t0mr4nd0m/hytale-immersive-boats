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
- Interact with an empty, stranded boat to pick it up. If your inventory is full, the boat drops as an item. You can change this behaviour in `/boat_settings`.

### Multi-Surface Movement
- Land: By default, hold sprint to row or turn on solid ground. Both actions consume stamina.
- Snow: Boats glide smoothly over snow, retaining a little momentum after you stop rowing.
- Mud: Wet mud slows the boat down. Rowing costs no stamina by default.
- Ice: Slide across frozen surfaces at high speeds, trading grip for much more demanding handling.
- Tar: Struggle through thick, sticky tar that slows your boat to a crawl and makes every stroke feel heavy.
- Slime: Paddle through dense, gooey slime that resists every stroke and makes steering a sluggish challenge.
- Poison: Row across poison as usual plus speed is adjustable.

### Enhanced Physics
- Collisions: Players, creatures and moving boats can push empty boats.
- Inertia & Momentum: Boats keep gliding and gradually slow down after the driver dismounts.
- Fall Ejection: When a boat falls from a great height, everyone aboard is thrown out.
- Ramming Impact: Hitting a creature with a boat at high speed can damage it and knock it down.
- Lava: Boats are not fireproof; placing or steering them into lava will set them ablaze with realistic burning effects until destroyed.

### VFX & Animations
- Dynamic Wake: Boats moving across water leave a foamy wake, even when drifting without a driver.
- Two-handed Rowing: Rowing takes both hands, so whatever you’re holding gets tucked away in your pockets.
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

Start your world and use `/boat_settings` to adjust the mod.

---

## ⚙️ Configuration

Open `/boat_settings` to change your preferences.

### Player settings

<img src="assets/config-player.png" alt="Player settings"/>

| Setting | Effect | Default | Values | Player property |
| --- | --- | ---: | --- | --- |
| Interaction with stranded boats | Choose what happens when you interact with an empty boat that cannot move. | pick-up | `[pick-up/drop/board]` | `land-interaction` |
| Hide items in your hands while driving | Hide held items while you steer, leaving both hands free for the oars. | true | `true/false` | `hide-driver-held-items` |
| Switch to third person when boarding | Switch to third person on boarding and release camera control as soon as you dismount. | true | `true/false` | `auto-boat-camera` |
| Foam opacity | Adjust the visibility of the foamy wake behind boats. | 100 | `[0..100]` | `foam-opacity` |
| Ground trail opacity | Adjust the visibility of the tracks boats leave on soft ground. | 50 | `[0..100]` | `ground-trail-opacity` |
| Show oar effects on land | Show particles where the oars strike the ground or ice. | true | `true/false` | `ground-oar-effects` |

If the boat can move on its current surface, interacting with it attempts to board it. For stranded boats, choose one of these actions:

| Action | What happens when you interact | File value |
| --- | --- | --- |
| **PICK UP** | Add the boat to your inventory. If your inventory is full, the boat drops as an item. | `pick-up` |
| **DROP AS AN ITEM** | Drop the boat into the world as an item. | `drop` |
| **BOARD** | Try to board the boat even if it cannot move. | `board` |

- **Restore Defaults** resets the controls you can edit. 
- **Save Changes** to apply your changes and close the menu. 
- Close it without saving to discard your edits.

### Server settings

Editing server settings requires the `immersiveboats.settings.admin` permission. 

<img src="assets/config-server.png" alt="Server settings"/>

| Setting | Effect | Default | Values | Server property |
| --- | --- | ---: | ---: | --- |
| Enable Immersive Boats physics | Enable the movement, collisions, falls and lava behaviour described below. Turn it off to use Hytale’s boat physics. | true | `true/false` | `enhanced-physics` |

#### FALLS

<img src="assets/config-server-falls.png" alt="Fall settings"/>

| Setting | Effect | Default | Values | Server property |
| --- | --- | ---: | ---: | --- |
| Dismount on fall | Eject the driver and passengers when the boat falls the specified distance. | true | `true/false` | `dismount-on-fall` |
| Minimum fall height | Set how many blocks the boat must fall before riders are ejected. At 0, riders are ejected as soon as the fall begins. | 8 | `[0..8]` | `dismount-fall-height` |

#### COLLISIONS

<img src="assets/config-server-collisions.png" alt="Collision settings"/>

| Setting | Effect | Default | Values | Server property |
| --- | --- | ---: | ---: | --- |
| Allow pushing boats | Let players and other entities push empty boats. | true | `true/false` | `entity-pushing` |
| Boat-to-boat collisions | Let a moving boat push an empty boat on impact. | true | `true/false` | `boat-collisions` |
| NPC collisions | Make boats collide with creatures. Turn this off to pass through them. | true | `true/false` | `npc-collisions` |
| Damage per impact | Set the damage dealt when ramming an NPC. At 0, collisions still occur but cause no damage or knockdown. | 8 | `[0..40]` | `npc-damage` |

> To ram an NPC, enable **NPC collisions**, set damage above zero and sprint at 3 blocks per second or faster.

#### FLUIDS

<img src="assets/config-server-fluids.png" alt="Fluid settings"/>

> Speeds are percentages of rowing speed on water. With fluid speed control enabled, **0%** prevents rowing on that fluid and **100%** matches water speed.

| Setting | Effect | Default | Values | Server property |
| --- | --- | ---: | ---: | --- |
| Boats burn on lava | Let lava ignite boats regardless of their rowing speed. | true | `true/false` | `boats-burn-on-lava` |
| Fluid speed control | Apply the four speeds below. Turn it off to let Hytale handle movement on these fluids without changing your saved speeds. | true | `true/false` | `fluid-speed-control` |
| Lava speed | Set how fast you can row on lava. This does not affect ignition. | 20 | `[0..100]` | `lava-speed-percent` |
| Slime speed | Set one rowing speed for both red and green slime. | 10 | `[0..100]` | `slime-speed-percent` |
| Tar speed | Set one rowing speed for both regular tar and void tar. | 25 | `[0..100]` | `tar-speed-percent` |
| Poison speed | Set how fast you can row on poison. | 100 | `[0..100]` | `poison-speed-percent` |

#### LAND MOVEMENT

<img src="assets/config-server-land-movement.png" alt="Land movement settings"/>

| Setting | Effect | Default | Values | Server property |
| --- | --- | ---: | ---: | --- |
| Land speed | Set speed on solid ground relative to sprinting on water. | 5 | `[0..100]` | `land-speed-percent` |
| Stamina consumption | Set the stamina cost of rowing and turning on land. | 50 | `[0..100]` | `land-stamina-percent` |

> - **Speed 0%** disables rowing on that surface.
> - **Stamina consumption 0** lets you row and turn without sprinting or spending stamina. At any positive cost, hold sprint to move or turn. Coasting costs no stamina.

#### ICE MOVEMENT

<img src="assets/config-server-ice-movement.png" alt="Ice movement settings with ice speed set to 100%"/>

| Setting | Effect | Default | Values | Server property |
| --- | --- | ---: | ---: | --- |
| Ice speed | Set the maximum speed relative to water. | 150 | `[0..200]` | `ice-speed-percent` |
| Acceleration | Control how quickly the boat gains speed as you row. | 50 | `[0..100]` | `ice-acceleration` |
| Inertia | Increase this to glide farther after you stop rowing. | 50 | `[0..100]` | `ice-inertia` |
| Rebound strength | Control how strongly the boat bounces off obstacles. | 50 | `[0..100]` | `ice-rebound` |
| Impact spin | Control how much the boat turns after a glancing collision. | 50 | `[0..100]` | `ice-impact-spin` |

#### SNOW MOVEMENT

<img src="assets/config-server-snow-movement.png" alt="Snow movement settings"/>

| Setting | Effect | Default | Values | Server property |
| --- | --- | ---: | ---: | --- |
| Snow speed | Set rowing speed on snow relative to water. The boat glides briefly when you stop rowing. | 50 | `[0..100]` | `snow-speed-percent` |
| Stamina consumption | Set the stamina cost of rowing and turning on snow. | 0 | `[0..100]` | `snow-stamina-percent` |

#### MUD MOVEMENT

<img src="assets/config-server-mud-movement.png" alt="Mud movement settings"/>

| Setting | Effect | Default | Values | Server property |
| --- | --- | ---: | ---: | --- |
| Wet mud speed | Set rowing speed on wet mud relative to water, independently of land speed and fluid speed control. | 10 | `[0..100]` | `mud-speed-percent` |
| Stamina consumption | Set the stamina cost of rowing and turning on wet mud. | 0 | `[0..100]` | `mud-stamina-percent` |

---

### Configuration files

The mod stores world settings in `server.properties` and individual preferences in `players/<UUID>.properties` under its data directory.

On a local save, look under `Saves/<world>/mods/T0mR4nD0m_Immersive Boats/`.

Enter percentages as whole numbers without the per cent sign. Use the ranges below when editing `server.properties` directly. For all three stamina sliders, 50 in the menu corresponds to 100 in the file.

| Property | File default | File range |
| --- | ---: | ---: |
| `ice-acceleration` | 4 | `[1..15]` |
| `ice-inertia` | 200 | `[25..400]` |
| `ice-rebound` | 25 | `[0..100]` |
| `ice-impact-spin` | 75 | `[0..300]` |
| `snow-stamina-percent` | 0 | `[0..200]` |
| `mud-stamina-percent` | 0 | `[0..200]` |
| `land-stamina-percent` | 100 | `[0..200]` |

#### Checking server settings

The mod reads `server.properties` when the world starts. Restart the world after editing it by hand. Administrators can see the warning count under Server Settings. The server log lists each problem and reports migrations separately.

- Missing settings use their defaults silently. Booleans accept only `true` or `false`, ignoring case and surrounding whitespace.
- Invalid values use defaults. Select **Save Changes** to write the corrected values even if you haven't moved any sliders. The mod creates `server.properties.bak` first unless a backup already exists.
- Malformed Unicode escapes such as `npc-damage=\uZZZZ` affect only the damaged entry. The log identifies its starting line. The settings page shows a recovery notice and keeps valid settings available. **Save Changes** backs up the original, removes damaged entries and writes the recovered settings. If a different backup exists, the mod keeps it and uses `.bak.1`, `.bak.2`, and so on.
- If the backup fails, the original stays intact. If you edit the file outside the game during recovery, restart the world to load your edits before saving.
- Unknown keys trigger warnings at startup. **Save Changes** removes them even if you haven't edited any settings. The original is backed up first, using a numbered backup if needed.

If the mod cannot read `server.properties` at startup, it uses defaults and blocks changes to the file. Check the server log, repair the file and restart the server before saving server settings. Personal preferences can still be saved separately.

#### Upgrading to 1.0.5

The mod reads existing settings automatically. If a migration is needed, the next save backs up the file, writes the converted values and removes obsolete and unknown keys. Comments and existing backups are preserved.

The new ice speed default of 150% applies to worlds without a saved ice speed. If your world already uses 167%, it keeps that value. Snow and wet mud start with zero stamina cost unless configured otherwise.

| Previous setting | Equivalent setting |
| --- | --- |
| `boats-on-mud=false` | `mud-speed-percent=0` |
| `boats-on-land=false` | `land-speed-percent=0` |
| `boats-on-ice=false` | `ice-speed-percent=0` |
| `npc-damage-enabled=false` | `npc-damage=0` |

- An old switch set to `false` takes precedence even if the corresponding speed or damage is present.
- If the switch was on or absent, the mod keeps the configured value within the supported range.
- Legacy mud speeds from 101% to 200% migrate to 100% and trigger a backup.
- Existing servers without a poison setting use 100%.
- **Ice** — The mod converts `ice-max-speed-level` to the nearest whole percentage. Levels 0, 1, 67 and 100 become 0%, 100%, 167% and 200%. It also reads the older `ice-max-speed` format. If `boats-on-ice` is not set to `false`, `ice-speed-percent` takes precedence over older speed values.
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

Maven resolves the API from the Hytale repository for the selected build. The server provides the API when it loads the plugin.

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
