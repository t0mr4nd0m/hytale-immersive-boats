# Changelog

## 1.0.2

- You can now use boats on red and green slime and wet mud.
- The settings menu now groups related controls, explains key options on hover, and dims inactive settings.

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
