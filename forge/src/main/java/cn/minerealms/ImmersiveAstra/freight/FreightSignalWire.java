package cn.minerealms.ImmersiveAstra.freight;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class FreightSignalWire extends Block {
    private static final VoxelShape SHAPE = box(5, 5, 5, 11, 11, 11);

    FreightSignalWire() {
        super(BlockBehaviour.Properties.of().strength(0.8f).noOcclusion());
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
}
