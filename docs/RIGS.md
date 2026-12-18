# PATRIG — declarative visual assemblies

## PATRIG 2 in PAT 1.2.0

Use `patrig 2` for scalar expressions, per-part styles and item anchors. Open the [turntable](../examples/assets/factory/rigs/turntable.patrig) and [client binding](../examples/turntable/TurntableClient.java) side by side. [Full usage guide in Russian](VISUALS-1.1-RU.md).

Declare `let name expression` for an instantaneous value, or `integral name rate` for a continuous clock starting at zero and advancing by the previous rate per tick. Expressions reference earlier declarations and `time`. A part accepts `visible expr` (zero hides descendants), `tint expr` (RGB), `layer solid|cutout|translucent` and `emission expr` (0..15). An `item name parent fixed` node uses the same transforms plus visibility and emission. Supply its stack each frame. Keep one `PatApi.visual(rig)` per instance and sample `frame(root, now)` or use the client-only `PatVisuals.blockEntity` registration which manages state for you.

From a source build, run `java -jar build/libs/pat-core-1.2.0.jar preview examples/assets/factory/rigs/turntable.patrig build/motion.html rpm=24` with a fresh output name. The HTML shows geometry and anchor positions without Minecraft textures.

## PATRIG 1 (still supported)

A `.patrig` file
under `assets/<namespace>/rigs/` describes an immutable hierarchy of ordinary
baked Minecraft models (including models compiled from PATM). It is validated
by the same CPU-only build gate as PAT/PATM. The rig is not a block or entity
registration and does not generate a PNG/JSON asset. The consumer loads the
rig from a UTF-8 stream and supplies visual input values and a root transform.

## Example: a press, driven by its processing progress

```text
patrig 1
input progress 0

part base root factory:block/press_base
    pivot 8 0 8
end
part ram base factory:block/press_ram
    offset 0 16 0
    pivot 8 0 8
    translate 0 -1 0 clamp progress
        key 0 0 smooth
        key 1 8 smooth
    end
end
```

The ram moves eight model units (half a block) at progress 1. At progress 0
it returns to its rest position. The input is supplied by the consumer and
can be smoothly interpolated on the client. A clock may instead be `time`,
which is measured in game ticks. The rig has no access to the game world.

## Grammar and semantics

- `patrig 1` is a grammar header, unrelated to the artifact release version.
- `input NAME DEFAULT` declares a named scalar clock. `time` is the built-in
  tick clock. Explicit values supplied by the consumer override defaults.
- `part NAME PARENT MODEL_ID ... end` declares a part; `root` denotes a
  top-level part. Forward parent references are legal. IDs are ordinary model
  resource IDs, without `models/` or a `.json`/`.patm` suffix.
- `offset X Y Z` sets its translation in parent model units (default 0,0,0).
  `pivot X Y Z` sets the local center of scale/rotation (default 8,8,8).
  Both coordinates and pivots can be outside the original block.
- Inside a part: `rotate X Y Z PLAYBACK CLOCK ... end`,
  `translate X Y Z PLAYBACK CLOCK ... end`, or
  `scale x|y|z|all PLAYBACK CLOCK ... end`.
  Rotation axes are normalized; values are degrees. Translation is the given
  vector multiplied by the sampled scalar (model units). A scale channel
  controls the specified axis/axes; duplicate scale axes are rejected.
- Each channel contains `key TIME VALUE step|linear|smooth` declarations.
  Times start at zero and increase strictly. Interpolation describes the
  outgoing segment. `clamp` holds endpoints, `loop` repeats and `ping_pong`
  reverses at each endpoint. Independent clocks/channels allow multiple
  simultaneous movements and 3D paths. Multiple rotations apply in declaration
  order; translations add; scale applies first, then rotations about pivot,
  then translation, then rest offset, then parent/root transforms.
- Names are ASCII identifiers; comments begin with `//`. Numbers are finite
  decimal values with magnitude at most 1,000,000; scale is 0.125..8. Limits:
  2 MiB source, 100,000 lines, 4,096 parts, 24 hierarchy levels, 128 inputs,
  32 channels (16 rotations) per part and 4,096 keyframes per channel.
  These are defensive limits, not recommended render workload sizes.

## Java core API

```java
PatRig scene;
try (var stream = MyMod.class.getResourceAsStream("/assets/factory/rigs/press.patrig")) {
    scene = PatRig.read(stream);
}
// Parse once, evaluate for the visible assembly using consumer-provided state.
var pose = scene.evaluate(mount.modelTransform(), gameTime + partialTick,
                          Map.of("progress", processingProgress));
```

`PatRig.parse(String)` is also available. `models()` exposes model IDs,
`inputs()` exposes defaults and `rig()` exposes the immutable motion hierarchy.
Invalid input, cycles, bad keyframes and unknown channels/parents fail with
structured diagnostics. The caller supplies valid finite root/time/input
values. The compiler does not verify collision-free trajectories or solve IK.

For convenience use the per-instance `PatApi.animation(scene)` player, with
play/pause, speed, seek and smoothly interpolated named inputs. `PatApi.spin`
and `PatApi.slide` also create reusable one-part rigs directly from Java.
See [VISUAL-API.md](VISUAL-API.md).

## NeoForge client helper

Register all IDs from `PatRigRenderer.modelLocations(scene).values()` in
`ModelEvent.RegisterAdditional`. Create a `PatRigRenderer` with the existing
`ModelBlockRenderer` and scene, and call `render(pose, stack, vertexConsumer,
light, overlay)` from your client renderer. The consumer chooses a suitable
render layer, lighting, render bounds and lifecycle. Select buffers per part with `renderLayers` if the materials need different render layers. Keep the static casing in the chunk model. Share an immutable rig definition, but allocate a player for each independently moving machine.

The consuming mod controls when to read its rig. Reading it once at initialization requires a restart after editing it. To handle resource reloads, deliberately reload definitions and rebuild players. Validation checks model ID syntax. It cannot verify the existence of models in other mods. Rig files do not support includes. Keep them in the mod resources when exporting PNG and JSON.

[Seven tested source files](RECIPES.md) includes a moving part. Run `./test-core.sh` for math, language and example regressions. Use `bash scripts/test-validation-gate.sh` to check that an external build rejects malformed rigs.
