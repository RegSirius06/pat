package pat.neoforge;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import pat.PatConnected;

/** Optional common-side base for a PATC casing. No ticks, block entities or client classes.
 * A subclass that adds properties must also call super.createBlockStateDefinition.
 * Gameplay remains in the consumer; both ends must agree on whether they connect.
 */
public class PatConnectedBlock extends Block {
    private final String connectionFamily;

    /** Same block type connects to itself, preserving the simplest use case. */
    public PatConnectedBlock(Properties properties) {
        this(properties, null);
    }

    /**
     * Blocks with the same namespaced family connect even when they are different block types
     * or use different materials/textures. A null family retains same-block-only behavior.
     */
    public PatConnectedBlock(Properties properties, String connectionFamily) {
        super(properties);
        this.connectionFamily = connectionFamily == null ? null : PatConnected.validateFamily(connectionFamily);
        BlockState initial=stateDefinition.any();
        for(Direction direction:Direction.values()) initial=initial.setValue(connection(direction),false);
        registerDefaultState(initial);
    }

    public static BooleanProperty connection(Direction side) {
        return switch(side) {
            case DOWN -> BlockStateProperties.DOWN;
            case UP -> BlockStateProperties.UP;
            case NORTH -> BlockStateProperties.NORTH;
            case SOUTH -> BlockStateProperties.SOUTH;
            case WEST -> BlockStateProperties.WEST;
            case EAST -> BlockStateProperties.EAST;
        };
    }

    /** Override for matching visual families. The predicate must not depend on the derived connection
     * flags: that would create circular state updates. Both sides must agree, using intrinsic state only.
     */
    protected boolean canConnect(BlockState self, BlockState neighbor, Direction towardNeighbor) {
        if (self.is(neighbor.getBlock())) return true;
        return neighbor.getBlock() instanceof PatConnectedBlock other
                && PatConnected.sameFamily(connectionFamily, other.connectionFamily);
    }

    /** The family is a topology key, not a material key. Different skins can share one family. */
    public final String connectionFamily() { return connectionFamily; }

    private static boolean connects(BlockState self,BlockState other,Direction direction) {
        return self.getBlock() instanceof PatConnectedBlock a && other.getBlock() instanceof PatConnectedBlock b
                && a.canConnect(self,other,direction) && b.canConnect(other,self,direction.getOpposite());
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        for(Direction direction:Direction.values()) builder.add(connection(direction));
    }

    /** Explicit refresh for consumer-controlled placement/world generation. Does not mutate the world. */
    public BlockState withConnections(BlockState state,BlockGetter level,BlockPos pos) {
        if(!state.is(this))throw new IllegalArgumentException("Block state does not belong to this connected block");
        for(Direction direction:Direction.values()) {
            BlockState adjacent=level.getBlockState(pos.relative(direction));
            state=state.setValue(connection(direction),connects(state,adjacent,direction));
        }
        return state;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return withConnections(defaultBlockState(),context.getLevel(),context.getClickedPos());
    }

    @Override protected BlockState updateShape(BlockState state,Direction direction,BlockState neighbor,
                                                LevelAccessor level,BlockPos pos,BlockPos neighborPos) {
        BlockState updated=super.updateShape(state,direction,neighbor,level,pos,neighborPos);
        return updated.is(this)?updated.setValue(connection(direction),connects(updated,neighbor,direction)):updated;
    }

    @Override protected BlockState rotate(BlockState state,Rotation rotation) {
        BlockState result=state;
        for(Direction direction:Direction.values()) result=result.setValue(connection(rotation.rotate(direction)),state.getValue(connection(direction)));
        return result;
    }

    @Override protected BlockState mirror(BlockState state,Mirror mirror) {
        BlockState result=state;
        for(Direction direction:Direction.values()) result=result.setValue(connection(mirror.mirror(direction)),state.getValue(connection(direction)));
        return result;
    }
}
