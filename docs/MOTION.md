# PAT motion and mounting

`pat.PatTransform` and `pat.PatMotion` provide Java 21 model-space math independent of the game.

## Coordinates and mounting

One Minecraft block is 16 model units. Local +X is east, +Y is up, +Z is south. Coordinates use column vectors and right-handed rotations in degrees. Author a mountable model with its base at local `y=0`, facing local north (`-Z`). `Mount(support, roll)` points toward the support, not away from it. `DOWN` is floor mounting; `UP` is ceiling mounting; the four horizontal directions are walls. `roll=0..3` rotates the model about local +Y in quarter-turn increments. At roll 0 local north maps to world north for floor/ceiling, and world up for wall mounts. All 24 orientations are exact proper rotations about the block center `(8,8,8)`.

`mount.toWorld(localFace)` and `toLocal(worldFace)` convert visual ports, texture/UV face rules and connectivity flags. `mount.modelTransform()` places the local base against the nominal support face. `mount.modelTransform(offset)` translates the oriented model toward its support by that signed distance, in model units. This permits a consumer-authorized offset of e.g. 8 for a lower slab, but neither API chooses valid support nor checks placement/collision. The consuming mod owns those gameplay rules and must supply matching shapes, especially for moving assemblies.

`Contact(touchesSupport, joinsVisualGroup, fullyOpaqueCovered)` gives `EXPOSED`, `FLUSH` or `JOINED` base variants. A full opaque contact may cull the mounting face; partial or transparent support must not. The consumer supplies contact facts; PAT must not query the world each frame. Future PATM/render bindings will select actual meshes/textures from this information. The core currently returns the orientation and contact decisions only.

## Hierarchical motion

`Affine` is an immutable 3x4 matrix. `A.multiply(B)` means apply B first and A second. `point()` includes translation, `vector()` does not. Rotation accepts any nonzero finite axis, and the pivot can lie outside the part/block. `Pose` has translation, ordered axis-angle rotations and positive scale. The transform of a part is:

```
world(part) = world(parent) * rest * T(offset) * T(pivot) * R * S * T(-pivot)
```

`rest` maps part-local coordinates to parent coordinates. Translation uses the rest-local axes; rotations are applied in the listed order, after scale; pivot is part-local. The root transform can be a `Mount.modelTransform()` with an additional world placement. Do not confuse model units with world blocks. Non-uniform scales are supported mathematically; future rendering must transform normals correctly. Mirroring/negative or zero motion scale is not supported by `Pose`.

Example (pure Java; not a PATM source file):

```java
import pat.PatTransform.*;
import pat.PatMotion.*;
import java.util.List;
import java.util.Map;

var rig = new Rig(List.of(
    new Part("base", null, Affine.IDENTITY, new Vec3(8, 0, 8)),
    new Part("arm", "base", Affine.translation(new Vec3(8, 4, 8)), Vec3.ZERO),
    new Part("grip", "arm", Affine.translation(new Vec3(0, 10, 0)), Vec3.ZERO)
));
var mount = new Mount(Direction.WEST, 0);
var poses = Map.of(
    "base", new Pose(Vec3.ZERO, List.of(new Rotation(new Vec3(0, 1, 0), 30)), Vec3.ONE),
    "arm", new Pose(Vec3.ZERO, List.of(new Rotation(new Vec3(0, 0, 1), 45)), Vec3.ONE),
    "grip", new Pose(new Vec3(0, 3, 0), List.of(), Vec3.ONE)
);
var transforms = rig.evaluate(mount.modelTransform(), poses);
```

A rig is validated and sorted parent-first at creation, then evaluated in one pass. Invalid/missing parents, cycles, duplicate names and unknown pose targets fail. Missing pose entries mean identity; no hidden time or world state. Limits: 4,096 parts per rig and 16 ordered rotations per pose. This is a safety bound, not a measured frame-time target.

## Keyframes

`Track` is a scalar curve with 1..4096 sorted keyframes starting at tick 0. Each key specifies the interpolation of its outgoing segment: STEP, LINEAR or SMOOTH (smoothstep). Playback can be CLAMP, LOOP or PING_PONG. Loop intervals are half-open: sampling an exact cycle boundary returns the first key. Ping-pong includes the final key. Sample fractional ticks for smooth animation. Angle channels are unwrapped (0 to 720 means two turns); the matrix constructor handles conversion to a rotation. Independent X/Y/Z tracks can describe paths or slides. No implicit shortest-path quaternion interpolation, inverse kinematics, world physics or GPU rendering is supplied by these classes.

## Integration

[RIGS.md](RIGS.md) covers the rig language. [MACHINES.md](MACHINES.md) covers placement and static shapes. Profile active motion with [PERFORMANCE.md](PERFORMANCE.md).
