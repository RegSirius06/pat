# PAT release history

## 1.3.0

Adds optional block entity accents, reuses local transforms and per-face normals, and migrates legacy resources to a separate directory with output checks.

Adds branching flow styles, reserved HUD regions, process cues, lazy scene refresh, ground sampling, passenger poses, cloud layers, mixer diagnostics and Studio structure, pencil and HUD controls.

Resource manuals, illustrated timelines, process cards, panel hit testing, blueprints, material families, camera and sky providers, opt-in styling, sound tracks, CPU counters and a separate Tk editor. Added two-page reading, discovery rules, optional viewer adapters, in-game projection controls, per-panel settings, ambience profiles and CSV export. See [API notes](docs/API-1.3.md) for limitations.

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
