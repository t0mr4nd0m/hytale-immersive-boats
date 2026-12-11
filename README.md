<img src="assets/header.png" alt="Immersive Boats"/>

Immersive Boats builds on Hytale's rowing animations and water effects with boat inertia, configurable foam wakes, and steerable boats on ice.

Immersive Boats **1.0.0** targets Hytale **0.8.1** and supports English and Spanish.

By T0m.R4nD0m / [t0mr4nd0m@gmail.com](mailto:t0mr4nd0m@gmail.com)

![Platform](https://img.shields.io/badge/platform-Hytale-purple)
![GitHub release](https://img.shields.io/github/v/release/T0mR4nD0m/hytale-immersive-boats)
![GitHub last commit](https://img.shields.io/github/last-commit/T0mR4nD0m/hytale-immersive-boats)
![GitHub repo size](https://img.shields.io/github/repo-size/T0mR4nD0m/hytale-immersive-boats)
![Java](https://img.shields.io/badge/java-25-orange)
![Build](https://img.shields.io/badge/build-maven-green)
![License](https://img.shields.io/github/license/T0mR4nD0m/hytale-immersive-boats)

---

> [!WARNING]
> This mod has yet to be tested in multiplayer. If you use it on a server, you may encounter bugs or unexpected behaviour.

## ⭐ Features

### Boats on ice

- Boats now can move on ice faster than on water.
- Ramming an NPC while sprinting in a boat can deal damage and knock the NPC down.

### Enhanced physics

- Collisions with entities can push empty boats on water and ice.
- Boats keep gliding and gradually slow down after the driver dismounts.
- Player riders automatically dismount when a boat falls far enough.

### VFX & Animations

- Moving boats leave foam wakes, including when drifting without a driver.
- Items held in driver's hands are hidden while riding.
- Added rowing animation to stranded boats.
- Riding on ice keeps the same rowing animation that on water.

### Boat interactions

- If the boat is navigable, you can board it as usual.
- If the boat is ashore or stranded at the shoreline, your interaction preference determines whether you board it, pick it up, or drop it as an item.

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

Run `/boat_settings` in-game to adjust
- foam opacity.
- choose what happens when you interact with a grounded boat.
- hide/show objects on hands when driving a boat.

<img src="assets/config.png" alt="Immersive Boats Config UI"/>

**Apply** saves your changes and closes the menu.
**Cancel** closes the menu and discards pending edits.

### Server settings

Players with the `immersiveboats.settings.admin` permission can configure enhanced boat physics for the whole server. Enhanced physics are enabled by default.

- **Boats on ice** controls whether boats can be steered on ice and lets you tune acceleration, top speed, coasting, rebound strength, and spin from glancing impacts. Each slider runs from 0% to 100%, with 50% representing its factory default.
- **Boats on land** controls whether the driver can move a boat on solid ground by holding sprint. Both sliders run from 0% to 100%, with 50% representing the defaults of 0.65 blocks per second and 1 stamina point per second.
- **NPC collisions** controls collisions with NPCs and lets you enable and tune damage from sprint impacts.
- **Dismount when the boat falls** controls whether the driver and passengers automatically dismount during a fall. Enabled by default.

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
