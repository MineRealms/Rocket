package cn.minerealms.ImmersiveAstra.orbitalmagic.astral;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.fluids.FluidUtil;

final class OrbitalObservatoryBlock extends BaseEntityBlock {
    static final BooleanProperty ACTIVE = BlockStateProperties.LIT;
    static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    OrbitalObservatoryBlock() {
        super(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE).strength(5, 12)
                .sound(SoundType.METAL).lightLevel(state -> state.getValue(ACTIVE) ? 8 : 2));
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(ACTIVE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ACTIVE, FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos position, BlockState state) {
        return new OrbitalObservation(position, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, OrbitalAstral.OBSERVATION.get(), OrbitalObservation::tick);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos position, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (player.isSpectator()) return InteractionResult.PASS;
        var item = player.getItemInHand(hand);
        boolean container = FluidUtil.getFluidHandler(item).isPresent();
        if (!container && (hand != InteractionHand.MAIN_HAND || !item.isEmpty())) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer serverPlayer && level.getBlockEntity(position) instanceof OrbitalObservation observation)
            observation.use(serverPlayer, hand, container);
        return InteractionResult.CONSUME;
    }

    @Override
    public void onRemove(BlockState previous, Level level, BlockPos position, BlockState next, boolean moved) {
        if (!level.isClientSide && !previous.is(next.getBlock())
                && level.getBlockEntity(position) instanceof OrbitalObservation observation) {
            var spectrum = observation.takeDrop();
            if (!spectrum.isEmpty()) Containers.dropItemStack(level, position.getX(), position.getY(), position.getZ(), spectrum);
        }
        super.onRemove(previous, level, position, next, moved);
    }
}
