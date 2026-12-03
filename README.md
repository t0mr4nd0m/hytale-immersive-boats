# Immersive Boats

Immersive Boats adds configurable foam wakes and lets you pick up boats stranded on shore.

By T0m.R4nD0m / [t0mr4nd0m@gmail.com](mailto:t0mr4nd0m@gmail.com)

![Platform](https://img.shields.io/badge/platform-Hytale-purple)
![GitHub release](https://img.shields.io/github/v/release/T0mR4nD0m/hytale-immersive-boats)
![GitHub last commit](https://img.shields.io/github/last-commit/T0mR4nD0m/hytale-immersive-boats)
![GitHub repo size](https://img.shields.io/github/repo-size/T0mR4nD0m/hytale-immersive-boats)
![Java](https://img.shields.io/badge/java-25-orange)
![Build](https://img.shields.io/badge/build-maven-green)
![License](https://img.shields.io/github/license/T0mR4nD0m/hytale-immersive-boats)

## Water effects

- Moving boats leave foam wakes, including when drifting without a pilot.

## Enhanced physics

- Collisions with entities can push empty boats on the water.
- Boats coast to a stop when the driver dismounts while moving.

## Boat interactions

- If the boat is navigable, you can board it as usual.
- If the boat is ashore or stranded at the shoreline, your interaction preference determines whether you board it, pick it up, or drop it as an item.

## Configuration

Run `/boat_settings` in game to adjust foam opacity and choose how you interact with boats ashore.

**Apply** saves your changes and closes the menu.
**Cancel** closes the menu and discards pending edits.

Players with the `immersiveboats.settings.physics` permission can enable or disable dismount inertia and empty boat collisions together for the whole server. They are enabled by default.

## Build

Install JDK 25 and Maven 3.9 or later. In IntelliJ IDEA, import the project from `pom.xml` and select JDK 25.

```powershell
mvn clean verify
```

The build produces `target/immersive-boats-0.0.1.jar`. Maven resolves the API from the Hytale pre-release repository. The server provides the API when it loads the plugin.
