# PAT release history

## 1.2.0

- Integrated PAT GUI, automatic and fixed layouts, named slot and button artwork, charts and title screen gallery.
- Added HUD, tooltips, item poses, edge effects, construction guides, searchable books, bitmap fonts and profession layers.
- Added recipe panel adapters as examples for JEI, EMI and REI.
- Added the optional PAT Guild mod with an engineer, workstation, native trades and server tests.
- Remove the preliminary pat-gui JAR. Consumers pinned to exactly 1.1.0 must update their dependency before upgrading.

[Русское руководство](docs/GUI-1.2-RU.md)

## 1.1.0

Minecraft Java 1.21.1 · NeoForge 21.1.268 · Java 21

- PATRIG 2 adds formulas, persistent rotation, per-part materials and live item slots. PATRIG 1 remains supported.
- PATE scenes support hierarchical animation, armor joints, dynamic textures, UV motion and distance-based detail.
- Structure rules generate panels, corners, seams and lining. Six-direction connectors, branching plants and reversible debris include runnable examples.
- Displays, fluid volumes and PATFX emitters can use live machine inputs.
- PAT Studio previews scenes and exports PNG, GLB and glTF. The HTML viewer previews PATRIG motion.

### Updating from 1.0.0

Replace the runtime JAR on both sides when using the common API. Update exact dependency pins to `[1.1.0]` and the Gradle plugin to `1.1.0`. Keep one copy of PAT. Existing machines need explicit scene registration to use the new renderer.

[Русское руководство по обновлению](docs/FEATURES-1.1-RU.md) · [Примеры](examples/assets/workshop/visuals)

### Verification scope

The test suite covers the core, asset pipeline, model generation and animation. Client checks use a separate NeoForge demo screen with software OpenGL. World gameplay, multiplayer, dedicated servers and external shader packs still need separate testing.

## 1.0.0

Initial PAT runtime, resource compiler, Gradle integration and animation API.
