package cn.minerealms.ImmersiveAstra.environment.equipment;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3f;

final class RescueFlare extends Block {
    static final IntegerProperty REMAINING = IntegerProperty.create("remaining", 1, 3);
    static final int PHASE_TICKS = 400;
    private static final VoxelShape SHAPE = box(5, 0, 5, 11, 10, 11);
    private static final DustParticleOptions SIGNAL = new DustParticleOptions(new Vector3f(1.0F, .31F, .08F), 1.6F);

    RescueFlare() {
        super(Properties.of().strength(0).noCollission().noOcclusion().lightLevel(state -> 15)
                .pushReaction(PushReaction.DESTROY));
        registerDefaultState(stateDefinition.any().setValue(REMAINING, 3));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(REMAINING);
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
        if (!level.isClientSide && !canSurvive(state, level, pos)) level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState before, boolean moving) {
        if (!before.is(this) && level instanceof ServerLevel) level.scheduleTick(pos, this, PHASE_TICKS);
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int remaining = state.getValue(REMAINING);
        if (remaining == 1) {
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        } else {
            level.setBlock(pos, state.setValue(REMAINING, remaining - 1), Block.UPDATE_CLIENTS);
            level.scheduleTick(pos, this, PHASE_TICKS);
        }
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        level.addParticle(SIGNAL, pos.getX() + .37 + random.nextDouble() * .26,
                pos.getY() + .6 + random.nextDouble() * .9, pos.getZ() + .37 + random.nextDouble() * .26, 0, .04, 0);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }
}
