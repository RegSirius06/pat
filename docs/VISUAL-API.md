# PAT visual API: connected shells, emission and animation

PAT owns generated visual resources
and reusable animation math. Consumers own machine graphs, block registration,
collisions, block entities, logistics and networking. The API works on Java 21.

## Connected opaque full-cube shells (`.patc`)

Place `assets/<namespace>/blockstates/<block_id>.patc` in your mod. Example:

```text
patc 1
size 16 16
background #84929C
if joined_left==0
    line 0 0 0 15 #39434D
end
if joined_right==0
    line 15 0 15 15 #39434D
end
if joined_top==0
    line 0 0 15 0 #39434D
end
if joined_bottom==0
    line 0 15 15 15 #39434D
end
```

The rest of the file uses PAT 2 syntax and can include local `.patlib` files.
Four read-only integer variables (`joined_left`, `joined_right`, `joined_top`,
`joined_bottom`) are 0 or 1 and refer to **the face's own UV axes**. The compiler
executes all 16 possible combinations, even those not used in the current world.
A surface must be opaque, static and square, with a power-of-two size <=128.
All variants share one bounded compiler work budget.

For each `.patc` source PAT generates exactly 16 PNG sprites, 64 baked cube model
JSONs, one blockstate JSON, and one item model JSON. It stores these in the same
low-priority virtual pack as ordinary PAT textures. Paths under `textures/block/
pat_connected/<block_id>/` and `models/block/pat_connected/<block_id>/` are reserved
for this descriptor. Do not ship overlapping PAT/PATM sources; validation rejects
these conflicts. Ordinary resource packs may override the generated outputs.
The whole set is content-addressed, including the descriptor ID and expanded
library contents, and is cached atomically as one group. An invalid variant
omits the whole group at runtime and fails build-time validation.

Register the block and its item normally. On NeoForge use the optional base
`pat.neoforge.PatConnectedBlock`:

```java
var casing = BLOCKS.registerBlock("casing", PatConnectedBlock::new,
    BlockBehaviour.Properties.of().strength(2));
ITEMS.registerSimpleBlockItem(casing);
```

The registry name must match the descriptor's relative path. Six standard
BooleanProperties represent the six neighbors. Placement and neighbor updates
select the correct state; structure rotations and mirrors rotate those flags.
No block entity, ticker, world scan, per-block texture compilation or per-frame
special renderer is needed. The vanilla chunk renderer uses already baked models.
The default connects only to the same block. A subclass can override `canConnect`
for compatible visual families. Both ends must agree; the predicate must not
read derived connection flags (avoid feedback loops). For consumer-controlled
placement or world generation, `withConnections(state, level, pos)` returns
an updated state without mutating the world. Use normal neighbor notifications.

`PatConnected.bit`, `joined`, `faceMask` and `stateVariant` expose the pure
connection-mask operations for custom models. Bit order is DOWN, UP, NORTH,
SOUTH, WEST, EAST; face-local bits are left, right, top, bottom. Internal joined
faces are absent, and remaining faces use vanilla `cullface` and UV orientation.

This first connected implementation is for solid full cubes, not general CTM
with diagonal corner rules, incomplete shapes or connected glass.
It uses six properties (64 states per registered block), not a dynamic custom
model loader. Do not multiply these flags by hundreds of unrelated blockstate
properties. Cross-chunk and bulk placement behavior need real-client testing.
Physical multiblock membership and placement legality remain consumer logic.

## Emission and transparent layers (`.patm`)

```text
patm 1
texture skin factory:block/lamp
texture particle factory:block/lamp
render_type minecraft:cutout
element 3 3 3 13 5 13
    faces #skin
    emissive
end
```

- `emissive`: element-wide fullbright, equivalent to light 15 15, with shade
  disabled by default (an explicit `shade` can override it).
- `light BLOCK SKY`: element-wide override, integer levels 0..15.
- `face_emissive DIRECTION` / `face_light DIRECTION BLOCK SKY`: per-face
  override, after declaring that face. Face overrides take precedence.
- `render_type NAMESPACE:PATH`: optional standard NeoForge model render type,
  e.g. `minecraft:solid`, `minecraft:cutout`, `minecraft:translucent`.

These compile into NeoForge model `neoforge_data`, not custom shaders. Emission
only changes the rendered surface brightness; it does not light nearby blocks
or provide bloom. A mod that wants real world light must register an appropriate
block light level. Use separate geometry for glowing segments, rather than
placing duplicate coplanar faces over each other. See official NeoForge 1.21.1
model documentation: https://docs.neoforged.net/docs/1.21.1/resources/client/models/

For moving parts the client helper `PatRigRenderer.renderLayers` lets the
consumer choose a vertex buffer per named part. Keep opaque, cutout and
translucent geometry in separate parts when mixing layers; automatic render-type
inference and sorting across arbitrary translucent objects are not implemented.
Existing `render` still draws to a single supplied buffer. In-game emissive
rendering (including moving geometry) needs acceptance on real NeoForge.

## Animation API

A rig (`PatRig`) is immutable and reusable across all instances of a machine.
Complex assemblies use `.patrig`; for common single-part motions PAT also
provides two presets:

```java
import pat.PatApi;
import pat.PatAssets.Key;
import pat.PatTransform.Vec3;

var rotorRig = PatApi.spin(new Key("factory", "block/rotor"),
    new Vec3(0, 1, 0), new Vec3(8, 8, 8), 20); // Y axis, 20 ticks/revolution
var pistonRig = PatApi.slide(new Key("factory", "block/piston"),
    new Vec3(0, 1, 0), 8); // travel 8 model units = half a block
```

For each independently animated machine, create one player. The caller supplies
one consistent clock in ticks, including partial ticks on the client. Players
are not shared between instances and must be used on their owning thread.

```java
import pat.PatMotion.Interpolation;

var animation = PatApi.animation(pistonRig); // store once per visual instance
animation.transition("progress", 1.0, 20, now, Interpolation.SMOOTH);
// Call transition only when the target changes, not every render frame.
var matrices = animation.pose(mount, now + partialTick);
```

The player supports `play(now)`, `pause(now)`, `speed(multiplier, now)`,
`seek(phase, now)`, `set(name, value)`, `resetInput(name)` and `transition(name,
target, durationTicks, now, interpolation)`. Changes of speed and pause/resume
are continuous; negative speed reverses the time channel. `seek(0, now)` starts
a local timeline. The default time channel initially equals the external clock.
Named input transitions use that external clock independent of the time
channel's pause/speed, so a machine can still finish changing an input while its
idle rotor is paused. `set` is immediate. `PatApi.pose(...)` is the stateless
alternative when the consumer already owns time and inputs. Preset `slide`
uses the `progress` input and clamps to [0,1], with normalized direction.

No automatic tick loop, event listener, synchronization or world state is
created. The server still owns gameplay state. A client renderer may call
`PatRigRenderer.render(animation, root, now, stack, buffer, light, overlay)`
after registering the corresponding rig model IDs. Render bounds are caller
responsibility. See [RIGS.md](RIGS.md) for complete PATRIG grammar.

## Named visual states

For common machine modes, use `PatStateController` rather than manually transitioning every rig input at every call site:

```java
var animation = PatApi.animation(rig);
var states = PatApi.states(animation)
    .state("idle", Map.of("progress", 0.0, "glow", 0.0))
    .state("running", Map.of("progress", 1.0, "glow", 1.0))
    .state("overheated", Map.of("progress", 0.2, "glow", 1.0))
    .build("idle");

states.transitionTo("running", 12, gameTime, Interpolation.SMOOTH);
```

One `PatAnimation` and `PatStateController` belongs to one animated instance (for example one BlockEntity). Immutable `PatRig` definitions can be shared. Missing values in a named state use the rig's declared defaults. The controller does not tick, access the world, persist state or send packets; the consuming mod owns those responsibilities.

## Connected families and assemblies

`PatConnectedBlock(Properties, "namespace:family")` allows different block types/materials to join one visual family. Each block keeps its own PATC texture set; the family only determines topology.
See [MIXED-MATERIALS.md](MIXED-MATERIALS.md).

`PatApi.assembly(plan, ticks, initial)` creates one reversible visual player per instance. Use `Plan.preserve(cells)` to retain each material and placement, or provide a replacement layout and pivot. `frame.draw` uses the built-in transition. `frame.drawAt` accepts a custom root. The consumer decides which event triggers a transition and when it changes the world. Read [Machines](MACHINES.md) for full examples.
