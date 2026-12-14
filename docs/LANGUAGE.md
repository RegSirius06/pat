# PAT language reference — versions 1 and 2

UTF-8, line-based. `//` starts a comment. Empty lines are ignored. Keywords are case-sensitive; coordinates use the top-left origin, x to the right, y downward. Pixel coordinates start at 0. Drawing operations replace pixels in order; the last write wins, including transparent pixels. This is replacement, not alpha blending.

## Header

```text
pat 2
size 32 32
background none
animation 12 3 interpolate
palette
    S #728591
    L #D2E0E2
    D #26323C
    clear none
end
```

`pat 1` is supported for old files: static textures, optional background, optional palette, primitive commands `pixel`, `line`, `rect`, `outline`, `matrix`. Use `pat 2` for additional features. `size WIDTH HEIGHT` is required. `background COLOR` is optional (transparent by default). `palette ... end` defines names for literal colors. `animation FRAMES TICKS [interpolate]` is optional in v2. Each frame has the declared width and height; frames are generated independently with the variable `t`, starting from 0. The output is a vertical sheet; standard `.png.mcmeta` is generated automatically. `interpolate` asks Minecraft to interpolate between adjacent frames. For ordinary Minecraft textures prefer resolutions compatible with its atlas/mipmap rules; PAT supports rectangular canvases independently of that.

## Colors

- `#RRGGBB` (opaque), e.g. `#FF0000`.
- `#RRGGBBAA`, e.g. `#00FF0080` (alpha 128).
- `none` or `.` — fully transparent `#00000000`.
- A palette identifier, e.g. `S` or `steel`.
- v2: `rgb(R,G,B)` and `rgba(R,G,B,A)`, each argument an integer expression between 0 and 255. No spaces inside an expression/color formula. Palette definitions use literals, not formulas. Background color formulas may use `w,h,t,frames`.

## Drawing commands

| Command | Meaning |
|---|---|
| `pixel X Y COLOR` | one pixel |
| `line X0 Y0 X1 Y1 COLOR` | Bresenham line (including both endpoints) |
| `rect X0 Y0 X1 Y1 COLOR` | filled rectangle, inclusive bounds |
| `outline X0 Y0 X1 Y1 COLOR` | rectangle border |
| `ellipse X0 Y0 X1 Y1 COLOR` | v2 filled ellipse inside the inclusive box |
| `gradient X0 Y0 X1 Y1 FROM TO x` | v2 horizontal gradient (integer RGBA interpolation) |
| `gradient X0 Y0 X1 Y1 FROM TO y` | v2 vertical gradient |
| `matrix` or `matrix X Y WIDTH HEIGHT` | full canvas or partial region; then rows and `end` |

Coordinates may be reversed for shapes. An out-of-bounds point is an error (no implicit clipping). The full matrix requires exactly the declared number of rows and cells. For single-character palette aliases a row may be compact (`S.L.`); otherwise use whitespace-separated tokens (`steel none #FFFFFF`). The `.` character is a transparent write, not a skipped cell.

## Expressions (v2)

Signed 32-bit checked integer arithmetic, with usual precedence, parentheses and unary signs. Binary operators: `+ - * / % == != < <= > >=`. Division truncates toward zero; `%` is Java remainder; `mod(a,b)` is floor-modulo. Comparisons produce 0 or 1. Functions: `abs(a)`, `min(a,b)`, `max(a,b)`, `clamp(a,lo,hi)`, `mod(a,b)`. No arbitrary Java or shell evaluation, no floating point. Division by zero and overflow are errors. No whitespace inside expressions.

Built-in variables: `w` (width), `h` (frame height), `t` (zero-based frame), `frames`. `let NAME EXPRESSION` defines/reassigns a local integer. Variables and palette names are independent.

```text
let radius min(w,h)/4
repeat i 6
    pixel i+2 4 rgb(20,clamp(50+i*30,0,255),180)
end
for y 7 11
    pixel 5 y #FFFFFF
end
if t%2==0
    pixel 8 8 #00FF00
else
    pixel 8 8 #FF0000
end
```

`repeat i COUNT` runs `i=0..COUNT-1`; `for i FROM TO` is inclusive ascending; loops have a fixed maximum. `if EXPR` selects the nonzero branch, with optional `else`. Blocks end with `end`. Loop, conditional and mirror bodies have their own variable scope; local changes do not escape the block.

## Symmetry and templates (v2)

```text
template screw x y
    rect x y x+2 y+2 #34404A
    pixel x+1 y+1 #C9D3D9
end
mirror x
    use screw 1 1
end
```

All top-level templates must appear after header/palette and before drawing commands. Templates accept up to 16 integer arguments, are evaluated in the calling scope and have a nesting limit. `mirror x` repeats a block reflected across the horizontal coordinate (left/right); `mirror y` reflects top/bottom; `mirror xy` produces four variants. Original first, then reflected versions. Drawing order matters on overlapping positions.

## Includes / shared palettes

`include relative/path.patlib` inserts a text library's content at that location. Paths are relative to the file containing the include, confined to its resource namespace root (or standalone source directory). No absolute paths, arbitrary extension, network access, symlinks or cyclic includes. A `.patlib` may contain palette or template declarations, or drawing commands appropriate to the insertion location. One example is `include ../../patlib/colors.patlib`. On a standalone source outside `assets/<namespace>/`, only the source directory is the default include root; the Java API also accepts an explicit root.

## Limits and output

See [limits](../README.md) for resource budgets. Animation sheet height must fit the image size limits; individual frame sizes are independent of Minecraft block dimensions. PAT supports rectangular textures, but a resource must obey Minecraft's specific texture/render requirements for the use case. PNG outputs are straight alpha. The compiler does not generate geometry from transparency; use vanilla models or PATM for custom shapes. For world-driven changing textures use game-side rendering/state mechanisms; PAT animations are compiled in advance.

See the animated indicator in [the tested recipes](RECIPES.md).

## Build-time validation

All branches and templates are checked for syntax before rasterization, even when not executed. Use `validate` or Gradle `validatePat` for a strict build gate. See [VALIDATION.md](VALIDATION.md).

## Diagnostics

PAT and PATM source errors include a stable category code, a source line, a
plain-English explanation, and a hint or example. File-backed operations map
expanded source locations back to their original `.patlib` when possible.
For example:

```text
motor.patm:4: error [PATM-E001]: Command 'element' requires 6 argument(s), but 5 were provided. Missing 1 value(s).
  | element 0 0 0 16 16
  Help: Missing trailing field(s) if earlier fields are correct: Z1. Expected: element X0 Y0 Z0 X1 Y1 Z1. Example: element 0 0 0 16 16 16
```

Unknown drawing commands suggest a nearby valid spelling when available.
Includes report malformed paths, missing files, cycles, namespace escapes and
invalid UTF-8. Errors still fail build-time validation; hints do not repair
or reinterpret input. Low-level I/O or driver exceptions can still contain
platform-specific details. The compiler does not yet provide exact source
column ranges or localized diagnostics.

## PAT 3 declarations and source-over

See [OBJECTS.md](OBJECTS.md) for the implemented inheritance, typed parameters,
materials, private/abstract/overridable layers and connected PATC 2 syntax.
The `over ... end` block is an opt-in straight-alpha composition operation;
ordinary PAT 1/2 drawing retains replacement semantics.


## PAT 4 compositions

Start with `pat 4` and `size W H`. Optional `background none`, `background #RRGGBB[AA]` and `animation FRAMES TICKS [interpolate]` precede drawing. Declare `image NAME PATH.pat` within the same namespace or inline `image NAME`, a complete PAT 1–3 program and `endimage`. File references require a source path. Use `paste NAME X Y` for source-over. The `replace` flag writes transparent pixels too. Options apply as crop, flip, clockwise rotation and nearest scaling. Use `crop X Y W H`, `flip x|y|xy`, `rotate 0|90|180|270`, `scale N`, `opacity 0..255`, and `mask NAME` with the uncropped source dimensions. Animated inputs must have the output frame count. Static inputs repeat. The output controls timing. Blending runs on CPU. See [the status icon](RECIPES.md).
