package cn.minerealms.ImmersiveAstra.propulsion;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Side-mounted station attitude thruster. FACING is the direction of the nozzle. */
final class OrbitalRcsBlock extends HorizontalDirectionalBlock {
    // Block codecs are used by the 1.21 loader.
    public MapCodec<OrbitalRcsBlock> codec() {
        return MapCodec.unit(this);
    }

    private static final VoxelShape NORTH = Shapes.or(box(2, 2, 12, 14, 14, 16), box(4, 4, 8, 12, 12, 12));
    private static final VoxelShape EAST = Shapes.or(box(0, 2, 2, 4, 14, 14), box(4, 4, 4, 8, 12, 12));
    private static final VoxelShape SOUTH = Shapes.or(box(2, 2, 0, 14, 14, 4), box(4, 4, 4, 12, 12, 8));
    private static final VoxelShape WEST = Shapes.or(box(12, 2, 2, 16, 14, 14), box(8, 4, 4, 12, 12, 12));

    OrbitalRcsBlock() {
        super(Properties.of().mapColor(MapColor.METAL).strength(4, 10)
                .sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops());
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction clicked = context.getClickedFace();
        Direction facing = clicked.getAxis().isHorizontal() ? clicked : context.getHorizontalDirection().getOpposite();
        return defaultBlockState().setValue(FACING, facing);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case EAST -> EAST;
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            default -> NORTH;
        };
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }
}
