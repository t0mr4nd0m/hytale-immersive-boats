# Changelog

## 1.0.5

### Features

- Wet mud now has its own **Mud Movement** section. With enhanced physics on, rowing and stranded boat pickup.
- Added independent snow movement with a short glide when rowing stops. Snow speed defaults to 50% of water speed and requires no sprinting or stamina. Set `snow-speed-percent` to 0 to disable rowing on snow.
- Boats can now clear the one-eighth-block lip from snow or wet mud onto land or ice in either direction of travel.
- The boat camera now releases on the first tick after dismounting, removing the 1.5-second delay.

### Technical

- Added checks for invalid booleans, non-numeric values and out-of-range numbers. Affected settings use their defaults. The server log lists warnings and reports migrations separately.
- Added English and Spanish notices on the settings page so administrators can see the warning count and whether recovery is possible.
- Malformed Unicode escapes now affect only the damaged entries. Valid settings still load, and administrators can repair the file in game.
- **Save Changes** now repairs invalid entries and removes unknown keys even without slider or toggle changes. Comments are preserved.
- Repairs and migrations preserve existing backups. When removing unknown keys or repairing malformed escapes, the mod creates a numbered backup if the existing copy differs. File access or backup failures prevent overwriting the original.
- Legacy mud speeds from 101% to 200% now trigger a backup when converted to 100%. The legacy `boats-on-ice=false` switch now takes precedence over `ice-speed-percent`, consistent with land, mud and NPC damage switches.
- The `pre-release` Maven profile now selects JDK 27 for asset generation, compilation and tests against Hytale 0.9.0-pre.2. Stable builds still target Java 25.

## 1.0.4

### Features

- Added an optional third-person camera when boarding. It is on by default and releases camera control when you dismount.
- Added a separate speed setting for boats on poison fluid.
- Fluid speeds now range from 0% (rowing disabled) to 100% of water speed.

### UI & Configuration

- Simplified fluid speed control settings; 0% will disable the specific fluid movement.
- Simplified ice and land movement settings; 0% will disable the specific movement.
- Simplified NPC collision damage settings.

### VFX & Animations

- Added terrain-specific tracks on grass, dirt, sand, snow and mud.
- Added oar particles for soft ground and ice.

### Fixes

- fix: allow grounded boats to turn parallel to the shoreline.
- fix: shoreline steering lockups when moving forward or backward.
- fix: stop rider rowing animation when a boat is destroyed.
- fix: keep held items hidden when picking up items while driving a boat.
- fix: resolve movement regressions and improve configuration migration.

### Performance

- Cached local boat controls to avoid repeatedly parsing JSON.
- Reused collision results during drift, environment and contact objects during boat updates, and position vectors during impact checks.
- Filtered impact candidates before allocating hulls and removed temporary iterators from collision queries.
- Removed temporary lambda allocations from lava checks and boat animations.

## 1.0.3

### Performance

- Reused a single `CollisionResult` across all four hull boxes when calculating drift.
- Reused hull collision boxes within and across ticks while the boat’s heading and hull dimensions remain unchanged. Successful turns now retain the boxes used to validate the turn.
- Reduced section lookups from four to one when the entire hull stays within a single section during movement.
- Reused temporary vectors when calculating impacts from nearby entities and other boats.
- Skipped detailed collision checks for NPCs whose hitboxes lie outside the volume swept by the moving hull.
- Reused `SweptBounds` across NPC collision checks, saving 64 bytes per sweep after the first use on each thread.
- Reused a `CollisionResult` and two temporary vectors when checking for support beneath the hull.
- Reused cached hull geometry when checking whether a boat is touching lava.
- Cached the first two sections directly in `BoatFluidReader`, creating a `SectionReader` only when a query reaches a third section.
- Eliminated temporary `Cell` objects from navigation and lava contact checks.
- Reused one `BoatFluidReader` per thread across system updates, clearing world and section references after each use.

### Fixes

- fix: boats getting stuck when moving from land into flowing lava or slime. The speed limiter now waits until the fluid is close enough to support the hull.
- fix: boat inertia from moving into unloaded sections
- fix: riders getting stuck and unable to move when a boat burns in lava, including when it disappears before ignition completes.

### Technical

- refactor: centralize boat fluid queries using SectionReader
- refactor: centralize fluid classification in BoatFluidReader

## 1.0.2

### Navigation and controls

- Restored Hytale’s steering and buoyancy for piloted boats on water, red and green slime, tar and lava. The mod takes control when needed to apply speed limits or cross onto land.
- Added rowing on wet mud without sprinting or spending stamina.
- Boats now carry momentum from ice onto water. Ice top speed ranges from 1× to 2× water speed. Land speed ranges from 25% to 100% of water speed.
- Boats can climb onto solid ground from lava, slime and tar.

### Settings

- Added **Allow pushing boats** (`entity-pushing`) and **Boat-to-boat collisions** (`boat-collisions`). Both default to on, including for existing worlds. NPCs also need **NPC collisions** enabled to push empty boats.
- Added **Fluid speed control** and separate speeds for slime, wet mud, lava and tar. Defaults are 10%, 10%, 20% and 25% of water speed respectively. Regular and void tar share the same setting.
- Added a separate **Wet mud navigation** toggle. Turning off fluid speed control restores Hytale’s handling and preserves saved speeds.
- Reorganised `/boat_settings` into Falls, Collisions, Fluids, Ice Movement and Land Movement. Added tooltips, dimmed inactive controls and updated English and Spanish labels.

### Boat interaction and debugging

- Improved **PICKUP** and **BOARD** detection near shore. With mod physics off, the mod checks the centre, bow and stern against the shape of the boat’s flat base to estimate whether the boat can still move.

### Fixes

- Fixed a camera jump when moving from a fluid onto land, ice or wet mud.
- Fixed boats repeatedly switching controllers when turning on wet mud at the water's edge.
- Fixed boats getting stuck diagonally on a bank with one corner still touching water.
- Fixed the rowing animation continuing after control returned to Hytale.
- Fixed riders remaining mounted after a boat burned away. Everyone now dismounts when the boat catches fire.

### Technical

- Updated the default Hytale API to **0.8.3**.
- Added a Maven `pre-release` profile for **0.9.0-pre.2** with a separate output directory.
- Expanded regression tests for shoreline interactions, debug labels, fluid settings and independent collision preferences.
- Added [`/boat_debug`](README.md#hull-debugging) for players with `immersiveboats.settings.admin`.

## 1.0.1

### Boat handling & interactions

- Boats carry their momentum more smoothly onto land and ice, even without a driver.
- Piloted boats float normally again in flowing water once they clear the shore.
- You can reverse a stranded boat without sprinting or pick it up when it’s empty.

### Collisions & lava

- A boat must be sprinting at least 3 blocks per second to damage or knock down a creature. Slower collisions still block the boat.
- Boats only catch fire after enough continuous contact with lava.

### Settings & controls

- Added about panel; It shows what the mod does, who made it, the mod version, and the Hytale API version it was built with.
- Local boat controls now sync on Linux and macOS, including Flatpak installations on Linux.
- The read-only panel shows which physics settings are in effect. The settings menu also highlights errors and tells you when only some changes were saved.

### Technical

- Updated to Hytale API **0.8.2**.
- Boat movement now waits for the server to confirm control and cancels pending changes if the driver dismounts, changes seats, or switches boats.

## 1.0.0

- Initial release for Hytale **0.8.1**.

### VFX & Animations

- Moving boats on water leave a foamy wake, even when drifting without a driver.
- Rowing takes both hands, so whatever you’re holding gets tucked away in your pockets.
- The rowing animation now plays even when your boat is stranded. At least everyone can now see how hard you’re trying!

### Boat interactions

- When interacting with a non-navigable boat, your interaction preference determines whether you board, pick up, or drop it on ground as an item.

### Boats out of water

- Boats can now travel across ice, where they move much faster and are much harder to control.
- Boats can now be moved on land, though it takes considerable effort, and they move very slowly.

### Enhanced physics

- Boats respond naturally to collisions, whether they’re floating on water or sliding on ice.
- Boats keep gliding and gradually slow down after the driver dismounts.
- When a boat falls from a great height, everyone aboard is thrown out.
- Hitting a creature with a boat at high speed can damage it and knock it down.
- Lava is hot and boats are made of wood. Do the math.

### Language Support

- The mod supports English and Spanish.
