package cn.minerealms.ImmersiveAstra.environment;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.fluids.FluidUtil;

final class HabitatRegulatorBlock extends BaseEntityBlock {
    @Override protected com.mojang.serialization.MapCodec<HabitatRegulatorBlock> codec() {
        return com.mojang.serialization.MapCodec.assumeMapUnsafe(
                com.mojang.serialization.Codec.STRING.fieldOf("kind").codec().xmap(
                        k -> new HabitatRegulatorBlock(HabitatController.Kind.valueOf(k), Properties.of()),
                        b -> b.kind.name()));
    }

    final HabitatController.Kind kind;

    HabitatRegulatorBlock(HabitatController.Kind kind, Properties properties) {
        super(properties);
        this.kind = kind;
        registerDefaultState(stateDefinition.any().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HorizontalDirectionalBlock.FACING);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, context.getHorizontalDirection().getOpposite());
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new HabitatController(pos, state); }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (!(level instanceof ServerLevel server)) return null;
        return createTickerHelper(type, HabitatBlocks.CONTROLLER.get(), (world, pos, block, tile) -> HabitatController.tick(server, tile));
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (placer instanceof ServerPlayer player && level.getBlockEntity(pos) instanceof HabitatController tile)
            tile.place(player.getUUID());
    }

    @Override public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player actor,
                                           BlockHitResult hit) {
        InteractionHand hand = InteractionHand.MAIN_HAND;
        if (actor instanceof ServerPlayer player && level.getBlockEntity(pos) instanceof HabitatController tile) {
            if (tile.canConfigure(player) && FluidUtil.interactWithFluidHandler(player, hand, level, pos, hit.getDirection()))
                return InteractionResult.CONSUME;
            HabitatPanel.open(tile, player);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof HabitatController tile ? tile.signal() : 0;
    }
}
