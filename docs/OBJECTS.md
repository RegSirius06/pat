# PAT 3: reusable textures, materials and layers

PAT is still a small graphics language, not Java. `pat 1` and `pat 2` sources
remain valid. `pat 3` adds an optional declaration and inheritance pass before
the existing drawing interpreter. The output is the same ordinary PNG (and
animation metadata) as before. PATC 2 uses this pass to generate connected
surface variants.

## Minimal example

`assets/example/patlib/panels.patlib`:

```text
patlib 3
material Steel
    color base #84929C
    color edge #39434D
end
material Copper extends Steel
    color base #B97B51
end

abstract texture Panel
    size 16 16
    background none
    param material skin = Steel
    param color signal
    param int inset = 3
    param bool enabled = true

    private layer casing
        rect 1 1 14 14 skin.edge
        rect 2 2 13 13 skin.base
    end
    abstract layer details
    layer indicator
        if enabled
            pixel 12 12 signal
        end
    end
end
```

`assets/example/textures/item/meter.pat`:

```text
pat 3
include ../../patlib/panels.patlib
extends Panel
set skin Copper
set signal #59EF83

override layer details
    rect inset 4 w-1-inset 10 #17232C
    repeat i 3
        line 5+i*2 6 5+i*2 8 signal
    end
end
layer glass over
    rect 4 5 11 9 #55BBDF80
end
```

A file containing only `pat 3`, `size` and `layer` declarations is also valid;
inheritance is optional. For a tiny flat texture, PAT 1 or PAT 2 remain simpler.

## Rules

- A `.pat` file produces **one** texture, at its ordinary resource ID. Named
  `texture NAME [extends PARENT]` / `abstract texture NAME [extends PARENT]`
  declarations do not emit separate assets. They can live in `.patlib` files.
- Use `extends PARENT` in a concrete `.pat` file. Only one parent is allowed.
  Children inherit size, background, animation, parameters, fragments and
  ordered layers. A child may explicitly replace size/background/animation.
- An abstract layer is declared as `abstract layer NAME` with **no** body and
  no `end`. A non-abstract texture must supply every abstract layer using
  `override layer NAME ... end`. An abstract texture can remain incomplete.
  An override retains the parent's position in the paint order; a new layer
  is appended. Duplicate declarations or overrides of nonexistent/private
  layers are errors. Use `private layer NAME` for a non-overridable layer;
  private layers still draw normally and can intentionally read public inputs.
- `param int`, `param bool`, `param color` support literal defaults or a
  required value. Every required parameter must be set on a concrete output.
  `set NAME VALUE` is the way to bind or replace an inherited default.
  Integer parameters are signed 32-bit values; booleans are `true`/`false`
  in declarations and behave as 1/0 in existing integer expressions. Color
  parameters accept `#RRGGBB`, `#RRGGBBAA`, `none` or `Material.field`.
  Defaults and sets are literals/references, not arbitrary expressions.
- `param material skin = Steel` defines a material-valued parameter. Its
  default material specifies the required field names. `set skin Copper`
  replaces the entire palette; the replacement must contain every required
  field (by inheritance or by declaring it). Only the contract's fields
  are visible via `skin.field`. Global `Steel.base` references also work.
- Drawing commands, `template NAME [INTEGER_PARAMETERS] ... end`, and `use`
  reuse the PAT 2 interpreter. Templates are declared inside a texture (or
  at top level in the concrete `.pat`) and inherited; duplicate template
  names are rejected. Each layer has its own scope for local `let` variables.
  Numeric and color parameters cannot be redeclared as local variables or
  template arguments. PAT 3 checks numeric variable names even in inactive
  branches. No arbitrary Java calls, heap objects or dynamic dispatch.
- The default layer mode, `replace`, retains last-writer-wins drawing,
  including erasing with `none`. `layer NAME over` draws an isolated layer
  and composites it with straight-alpha source-over; a transparent source
  does not erase the underlying layer. The `over ... end` drawing block
  is also available in PAT 2. Colors are blended numerically in their stored
  8-bit channels (not linear-light color space).
- Libraries marked `patlib 3` can be validated independently, even before
  anything imports them. Legacy libraries still need a consuming source.
  PAT 3 and PATC 2 include each canonical relative file at most once per
  compilation unit, but reject actual include cycles. Paths remain confined
  to a single resource namespace. Source diagnostics retain physical file
  and line positions across library expansion and inherited drawing layers.
- The compiler checks all named texture definitions, even unused classes or
  overridden parent layers. It checks actual coordinate ranges and arithmetic
  for all executed frames of concrete outputs. It does not prove that every
  possible future parameter binding will be semantically safe.
- Limits: 128 named textures/materials per compilation unit; 256 members per
  definition/effective texture/material; parent chains at most 32 levels.
  Existing source, execution, dimensions, animation and draw budgets still
  apply. Connected variants share their work budget. Syntax checks do not
  execute unknown future parameter values or inactive arithmetic.

## Connected material families (PATC 2)

A library intended to read face connection inputs declares `patlib 3 connected`.
It may include ordinary `patlib 3` materials, but cannot be imported into an
ordinary `.pat` source. The connected inputs are `joined_left`, `joined_right`,
`joined_top` and `joined_bottom`, as in PATC 1.

```text
patc 2
include ../patlib/casings.patlib
extends Casing
set skin Copper
```

Like PATC 1, PATC 2 generates 16 surface images and 64 cube-model states. It
requires square opaque textures, power-of-two dimensions up to 128, and
no animation. Several casing variants can share a parent and select one material per row in a [resource family](RECIPES.md).
For mixed-material construction, pass the same namespaced family ID to each
`PatConnectedBlock` (for example `industrial:casings`); the family controls
connection topology only, while each block retains its own PATC texture set.
See [MIXED-MATERIALS.md](MIXED-MATERIALS.md).

## Backends, caching and optimizer

Inheritance, parameter binding and scope checks run on the CPU before
rasterization. Replacement-only layers can use the same compute shader as
PAT 2. Source-over layers may submit separate draws to the configured backend,
then blend on the CPU; subsequent writes to that canvas are on the CPU. This
is intentionally deterministic and **not** a promise of GPU-only compositing.
Every included library is part of the existing
expanded-content cache key, so changes to a parent/material invalidate its
consumers even with a persistent cache.

`optimize` refuses PAT 3 sources, rather than silently replacing the inherited
structure with a flat raster. For an explicit flatten operation, compile to PNG
and import that image. The legacy optimizer behavior is unchanged.

## Limits

Inheritance uses one parent. Imports stay inside the namespace. Use [PAT 4](LANGUAGE.md) for crops, rotation and masks, [PATM 2](MODELS.md) to inherit geometry, and [variants](MACHINES.md) for multiple outputs.
