<img src="assets/header.png" alt="Immersive Boats"/>

Immersive Boats adds momentum, collisions and surface-specific handling to Hytale’s boats. Row through wet mud, slide across ice, or pick up a stranded boat with a single interaction.

**New in [1.0.2](CHANGELOG.md#102)** — Tune fluid speeds, control who can push empty boats, and use `/boat_debug` to see why a boat can be boarded or collected.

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

- Land: Boats can be dragged across solid ground, though high friction makes movement slow and heavy.

- Wet mud: Push through thick mud, where heavy resistance slows your boat and makes steering sluggish.

- Tar/Void tar: Struggle through thick, sticky tar that slows your boat to a crawl and makes every stroke feel heavy.

- Red/Green Slime: Paddle through dense, gooey slime that resists every stroke and makes steering a sluggish challenge.

### Enhanced Physics
- Collisions: Players, creatures and moving boats can push empty boats.

- Inertia & Momentum: Boats keep gliding and gradually slow down after the driver dismounts.

- Fall Ejection: When a boat falls from a great height, everyone aboard is thrown out.

- Ramming Impact: Hitting a creature with a boat at high speed can damage it and knock it down.

- Lava: Boats are not fireproof; placing or steering them into lava will set them ablaze with realistic burning effects until destroyed.

### VFX & Animations
- Dynamic Wake: Boats moving across water leave a foamy wake, even when drifting without a driver.
- Ground trails: Boats leave two shallow tracks on grass, dirt, sand, snow and mud. They fade over two seconds without changing the terrain.

- Two-Handed Rowing: Rowing takes both hands, so whatever you’re holding gets tucked away in your pockets.

- Stranded Rowing: The rowing animation now plays even when your boat is stranded. At least everyone can now see how hard you’re trying!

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

Open `/boat_settings` to choose how you interact with stranded boats, hide held items while driving, auto-switch to 3rd person view and adjust foam and ground trail opacity independently. Ground trail opacity defaults to 50%. Set it to 0 to hide tracks or 100 for full intensity. Hover over setting labels for help.

<img src="assets/config-player.png" alt="Player settings"/>

**Interaction with stranded boats** applies to empty boats when the mod detects no way to move from the current surface.

| Player setting | What happens when you interact |
| --- | --- |
| **PICK UP** (default) | Collect the boat, or drop it if your inventory is full. |
| **DROP AS AN ITEM** | Drop the boat as an item in the world. |
| **BOARD** | Leave boarding to Hytale, even when stranded. |

Near a shore, the mod checks the hull’s position, fluid contact and the movement settings for the supporting surface. It keeps boarding available when it detects a way to row out. With land movement active, a boat on dry ground can still be driven. Player preferences also work with mod physics off.

- **Restore defaults** resets the editable controls.
- **Save changes** applies them and closes the menu.
- Close the menu without saving to discard pending edits.

### Server settings

<img src="assets/config-server.png" alt="Server settings"/>

- Only players with the `immersiveboats.settings.admin` permission or server admins can edit server settings.
- **Enable Immersive Boats physics** controls inertia, collisions, ramming, fall ejection, lava ignition, fluid speed limits and movement on wet mud, ice and land.
- Turn it off to use Hytale’s default boat physics.

#### FALLS

<img src="assets/config-server-falls.png" alt="Fall settings"/>

- **Dismount on fall** ejects the driver and passengers once the boat falls the selected distance (0–8 blocks). Turn it off to stay aboard during falls.

#### COLLISIONS

<img src="assets/config-server-collisions.png" alt="Collision, pushing and ramming settings"/>

| Setting | Effect when enabled | Server property |
| --- | --- | --- |
| Allow pushing boats | Players and other entities can push empty boats. NPCs also need NPC collisions enabled. | `entity-pushing` |
| Boat-to-boat collisions | A moving boat can push an empty boat on impact. | `boat-collisions` |
| NPC collisions | Boats collide with creatures and can ram them. | `npc-collisions` |

- With **NPC collisions** enabled, you can toggle **Ramming damage** and set **Damage per impact**. Ramming requires sprinting at 3 blocks per second or faster.

#### FLUIDS

<img src="assets/config-server-fluids.png" alt="Fluids settings"/>

**Fluid speed control** (`fluid-speed-control`) sets speeds relative to water. Each value accepts 1–100%. Turn it off to return control to Hytale while keeping the saved values.

| Surface | Default speed | Server property |
| --- | ---: | --- |
| Red and green slime | 10% | `slime-speed-percent` |
| Wet mud | 10% | `mud-speed-percent` |
| Lava | 20% | `lava-speed-percent` |
| Tar and void tar | 25% | `tar-speed-percent` |

- **Wet mud navigation** (`boats-on-mud`) allows rowing on wet mud while fluid speed control is active.
- **Boat ignition in lava** works independently of speed limits while mod physics are on.

#### ICE MOVEMENT

<img src="assets/config-server-ice-movement.png" alt="Ice Movement Settings"/>

- Tune acceleration, top speed, inertia, rebound strength and spin from glancing impacts.
- Top speed ranges from water speed at level 1 to twice water speed at level 100.

#### LAND MOVEMENT

<img src="assets/config-server-land-movement.png" alt="Land Movement Settings"/>

- Hold sprint and steer to move on solid ground. Land speed defaults to **5% of water sprint speed**, half the default wet mud speed. Set `land-speed-percent` from 1 to 100 or use `/boat_settings`. Stamina cost is independent.
- Existing worlds keep their original land physics until you change the speed. For older levels, the slider shows the rounded percentage of the old water speed limit. Select 5 to use the new default.
- Keep holding sprint and forward while landing. Once the boat stops, it starts moving on land automatically.

---

### Configuration files

The mod stores world settings in `server.properties` and individual preferences under `players/` in its data directory.

On a local save, look under `Saves/<world>/mods/T0mR4nD0m_Immersive Boats/`.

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
│   │       │   └── Particles/ImmersiveBoats/    # Wake, foam, splash and fire particles
│   │       ├── icon-256.png                      # Mod icon
│   │       └── manifest.json                     # Hytale plugin metadata
│   └── test/java/org/immersiveboats/
│       ├── boat/                                 # Inertia, controller and shoreline checks
│       └── settings/                             # Fluid configuration and migration checks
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

The build produces `target/immersive-boats-<version>.jar`, with the version taken from [pom.xml](pom.xml). Version 1.0.2 targets Hytale API 0.8.3 by default.

To build against Hytale 0.9.0-pre.2, run `mvn -Ppre-release clean verify`. The profile writes to `target/pre-release/` so you can keep both builds.

Maven resolves the API from the Hytale release repository. The server provides the API when it loads the plugin.

---

## 🗺️ Roadmap

These ideas are under consideration for future releases. None has a target version yet.

- **Performance optimizations - phase 2.** In v1.0.3 I already did some performance optimizations, but there are still some room for more. 
- **Moving on land - Default speed.** Currently moving on land is faster than moving on wet mud. This needs to be fixed.
- **3rd person view.** Add an option to be able to automatically switching to third person view when player board a boat and vice versa.
- **Moving on land - VFX.** Add visual effects to boats when moving on land.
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
