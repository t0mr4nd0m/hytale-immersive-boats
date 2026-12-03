<img src="assets/header.png" alt="Immersive Boats"/>

Hytale's recent boat update brought oars, smoother animations, and better water effects. But I still wanted boats to feel more natural on the water.

Immersive Boats builds on those changes with more natural boat physics, additional water effects, and configurable interactions with grounded boats.

By T0m.R4nD0m / [t0mr4nd0m@gmail.com](mailto:t0mr4nd0m@gmail.com)

![Platform](https://img.shields.io/badge/platform-Hytale-purple)
![GitHub release](https://img.shields.io/github/v/release/T0mR4nD0m/hytale-immersive-boats)
![GitHub last commit](https://img.shields.io/github/last-commit/T0mR4nD0m/hytale-immersive-boats)
![GitHub repo size](https://img.shields.io/github/repo-size/T0mR4nD0m/hytale-immersive-boats)
![Java](https://img.shields.io/badge/java-25-orange)
![Build](https://img.shields.io/badge/build-maven-green)
![License](https://img.shields.io/github/license/T0mR4nD0m/hytale-immersive-boats)

---

## ⭐ Features

### Enhanced physics

- Collisions with entities can push empty boats on the water.
- Boats coast to a stop when the driver dismounts while moving.

### Water effects

- Moving boats leave foam wakes, including when drifting without a pilot.

### Boat interactions

- If the boat is navigable, you can board it as usual.
- If the boat is ashore or stranded at the shoreline, your interaction preference determines whether you board it, pick it up, or drop it as an item.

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

To configure Immersive Boats behaviour you can edit manually the player config file or even better use in-game **Config UI**

### Config UI

Run `/boat_settings` in game to open configuration UI and then adjust foam opacity and choose how you interact with boats ashore.

<img src="assets/config.png" alt="Immersive Boats Config UI"/>

**Apply** saves your changes and closes the menu.
**Cancel** closes the menu and discards pending edits.

Players with the `immersiveboats.settings.physics` permission can enable or disable dismount inertia and empty boat collisions together for the whole server. They are enabled by default.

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
│   │   │   ├── ImmersiveBoatsPlugin.java         # Plugin entry point
│   │   │   ├── boat/                             # Hull checks, inertia, pickups, and foam wakes
│   │   │   └── settings/                         # Player and server settings, command, and UI logic
│   │   └── resources/
│   │       ├── Common/UI/Custom/ImmersiveBoats/  # In-game settings page layout
│   │       ├── Server/Languages/                 # Language translations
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

Maven resolves the API from the Hytale pre-release repository. The server provides the API when it loads the plugin.

---

## 📢 Contributing

Contributions, suggestions, and feedback are welcome.

- **Report a bug.** Open an issue with steps to reproduce it, what you expected to happen, what happened instead, and any relevant logs.
- **Suggest a feature.** Open an issue describing the change you’d like to see.