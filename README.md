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


> [!WARNING]
> This mod has yet to be tested in multiplayer. If you use it on a server, you may encounter bugs or unexpected behaviour.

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

Run `/boat_settings` in-game to adjust
- Foam opacity.
- Choose what happens when you interact with a non-navigable boat.
- Hide/Show objects on hands when driving a boat.
- You can also check the status of the main features on the server settings.

<img src="assets/config_client.png" alt="Immersive Boats Config UI"/>

**Apply** saves your changes and closes the menu.
**Cancel** closes the menu and discards pending edits.

### Server settings

Players with the `immersiveboats.settings.admin` permission can configure: 

#### Physics
- Enhanced boat physics for the whole server. Enabled by default.
- **Boats burn on lava** is enabled by default. Uncheck it to prevent boats from catching fire in lava.
- Enable collisions with NPCs and lets you tune damage from sprint impacts.
- Enable if everybody aboard whether the driver and passengers automatically dismount during a fall. Enabled by default.
  <img src="assets/config_server_physics.png" alt="Immersive Boats Config UI"/>

#### Boats on ice 
- whether boats can be steered on ice
- lets you tune acceleration, top speed, coasting, rebound strength and spin from glancing impacts.
  <img src="assets/config_server_on-ice.png" alt="Immersive Boats Config UI"/>

#### Boats on land 
- whether the driver can move a boat on solid ground by holding sprint.
- lets you tune velocity and stamina cost.
<img src="assets/config_server_on-land.png" alt="Immersive Boats Config UI"/>

---

## 📁 Project Structure

```text
.
├── pom.xml                                       # Maven build and Hytale API dependency
├── build/
│   └── GenerateFoamOpacity.java                  # Generates foam opacity variants during the build
├── src/
│   ├── main/
│   │   ├── java/org/immersiveboats/
│   │   │   ├── Plugin.java                       # Plugin entry point
│   │   │   ├── boat/                             # Boat physics, controls, rider visuals, pickups, and wakes
│   │   │   └── settings/                         # Player and server settings, command, and UI logic
│   │   └── resources/
│   │       ├── Common/UI/Custom/ImmersiveBoats/  # In-game settings page layout
│   │       ├── Server/Languages/                 # English and Spanish translations
│   │       ├── Server/Particles/ImmersiveBoats/  # Wake, foam, and splash particle definitions
│   │       ├── icon-256.png                      # Mod icon
│   │       └── manifest.json                     # Hytale plugin metadata
│   └── test/java/org/immersiveboats/boat/        # Inertia and shoreline checks run by Maven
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

The build produces `target/immersive-boats-1.0.0.jar`.

Maven resolves the API from the Hytale release repository. The server provides the API when it loads the plugin.

---

## 📢 Contributing

Contributions, suggestions, and feedback are welcome.

- **Report a bug.** Open an issue with steps to reproduce it, what you expected to happen, what happened instead, and any relevant logs.
- **Suggest a feature.** Open an issue describing the change you’d like to see.
