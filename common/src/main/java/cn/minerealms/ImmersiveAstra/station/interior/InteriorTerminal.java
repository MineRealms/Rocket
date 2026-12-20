package cn.minerealms.ImmersiveAstra.station.interior;

import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;

/** The hull is independent of the appliance. Local +Z faces the cabin. */
public class InteriorTerminal extends Block implements EntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty KIND = IntegerProperty.create("kind", 0, 6);
    private static final VoxelShape[][] SHAPES = new VoxelShape[7][4];
    static {
        for (var face : Direction.Plane.HORIZONTAL) {
            for (int k = 0; k <= 6; k++) {
                SHAPES[k][face.get2DDataValue()] = k == 6 ? part(face,0,2,0,16,14,4)
                    : Shapes.or(part(face,0,0,0,16,16,4), part(face,1,1,4,15,8,k == 3 ? 9 : 7));
            }
        }
    }
    private static VoxelShape part(Direction face, int a, int b, int c, int x, int y, int z) {
        return switch (face) {
            case SOUTH -> box(a,b,c,x,y,z);
            case EAST -> box(c,b,16-x,z,y,16-a);
            case NORTH -> box(16-x,b,16-z,16-a,y,16-c);
            case WEST -> box(16-z,b,a,16-c,y,x);
            default -> throw new IllegalArgumentException();
        };
    }
    public InteriorTerminal() {
        super(Properties.of().strength(2.5f,5).sound(SoundType.METAL).noOcclusion());
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.SOUTH).setValue(KIND,0));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
        b.add(FACING,KIND);
    }
    public static final class ModuleItem extends BlockItem {
        private final int kind;
        public ModuleItem(Block block, int kind) { super(block,new Item.Properties()); this.kind=kind; }
        @Override public String getDescriptionId() { return getOrCreateDescriptionId(); }
        @Override public void registerBlocks(java.util.Map<Block,Item> map,Item item) {
            if (kind==0) super.registerBlocks(map,item);
        }
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction face = ctx.getClickedFace();
        if (!face.getAxis().isHorizontal()) face=ctx.getHorizontalDirection().getOpposite();
        int k=ctx.getItemInHand().getItem() instanceof ModuleItem part ? part.kind : 0;
        return defaultBlockState().setValue(FACING,face).setValue(KIND,k);
    }
    @Override public boolean canSurvive(BlockState state,LevelReader level,BlockPos pos) {
        var face=state.getValue(FACING);
        var at=pos.relative(face.getOpposite());
        return level.getBlockState(at).isFaceSturdy(level,at,face);
    }
    @Override public boolean canBeReplaced(BlockState state, BlockPlaceContext ctx) {
        return state.getValue(KIND)==6 && !(ctx.getItemInHand().getItem() instanceof ModuleItem);
    }
    @Override public VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext ctx) {
        return SHAPES[state.getValue(KIND)][state.getValue(FACING).get2DDataValue()];
    }
    @Override public VoxelShape getCollisionShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext ctx) {
        return s.getValue(KIND)==6 ? Shapes.empty() : getShape(s,l,p,ctx);
    }
    @Override public BlockState updateShape(BlockState state,Direction face,BlockState other,LevelAccessor level,BlockPos pos,BlockPos neighbor) {
        return face==state.getValue(FACING).getOpposite() && !canSurvive(state,level,pos)
                ? Blocks.AIR.defaultBlockState() : super.updateShape(state,face,other,level,pos,neighbor);
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) {
        return state.getValue(KIND)==6 ? null : new TerminalEntity(pos,state);
    }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> type) {
        if (!(level instanceof ServerLevel server) || type!=StationInteriors.TERMINAL_ENTITY.get() || state.getValue(KIND)==6) return null;
        return (l,p,s,be)->{
            if (((l.getGameTime()+p.asLong())%20)==0 && be instanceof TerminalEntity t) t.refresh(server);
        };
    }
}
