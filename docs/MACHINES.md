# Machines in PAT 1.2.0

## Generate a family

Save this as `assets/factory/textures/block/metals.patv`.

```text
variants 1
variant steel 84929C
variant copper B97B51
variant iron 8B969E
source
pat 1
size 16 16
background #@material@
line 0 0 15 0 #DDDDDD
```

This produces `factory:block/steel`, `factory:block/copper` and `factory:block/iron`. Each row declares a sibling ID and a material token. Use `@id@` and `@material@` inside the program. PAT replaces tokens literally in one pass. Library paths are resolved before substitution. Keep includes and external image paths literal.

| Folder under the namespace | Program after `source` | Generated siblings |
|---|---|---|
| `textures/` or `pat/` | PAT 1–4 | PNG and optional animation metadata |
| `models/` | PATM 1 or 2 | Model JSON |
| `blockstates/` | PATC 1 or 2 | Blockstate, item model, 64 model variants and 16 sprites per row |

The output stays in the same relative subfolder. Use 1–64 unique rows. IDs match `[a-z0-9_][a-z0-9_-]{0,63}`. Materials match `[A-Za-z0-9_]{1,64}`. Use lowercase values in resource paths. A PAT 3 material parameter or PATC 2 skin can refer to a named material such as `Copper`. The header uses UTF-8, blank lines and `//` comments. The normal 2 MiB program cap also applies after substitution. Each family has a budget of 8,388,608 characters for the expanded input length times the row count. The loader bounds shared family text and line maps by an estimated 128 MiB. Each row counts towards the 16,384 source limit. The generated pack has a separate 65,536 file and 128 MiB limit.

See [the tested casing family](RECIPES.md). Use `validatePat` to catch missing materials, syntax errors in individual rows and duplicate generated IDs. Use `exportPat` or CLI `batch` to compile families. Single-file CLI commands accept one ordinary program. Register each block/item in your own mod.

## Keep mixed materials through assembly

Connected surfaces use six neighbor properties. Matching family IDs remove internal faces while each original block keeps its skin. For machines that keep their individual blocks in the world, those block states are the source of truth. If a controller replaces the blocks, capture them before changing the world. The following snippets belong to the controller, its save/load hooks and a client renderer respectively.

```java
var original = PatBlockSnapshot.capture(level, controllerPos, absolutePositions);
tag.put("PatCells", original.save());
```

```java
var saved = PatBlockSnapshot.load(tag.getList("PatCells", Tag.TAG_COMPOUND));
var plan = saved.plan(java.util.function.Function.identity());
var player = PatApi.assembly(plan, 12, alreadyFormed);
```

```java
player.setAssembled(formed, gameTime);
PatAssemblyRenderer.renderBlocks(player.frame(gameTime + partialTick),
        poseStack, buffers, packedLight, overlay);
```

Import `pat.PatApi`, `pat.neoforge.PatBlockSnapshot` and `net.minecraft.nbt.Tag` in the relevant code. Keep `pat.neoforge.PatAssemblyRenderer` on the physical client. Build the player once per instance. Synchronize saved states on initial tracking and when they change. Use one clock for transitions and samples. Submit ordinary baked blocks with the pose stack at the controller origin. Hide the original meshes if the renderer draws copies. The helper uses the supplied light and empty model data. Custom block entity renderers, dynamic tint and per-cell lighting need consumer-specific handling.

The immutable snapshot holds 1–4096 unique offsets, registry IDs and state properties. It excludes inventories, fluids stored in tanks, block entity data, ownership and energy. Keep those in your own save format. Validate the structure and loaded chunks before capturing. Plan for missing mod IDs when migrating saves. `plan(mapper)` can select a shell model for each state. `Plan.preserve` leaves cells in place. Animate a latch with `frame.progress()` or supply replacement cells and a pivot to `new PatAssembly.Plan<>(...)`.

## Install collision from the same geometry

Save `assets/factory/models/block/motor.patm` and use the steel texture above.

```text
patm 1
texture shell factory:block/steel
texture particle #shell
element 1 0 2 15 3 14
    faces #shell
    collision true
end
```

```java
private static final VoxelShape SHAPE = PatShapes.load("factory", "block/motor");

@Override
protected VoxelShape getShape(BlockState state, BlockGetter level,
                              BlockPos pos, CollisionContext context) {
    return SHAPE;
}
```

Use `pat.neoforge.PatShapes` after mod discovery. Load a concrete bundled `.patm` from the named mod once during registration. Keep this file when shipping precompiled resources. Both sides read the same file. A resource pack can change appearance only. Vanilla blocks normally derive collision from the outline. Override `getCollisionShape` explicitly if your block separates them. An unmarked model produces an empty shape. PATM 2 applies inheritance, removal and overrides before collecting solids from the exported model. Vanilla JSON parents are opaque to this pass. A `.patv` generates virtual resources only. For a family with shared collision, keep a separate concrete PATM inheriting the same geometry library.

Each enabled element must be an unrotated box with positive volume inside `0..16`. The marker is absent from JSON. Keep animated or decorative elements unmarked. For wall and ceiling mounting use `PatCollision.load(path).mounted(new PatTransform.Mount(support, roll))` and pass it to `PatShapes.of`. Cache the 24 possibilities. `support` points toward the support, with roll from 0 to 3. Render with the same mount. Dynamic collision and moving objects need an explicit physics policy in the consuming mod.

## Choosing an animation

Use a sheet for a flashing display, a [rig](RIGS.md) for moving parts, and [PatApi](VISUAL-API.md) for speed, state changes and transitions. For a flying vehicle apply motion at the entity renderer root, then sample the rig for its doors and landing gear. Drive the root from the synchronized entity transform. Keep the static world casing in the normal chunk renderer. Avoid a new texture for every combination of materials or animation phase.
