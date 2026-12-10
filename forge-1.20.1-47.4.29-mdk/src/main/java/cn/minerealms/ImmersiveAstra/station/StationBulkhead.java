package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.station.airlock.StationPressure;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A pressure panel can form a vertical door or a horizontal shaft hatch. */
public final class StationBulkhead extends Block {
    private static final VoxelShape X_PLATE = box(6, 0, 0, 10, 16, 16);
    private static final VoxelShape Y_PLATE = box(0, 6, 0, 16, 10, 16);
    private static final VoxelShape Z_PLATE = box(0, 0, 6, 16, 16, 10);

    StationBulkhead() {
        super(Properties.of().strength(4, 10).requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.AXIS, Direction.Axis.Z)
                .setValue(BlockStateProperties.OPEN, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.AXIS, BlockStateProperties.OPEN);
    }

    static BlockState panel(Direction.Axis axis) {
        return StationBlocks.BULKHEAD.get().defaultBlockState().setValue(BlockStateProperties.AXIS, axis);
    }

    public static boolean seals(BlockState state, Direction.Axis axis) {
        return state.is(StationBlocks.BULKHEAD.get()) && state.getValue(BlockStateProperties.AXIS) == axis
                && !state.getValue(BlockStateProperties.OPEN);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return panel(context.getClickedFace().getAxis());
    }

    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(BlockStateProperties.AXIS)) {
            case X -> X_PLATE;
            case Y -> Y_PLATE;
            case Z -> Z_PLATE;
        };
    }

    @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(BlockStateProperties.OPEN) ? Shapes.empty() : getShape(state, level, pos, context);
    }

    @Override public boolean isLadder(BlockState state, net.minecraft.world.level.LevelReader level, BlockPos pos, LivingEntity entity) {
        return state.getValue(BlockStateProperties.AXIS) == Direction.Axis.Y && state.getValue(BlockStateProperties.OPEN);
    }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                           InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !player.getItemInHand(hand).isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        var station = StationService.host(server.getServer()).equals(server.dimension())
                ? StationData.get(server.getServer()).at(pos.getX(), pos.getZ()) : null;
        if (station == null || !station.stacked() || !station.accessible(player.getUUID())) return InteractionResult.FAIL;
        var gate = StationTopology.gate(station, pos);
        if (gate == null) return InteractionResult.FAIL;
        boolean open = !state.getValue(BlockStateProperties.OPEN);
        if (!StationTopology.cycle(server, station, gate, open)) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("immersiveastra.station.bulkhead.locked"), true);
            return InteractionResult.FAIL;
        }
        StationPressure.invalidate(server, station);
        return InteractionResult.CONSUME;
    }
}
