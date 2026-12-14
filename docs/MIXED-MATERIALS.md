# Mixed-material connected blocks

PATC describes the **surface of one block type**. The block's material is selected by its own PATC source (`set skin Steel`, `set skin Copper`, etc.). Connection compatibility is a separate runtime/gameplay decision owned by the consuming mod.

## Shared connection family

`PatConnectedBlock` keeps same-block connections by default. To allow different block types/materials to connect, pass the same namespaced family ID to each block:

```java
String family = "industrial:casings";
var steel = BLOCKS.registerBlock("steel_casing",
    p -> new PatConnectedBlock(p, family), properties);
var copper = BLOCKS.registerBlock("copper_casing",
    p -> new PatConnectedBlock(p, family), properties);
var iron = BLOCKS.registerBlock("iron_casing",
    p -> new PatConnectedBlock(p, family), properties);
```

The family ID describes compatible connection topology, **not material identity**. Different families do not connect. A null family preserves the original same-block-only behavior. Both sides must agree on the family; subclasses may further restrict connections by overriding `canConnect`.

Each block still uses its own generated PATC blockstate and texture set. A copper block remains copper, an iron block remains iron, and a steel block remains steel. When two members of the family touch, their common internal faces are culled and the joined edge variants are selected on each block. The material/color change remains visible at the boundary; PAT does not recolor one block to match its neighbor.

## Resources

Register the matching block IDs and generate one PATC set for each. The [tested examples](RECIPES.md) generate two sets from one `.patv`. A typical steel and copper wall still needs only the 64 topology masks per block type. Changing either block to an incompatible material should restore the shared edge.

If the structure stays in the world, Minecraft stores these block states. For a controller that replaces cells, see [capturing mixed materials](MACHINES.md).
