package cn.minerealms.ImmersiveAstra.civilization;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class VentLouverBlock extends HorizontalDirectionalBlock {
    @Override public com.mojang.serialization.MapCodec<VentLouverBlock> codec() {
        return com.mojang.serialization.MapCodec.unit(this);
    }

    private static final VoxelShape CLOSED_NS = box(0, 0, 6, 16, 16, 10);
    private static final VoxelShape CLOSED_EW = box(6, 0, 0, 10, 16, 16);
    private static final VoxelShape OPEN_NS = openShape(false);
    private static final VoxelShape OPEN_EW = openShape(true);

    VentLouverBlock() {
        super(Properties.ofFullCopy(Blocks.POLISHED_BASALT).requiresCorrectToolForDrops().noOcclusion());
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(BlockStateProperties.OPEN, false));
    }

    private static VoxelShape boxAcross(boolean eastWest, int x1, int y1, int z1, int x2, int y2, int z2) {
        return eastWest ? box(z1, y1, x1, z2, y2, x2) : box(x1, y1, z1, x2, y2, z2);
    }

    private static VoxelShape openShape(boolean eastWest) {
        var frame = Shapes.or(boxAcross(eastWest, 0, 0, 6, 2, 16, 10), boxAcross(eastWest, 14, 0, 6, 16, 16, 10),
                boxAcross(eastWest, 2, 0, 6, 14, 2, 10), boxAcross(eastWest, 2, 14, 6, 14, 16, 10));
        for (int y = 3; y < 14; y += 4) frame = Shapes.or(frame, boxAcross(eastWest, 2, y, 5, 14, y+1, 11));
        return frame.optimize();
    }

    @Override public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        boolean eastWest = state.getValue(FACING).getAxis() == Direction.Axis.X;
        if (state.getValue(BlockStateProperties.OPEN)) return eastWest ? OPEN_EW : OPEN_NS;
        return eastWest ? CLOSED_EW : CLOSED_NS;
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, BlockStateProperties.OPEN);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite())
                .setValue(BlockStateProperties.OPEN, ctx.getLevel().hasNeighborSignal(ctx.getClickedPos()));
    }

    @Override public void neighborChanged(BlockState state, Level level, BlockPos pos, Block changed, BlockPos from, boolean moving) {
        if (level.isClientSide) return;
        boolean powered = level.hasNeighborSignal(pos);
        if (state.getValue(BlockStateProperties.OPEN) != powered) level.setBlockAndUpdate(pos, state.setValue(BlockStateProperties.OPEN, powered));
    }

    @Override public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override public BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }
}
