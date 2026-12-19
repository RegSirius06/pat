# PAT 1.3.0 integration notes

[Русский](API-1.3-RU.md) · [Standalone sample](../examples/assets/orchard/guide.json)

Target Java 21, NeoForge 21.1.268 and Minecraft 1.21.1. Pin the runtime dependency, TOML range and `pat.resources` plugin together. Only `pat-neoforge` belongs in the game alongside your mod. JEI, EMI and REI APIs and the REI support libraries are compile-only. Keep GUI, camera, audio and sky registrations in a client entry point.

## A resource book

Copy `examples/assets/orchard` to `src/main/resources/assets/orchard`. From a client screen action, run the following snippet.

```java
var book = new patgui.Manual(
    net.minecraft.resources.ResourceLocation.parse("orchard:guide.json"),
    "Orchard", rule -> false);
book.bind("minecraft:apple", "orchard:market");
book.theme("orchard:market", patgui.PatTheme.CRYSTAL);
book.open("orchard:market");
```

Use `open(null)` to resume, `catalog()` to list recipes and `Vanilla.manual(id, callback)` to register Ctrl+I by item namespace. Right-click returns to the previous view. Shift-click finds uses. Up to 80 history entries, favorites, contrast and position persist in `config/pat` per player and book. Scene cameras live in the current screen.

A version 1 document has `pages`, optional `names` and `recipes`. Legacy unversioned books with `key` are read as version 0. Supply a stable namespaced `id` and `title`. Pages with `chapter` appear on the `contents` page. The constructor predicate evaluates `requires` before indexing. Rebuild when access changes. Filter sensitive recipes before writing any client resources. Page visibility alone cannot protect data.

Prefix translation keys with `$`. Ordered `parts` support `heading`, `warning`, `text`, `items`, `materials`, `table` (pipe-delimited rows in `items`), `image` (texture `target` and height `value`), `progress` (0 to 1), `link`, `recipe`, `scene` (article, output or scene resource in `target`), `fold` and `end`. Folds have one level. A material entry may include a count such as `minecraft:apple*2`.

## Files

[market.patscene](../examples/assets/orchard/scenes/market.patscene) starts with `patscene 1 ticks`. Each event is `start end layer kind key x0 y0 z0 x1 y1 z1 data`. The interval includes the start and excludes the end. Use 20 ticks per second and layers 0–31. Reusing a key replaces the active object. Kinds include block, item, entity, remove, particle, sound, arrow, line, label, highlight and display. Vanilla living entities are drawn without spawning. No live block entity simulation. Limit books to 256 KiB per scene, 2048 events and 72000 ticks. Call `PatTimeline.parse(text).frame(tick, hiddenMask)` without Minecraft.

[stall.patplan](../examples/assets/orchard/plans/stall.patplan) starts with `patplan 1` followed by `x y z ! namespace:block [substitutes]`. Use `?` for optional cells. `PatBlueprint.parse` and `encode` round-trip the plan. `view` selects origin, quarter turns, reflection, layers, hidden cells and assembly progress. Supply inventory counts and your status function to `materials`.

## Bindings

- `PatProcess.Catalog` exposes `list`, `uses` and `send` per allowed channel. Zero columns means free layout. `Manual.process` adds a process, while `link` enriches a matching legacy variant.
- `PatSurface.face` or a custom affine transform defines shared drawing and picking coordinates. `hit` takes a local point and depth tolerance in pixels. `ray` takes local eye, direction and reach in blocks. Recheck permissions, sight, current block state and enabled controls on the server.
- `PatOverlay.Provider` supplies HUDs, flows, panels and ghosts. Set JVM properties under `pat.hud.<UUID>.<namespace:path>.` with suffixes `compact`, `hidden`, `x`, `y`, `alpha` (0–255) or `scale` (50–200).
- `PatTracks.request`, `restore` and `sample` take the host clock. `joint` solves a two-link chain. `PatFinish` provides approximate surface tinting.
- `PatVehicle`, `PatSky` and `PatAudio` accept camera, sky and active sound suppliers. Sky angles use radians. Stop returning a sound when its source disappears.
- `-Dpat.profile=true` enables CPU counters. Inspect `PatProfile.snapshot()`, `heap()` and `reset()`. Logical mesh submissions cannot measure driver calls or GPU time.

## Tools

```bash
bash test-core.sh
python3 scripts/check-distribution.py
java -jar build/libs/pat-core-1.3.0.jar inspect examples/assets/orchard/scenes/market.patscene
java -jar build/libs/pat-core-1.3.0.jar family 0x996430 0xffdca0 0x331600 7 32 build/copper
python3 scripts/studio.py examples/assets/orchard/scenes/market.patscene
```

Choose a fresh output folder for each family. Studio uses Python 3, Tk and Java 21 on PATH. Pass one or more files. Drag GUI, timeline and blueprint elements in schematic views. The editor keeps the previous preview on validation failure and checks for external edits before saving. `PAT_EDITOR` overrides the default Zed executable.

## Controls and assets in 1.3

- Press 2 in the header or Ctrl+D for a second article. Ctrl+wheel adjusts zoom from 70 to 200 percent. Ctrl+0 resets it. Hover either page to scroll it.
- Add `"parents":{"orchard:market":"orchard:index"}` at the root for a tree up to 16 levels deep. A hidden parent hides its descendants. Register `Discovery.track()` at client setup for inventory and dimension history. Use `item:minecraft:apple`, `dimension:minecraft:the_nether` or `advancement:minecraft:story/root` as a page requirement. Local observations carry no server permissions. Connect a progress bar target using `book.progress("orchard:fruit",.5)`.
- Ctrl+F8 opens HUD placement, effects, optional window skins and CPU counters. Enable CPU, visit the scene and return to export CSV into `config/pat`. Counters accumulate until reset. Draws refer to logical submissions.
- F7 displays a projection. Shift+F7 retargets it. R rotates, M mirrors, X/Y/Z move the anchor. The last two controls in row three select the layer. Hide Y excludes it, Reset restores it. Export visible layers to `config/pat/blueprints` with .patplan. Close with OFF and press F7 to reimport. Local filenames use lowercase ASCII letters, digits, hyphens and underscores. Up to 100 files, 8 MiB each, 1024 cells per imported plan.
- Ctrl+Enter in Studio opens the line inspector. Pick colour edits a hex swatch. History retains up to 24 validated snapshots per tab. Use the slider to choose a book page or a time. Orbital and amplitude previews are schematic. Studio does not play audio.

### Client example

[ambience.json](../examples/assets/orchard/ambience.json) defines a ring and trail through texture copies. Angles use radians, periods and cooldowns use ticks. Use period 0 for a static orbit. Invoke play at an animation cue. Supply dimension, player and position from your mod.

```java
var id = net.minecraft.resources.ResourceLocation.parse("orchard:ambience.json");
pat.neoforge.PatSky.register(dimension,
    pat.neoforge.PatAmbience.sky(id, (level, partial) -> level.getDayTime() + partial));
pat.neoforge.PatAmbience.play(id, player.getUUID(), position,
    net.minecraft.sounds.SoundSource.NEUTRAL);
```


## Additions in 1.3

Copy [OrchardClient.java](../examples/OrchardClient.java) to the orchard package and examples/assets/orchard to the resource root under assets/. Create one OrchardClient near a barrel and call close on world exit. The example includes nine path styles, an item, a lever, two instruments and an exclusion zone. Call book().open("orchard:market") for an illustrative apple packing process. It only exists in the book and scene.

- In a process cue the last field is a key registered by Manual.demonstrate. Only SCENE-enabled entries are accepted. Scene parsing starts on first display. After F3+T the old timeline remains visible until a successful refresh. Rebuild the Manual to change the article index.
- Supply 2–1024 world points without zero-length segments to PatOverlay.Flow. Specify intensity as a fraction and colours as ARGB. Give each branch its own rate, ITEM a stack and RIBBON a texture. Retain the Flow while the inputs are unchanged. Provider.reserved declares exclusions in scaled GUI coordinates. The HUD skips a card if there is no space. Derive a scoped theme with keys like ghost.MISSING, highlight, panel and selection. Effect.distortion adds up to 4.5 percent FOV modulation and has its own Ctrl+F8 toggle.
- Call register once for a dimension and cart type that your mod owns. Place riders on the server. PatVehicle.Pose uses visual offsets in blocks and angles in degrees. The animate example drives [rover.pate](../examples/assets/workshop/visuals/rover.pate). Toggle [equipment parts](../examples/assets/workshop/visuals/modules.pate) with visor_on, mask_on and pack_on. For bipeds pass half the stance width and leg length in blocks to PatGait.sample. Restore an animation track with its original start tick after chunk load.
- PatAudio.Track uses the owner and channel pair as a lease. Return an empty list when removed. PatAudio.levels reports current pitch and volume on the client thread. PatSky.outline accepts a star-shaped path around the texture centre with vertex coordinates in the range −1 to 1.
- In Studio, drag cards on a copy of config/pat/preferences-<UUID>.properties saved by Ctrl+F8. Structure selects settings for the field editor. Preview shows relative offsets from an example anchor. Restore the edited file while the game is closed. Pencil appends a pixel directive. Click it again to exit. Sound profile controls visualise gain and pitch without audio playback.

Run `python3 scripts/migrate-book.py orchard old.json new.json` to persist stable IDs from a v0 index. Legacy keys are preserved and article links rewritten. The destination must be a new file. Legacy books remain readable without conversion.

## Resource migration and block materials

Run from the project root using Java 21 and Python 3.9+. Use a new target directory outside the input. In the packaged SDK both scripts and the CLI JAR live under tools. Omit --book when there is no manual, or repeat it for multiple manuals.

~~~bash
python3 scripts/migrate-resources.py build/libs/pat-core-1.3.0.jar src/main/resources ../upgraded --book assets/orchard/guide.json
python3 scripts/test-migration.py build/libs/pat-core-1.3.0.jar
~~~

The converter accepts PAT, PATC, PATRIG and PATGUI v1 and explicitly selected Manual v0 files. PAT 2–4 remain valid separate dialects. GUI rows expand to cells. Original layout comments stay in the source. Both trees are validated, layout coordinates and slot indices are compared, and generated texture and connected-block bytes must match. Unsupported commands, changes in generated assets, book ID collisions and symlinks stop conversion before publication. Keep the originals until checked in game.

On the client the PatVisuals.blockEntity overload takes a final Function<T,List<Accent>> provider. PatVisuals.Accent.box(x,y,z,w,h,d,argb,emission) uses 16 units per block and light 0–15. Cache immutable lists per visible state. Keep simulation and permissions in the consumer. For interactive panels, send Control.action() to your server handler and verify the ray, block, state and permissions before committing.
