# PATM 1 — optional text model format

PATM is shorthand for ordinary Minecraft Java cuboid model JSON, not a 3D rendering engine. Place `.patm` in `assets/<namespace>/models/...` and refer to it in standard blockstates/item models without the extension. PAT exposes the corresponding `.json`. Standard JSON models remain supported.

```text
patm 1
texture motor factory:block/motor
texture particle factory:block/motor
ambientocclusion true
element 1 0 2 15 2 14
    faces #motor 0 8 8 16
end
element 3 2 4 13 12 12
    face north #motor 0 0 16 8
    face south #motor 0 0 16 8
    face up #motor
    rotation 8 8 8 y 22.5 false
end
```

Header `patm 1`. Top-level commands: `parent NAMESPACE:PATH`, `texture ALIAS NAMESPACE:PATH` (or `#ALIAS`), `ambientocclusion true|false`, `element X0 Y0 Z0 X1 Y1 Z1`. Element commands: `face DIRECTION #ALIAS [U0 V0 U1 V1 [ROTATION]]`, `faces #ALIAS [U0 V0 U1 V1 [ROTATION]]` (all six faces), `rotation OX OY OZ x|y|z ANGLE true|false` (last argument = rescale), `shade true|false`, `collision true|false`, `end`. Face rotation: 0/90/180/270; element angle: -45/-22.5/0/22.5/45. Decimal coordinates allowed, model box range -16 to 32. UV coordinates 0..16 are normalized model units even for 32×32 textures. Maximum 256 elements. A parent-only item model is supported. Includes may be used for shared declarations.

Static collision is opt-in. Mark solids with `collision true`, then install the shape in your block. See [MACHINES.md](MACHINES.md) for restrictions and mounting.

## Light and render layers

Add top-level `render_type NAMESPACE:PATH` to select a standard NeoForge render
type. Inside an element use `emissive` or `light BLOCK SKY`; after declaring a
face use `face_emissive DIRECTION` or `face_light DIRECTION BLOCK SKY`.
See [VISUAL-API.md](VISUAL-API.md) for the precise semantics and limits.


## PATM 2 geometry inheritance

`patm 2` accepts `model NAME [extends BASE]` definitions closed by `end`. Each element has a name before its six coordinates. Use `override element NAME ...`, `override texture ALIAS ID` and `remove element NAME`. End the file with `export NAME`. A shared `patlib geometry` file contains definitions only. The compiler flattens every declaration and checks alias chains before exporting ordinary JSON. An inherited model must be valid on its own. See [the inherited plate](RECIPES.md).

## Mixed-material connected casings

PATC material selection is per block type. To connect steel, copper and iron blocks while retaining their own textures, construct each with the same `PatConnectedBlock` family ID. See [MIXED-MATERIALS.md](MIXED-MATERIALS.md).
