<img src="assets/header.png" alt="Immersive Boats"/>

Overhauls navigation in Hytale by turning boats into dynamic, physical objects with real weight, momentum, and environmental interactions — plus a few quality-of-life improvements and visual details that bring sailing to life.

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
- Forget hitting your boat until it breaks — you can now pick it up directly into your inventory with a single click to easily carry and deploy it in the water.

### Multi-Surface Movement
- Ice: Slide across frozen surfaces at high speeds, trading grip for much more demanding handling.

- Land: Boats can be dragged across solid ground, though high friction makes movement slow and heavy.

- Mud: Push through thick mud, where heavy resistance slows your boat and makes steering sluggish.

### Enhanced Physics
- Real Collisions: Boats are no longer static; they feature real collision boxes and can be dynamically pushed by both players and other entities.

- Inertia & Momentum: Boats keep gliding and gradually slow down after the driver dismounts.

- Fall Ejection: When a boat falls from a great height, everyone aboard is thrown out.

- Ramming Impact: Hitting a creature with a boat at high speed can damage it and knock it down.

- Environmental Hazards: Boats are not fireproof; placing or steering them into lava will set them ablaze with realistic burning effects until destroyed.

### VFX & Animations
- Dynamic Wake: Boats moving across water leave a foamy wake, even when drifting without a driver.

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

Open `/boat_settings` to choose how you interact with stranded boats, hide held items while driving, and adjust foam opacity. Hover over setting labels for help.

<img src="assets/config_client.png" alt="Player settings"/>

**Restore defaults** resets the editable controls. **Save changes** applies them and closes the menu. Close the menu without saving to discard pending edits.

### Server settings

Everyone can view the server settings. Players with the `immersiveboats.settings.admin` permission can edit them. Inactive controls keep their saved values.

**Enable Immersive Boats physics** controls inertia, collisions, ramming, fall ejection, lava ignition, fluid speed limits and movement on wet mud, ice and land. Turn it off to use Hytale’s default boat physics. Player preferences still apply.

#### General physics
- Choose the minimum fall height at which everyone aboard dismounts.
- Boats can catch fire in lava only when both Immersive Boats physics and lava ignition are enabled.

<img src="assets/config_server_physics.png" alt="Server physics settings"/>

#### Collisions
- Enable NPC collisions, allow ramming damage, and set damage per impact. Ramming requires sprinting at 3 blocks per second or faster.

#### Mud movement
- Enable or disable movement on wet mud. It is enabled by default.

#### Ice movement
- Enable movement on ice and tune acceleration, top speed, inertia, rebound strength, and spin from glancing impacts.

<img src="assets/config_server_on-ice.png" alt="Ice movement settings"/>

#### Land movement
- Enable movement on solid ground while holding sprint and adjust speed and stamina consumption.
- Keep holding sprint and forward while landing. Once the boat stops, it starts moving on land automatically.

<img src="assets/config_server_on-land.png" alt="Land movement settings"/>

The ice and land sliders use a scale from 0 to 100, with 50 as the default.

### Configuration files

The mod stores world settings in `server.properties` and individual preferences under `players/` in its data directory.

On a local save, look under `Saves/<world>/mods/T0mR4nD0m_Immersive Boats/`.

---

## 📁 Project Structure

```text
.
├── pom.xml                                       # Maven build, Hytale API and test executions
├── assets/                                       # Documentation images
├── build/
│   └── GenerateFoamOpacity.java                  # Generates foam opacity variants during the build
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

The build produce `target/immersive-boats-<version>.jar`, with the version taken from [pom.xml](pom.xml).

Maven resolves the API from the Hytale release repository. The server provides the API when it loads the plugin.

---

## 📢 Contributing

Contributions, suggestions, and feedback are welcome.

- **Report a bug.** Open an issue with steps to reproduce it, what you expected to happen, what happened instead, and any relevant logs.
- **Suggest a feature.** Open an issue describing the change you’d like to see.

---

> [!WARNING]
> This mod has yet to be tested in multiplayer. If you use it on a server, you may encounter bugs or unexpected behaviour.
