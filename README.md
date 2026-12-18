# PAT · Picture as Text

**1.2.0** · Minecraft Java **1.21.1** · NeoForge **21.1.268** · Java **21** · [MIT](LICENSE)

[Русское руководство](README-RU.md) · [Tested examples](docs/RECIPES.md) · [Gradle setup](docs/VALIDATION.md) · [Java API](docs/VISUAL-API.md)

PAT lets mod authors describe pixel art, connected surfaces and cuboid models in text. A single template can produce a steel casing, a copper casing and an iron casing. Place the three next to each other and they can share edges while keeping their own colors.

PAT also provides helpers for articulated models, reversible assembly transitions, static collision shapes and snapshots of multiblock materials. The consuming mod registers its blocks, chooses which neighbors connect and controls gameplay.

[Download 1.2.0](https://github.com/RegSirius06/pat/releases/tag/v1.2.0) · [Changelog](CHANGELOG.md)

## Interfaces in 1.2

PAT GUI is now built in. Use F8 at the title screen to inspect layouts. Read the [Russian interface guide](docs/GUI-1.2-RU.md) or start with the [free layout](src/main/resources/assets/patgui/gui/alloy.patgui). Optional [PAT Guild](pat-guild) adds an engineer with native trades and a workstation. Install its separate JAR on both sides only when you want this example content. Remove the old standalone PAT GUI prototype.

## Scenes and PAT Studio

Open the [animated turntable](examples/assets/factory/rigs/turntable.patrig) or explore [procedural plants](examples/assets/workshop/visuals/grove.pate), [articulated armor](examples/assets/workshop/visuals/exosuit.pate) and [automatic multiblock panels](examples/assets/workshop/visuals/assembly.pate). From the unpacked tools directory, run

```bash
java -jar tools/pat-core-1.2.0.jar validate examples
java -jar tools/pat-core-1.2.0.jar preview examples/assets/workshop/visuals/drive.pate
```


[1.1 examples and integration notes (RU)](docs/FEATURES-1.1-RU.md) · [PATRIG 2](docs/RIGS.md)

See the [scene and Studio guide in Russian](docs/SCENES-RU.md) and [runnable examples](examples/assets/workshop/visuals). The command-line JAR now also runs `preview`, `render` and `export`. Existing PATM files still compile to vanilla models. The new scene interpreter lives in the Java core and the game adapters are physical-client only. Mods pinning exactly [1.0.0] must update their dependency range.

## For players

Install `pat-neoforge-1.2.0.jar` in the instance's `mods/` folder when a mod requires PAT. Use matching versions on the client and server for mods that reference the common Java API. PAT by itself adds no blocks, items, machines, creative tabs or world generation.

The CLI and build plugin belong in a developer's toolchain. Leave them outside `mods/`.

## First texture

In a mod with namespace `factory`, save this file as `src/main/resources/assets/factory/textures/item/meter.pat`.

```text
pat 2
size 16 16
background none
animation 4 5
rect 2 2 13 13 #1C2832
outline 2 2 13 13 #87A0AE
line 7 9 5+t*2 5 #FFA145
pixel 7 9 #FFE1B7
```

The hand moves across four frames, each lasting five ticks. The origin is at the top left. The transparent border lets the item silhouette show through. For a registered `factory:meter` item, create `assets/factory/models/item/meter.json` under the same resources root.

```json
{"parent":"minecraft:item/generated","textures":{"layer0":"factory:item/meter"}}
```

At resource load the client compiles the source to a virtual PNG and its animation metadata. Minecraft loads both through the normal resource manager. Higher-priority PNG and JSON packs can override the generated files. PAT discovers source files in installed mods. It does not scan arbitrary external resource packs for PAT programs.

## Add PAT to a NeoForge mod

Copy the runtime JAR into the consuming project's `libs/` directory. Add the dependency inside its existing `build.gradle` configuration.

```groovy
dependencies {
    implementation files('libs/pat-neoforge-1.2.0.jar')
}
```

Declare the runtime dependency in `src/main/resources/META-INF/neoforge.mods.toml`. Replace `factory` with your mod ID.

```toml
[[dependencies.factory]]
modId="pat"
type="required"
versionRange="[1.2.0]"
ordering="AFTER"
side="BOTH"
```

Use `CLIENT` only for a purely client-side integration. Keep rendering classes out of common-side code. Declare PAT separately for players installing your mod.

### Reject invalid files at build time

Apply the optional `pat.resources` Gradle plugin. If the PAT checkout sits at `../pat`, add `includeBuild('../pat/pat-gradle-plugin')` inside the existing `pluginManagement` block in `settings.gradle`. Add `id 'pat.resources'` to the consuming project's `plugins` block. The [binary setup](docs/VALIDATION.md) works without a neighboring checkout.

- `validatePat` checks all configured Java source sets on the CPU. Invalid programs fail normal resource processing and packaging.
- `exportPat` writes generated resources to `build/pat-export/<sourceSet>/assets/`. The plugin keeps this output separate from packaged sources.
- Diagnostics include file and line information when available. Errors in family members identify the affected variant. External model references still need an in-game check.

## Reference

| Goal | Format or API | Guide |
|---|---|---|
| Draw pixels, gradients, matrices or animated sheets | `.pat` | [Drawing language](docs/LANGUAGE.md) |
| Share typed parameters, palettes and layers | `.patlib` | [Materials and inheritance](docs/OBJECTS.md) |
| Compose images and generate families of sibling IDs | PAT 4, `.patv` | [Seven tested files](docs/RECIPES.md) |
| Define model geometry, UVs and lighting | `.patm` | [Models](docs/MODELS.md) |
| Join surfaces across materials | `.patc`, `PatConnectedBlock` | [Connection families](docs/MIXED-MATERIALS.md) |
| Preserve a structure or install static hitboxes | `PatBlockSnapshot`, `PatShapes` | [Machines](docs/MACHINES.md) |
| Mount, rotate, translate and scale parts | `.patrig`, `PatApi` | [Rigs](docs/RIGS.md) · [Transforms](docs/MOTION.md) |
| Transition between named states | `PatStateController`, `PatAssembly` | [Visual API](docs/VISUAL-API.md) |
| Check performance and GPU fallback | CLI, OpenGL | [Benchmark](docs/PERFORMANCE.md) · [Raster backend](docs/GPU.md) |

## Build from source

Use JDK 21. The Linux bootstrap requires Bash, curl, unzip and sha256sum. The first build downloads Gradle 9.2.1, the NeoForge toolchain and game dependencies. With an existing Gradle 9.2.1 installation, substitute `gradle` for `./gradle-local.sh`.

```sh
./gradle-local.sh clean build --console=plain
./gradle-local.sh :pat-gradle-plugin:publish
```

| Output | Purpose |
|---|---|
| `build/libs/pat-neoforge-1.2.0.jar` | Runtime library |
| `build/libs/pat-core-1.2.0.jar` | Standalone Java compiler and validator |
| `pat-gradle-plugin/build/repository/` | Local Maven repository with the plugin and its marker |

The plugin's publish task writes to the local filesystem. [Testing](docs/TESTING.md) explains how to check the library and a consuming mod independently.

## CLI

Run these commands from a consuming project after placing the CLI JAR in `tools/`. The single-file commands expect matching local input files.

```sh
java -jar tools/pat-core-1.2.0.jar validate src/main/resources
java -jar tools/pat-core-1.2.0.jar batch src/main/resources build/export
java -jar tools/pat-core-1.2.0.jar compile meter.pat meter.png
java -jar tools/pat-core-1.2.0.jar model motor.patm motor.json
java -jar tools/pat-core-1.2.0.jar import meter.png restored.pat
java -jar tools/pat-core-1.2.0.jar optimize restored.pat compact.pat
```

Use `batch` for multi-output families and a fresh output directory to avoid stale files. Import treats the PNG as a still. The optimizer works on PAT 1 and 2. Use explicit export and import if you want to flatten a layered source.

## Resource limits and runtime behavior

The compiler limits a source to 2 MiB, a sheet to 4,194,304 pixels and each axis to 4096 pixels. A texture has at most 256 frames. The loader allows 16,384 effective sources, 65,536 virtual files and 128 MiB of generated data. The default cache uses up to 32 MiB in memory and 256 MiB on disk under `cache/pat-v3/`. Included content contributes to cache keys.

The CPU parses programs and prepares drawing operations. An optional OpenGL 4.3 compute shader rasterizes eligible work. Automatic mode can keep small inputs on the CPU. There is no native Vulkan compute path. Graphics stay on the client. The common API can load static collision geometry from bundled models on both sides.

## Contributing and license

Read [CONTRIBUTING.md](CONTRIBUTING.md) for the test commands and reporting checklist. PAT is distributed under the [MIT License](LICENSE). See [NOTICE](NOTICE) for third-party boundaries. This is an independent project with no affiliation to Mojang or Microsoft.
