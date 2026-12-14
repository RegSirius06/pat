package pat.neoforge;

import java.util.*;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import pat.PatAssembly;
import pat.PatAssembly.Position;
import pat.PatTransform.Affine;

/** A machine's original block states, relative to its controller. No live world references or inventories. */
public record PatBlockSnapshot(Map<Position,BlockState> states) {
    private static final int LIMIT = 4096;

    public PatBlockSnapshot {
        if (states.isEmpty() || states.size()>LIMIT) throw new IllegalArgumentException("Expected 1..4096 cells");
        states = Collections.unmodifiableMap(new LinkedHashMap<>(states));
        states.forEach((p,state) -> { Objects.requireNonNull(p); Objects.requireNonNull(state); });
    }

    public static PatBlockSnapshot capture(BlockGetter world, BlockPos origin, Iterable<BlockPos> absolute) {
        var cells = new LinkedHashMap<Position,BlockState>();
        for (var pos : absolute) {
            var p = pos.subtract(origin);
            put(cells,new Position(p.getX(),p.getY(),p.getZ()),world.getBlockState(pos));
        }
        return new PatBlockSnapshot(cells);
    }

    private static void put(Map<Position,BlockState> cells, Position pos, BlockState state) {
        if (cells.size()>=LIMIT || cells.putIfAbsent(pos,state)!=null)
            throw new IllegalArgumentException("Too many cells or repeated position "+pos);
    }

    public ListTag save() {
        var list = new ListTag();
        states.forEach((pos,state) -> {
            var cell = new CompoundTag();
            cell.putIntArray("offset",new int[]{pos.x(),pos.y(),pos.z()});
            cell.put("state",BlockState.CODEC.encodeStart(NbtOps.INSTANCE,state).getOrThrow());
            list.add(cell);
        });
        return list;
    }

    public static PatBlockSnapshot load(ListTag list) {
        var cells = new LinkedHashMap<Position,BlockState>();
        for (int i=0;i<list.size();i++) {
            var cell = list.getCompound(i);
            int[] p = cell.getIntArray("offset");
            if (p.length!=3 || !cell.contains("state",Tag.TAG_COMPOUND))
                throw new IllegalArgumentException("Invalid snapshot cell "+i);
            put(cells,new Position(p[0],p[1],p[2]),BlockState.CODEC.parse(NbtOps.INSTANCE,
                    cell.getCompound("state")).getOrThrow());
        }
        return new PatBlockSnapshot(cells);
    }

    /** Resolve models once when the machine changes, retaining original relative positions. */
    public <T> PatAssembly.Plan<T> plan(Function<BlockState,T> visual) {
        return PatAssembly.Plan.preserve(states.entrySet().stream().map(e ->
                new PatAssembly.Cell<>(e.getKey(),visual.apply(e.getValue()),Affine.IDENTITY)).toList());
    }
}
