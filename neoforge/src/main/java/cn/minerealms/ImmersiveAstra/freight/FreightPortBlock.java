package cn.minerealms.ImmersiveAstra.freight;

import com.lowdragmc.lowdraglib.gui.factory.BlockEntityUIFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;

final class FreightPortBlock extends BaseEntityBlock {
    final FreightBlocks.Role role;

    FreightPortBlock(FreightBlocks.Role role, Properties properties) {
        super(properties);
        this.role = role;
        registerDefaultState(stateDefinition.any().setValue(HorizontalDirectionalBlock.FACING, net.minecraft.core.Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block, BlockState> builder) {
        builder.add(HorizontalDirectionalBlock.FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new FreightPortBlockEntity(pos, state); }

    @Override public boolean isSignalSource(BlockState state) {
        return role == FreightBlocks.Role.PROCESSOR || role == FreightBlocks.Role.RELAY;
    }

    @Override
    public int getSignal(BlockState state, net.minecraft.world.level.BlockGetter world, BlockPos pos,
                         net.minecraft.core.Direction side) {
        return isSignalSource(state) && world.getBlockEntity(pos) instanceof FreightPortBlockEntity tile ? tile.redstone() : 0;
    }

    @Override
    public <T extends BlockEntity> net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(Level level, BlockState state,
            net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
        if (level.isClientSide || !isSignalSource(state)) return null;
        return createTickerHelper(type, FreightBlocks.PORT.get(), FreightPortBlockEntity::updateOutput);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack item) {
        if (level instanceof ServerLevel && placer instanceof ServerPlayer player
                && level.getBlockEntity(pos) instanceof FreightPortBlockEntity port) port.claim(player.getUUID());
    }

    @Override
    public void onRemove(BlockState state, Level world, BlockPos pos, BlockState replacement, boolean moving) {
        if (!state.is(replacement.getBlock()) && world instanceof ServerLevel level
                && (role == FreightBlocks.Role.SEND || role == FreightBlocks.Role.RECEIVE)) {
            FreightData.get(level.getServer()).remove(level, new FreightAddress(level, pos));
        }
        if (!state.is(replacement.getBlock()) && world instanceof ServerLevel level
                && (role == FreightBlocks.Role.PROCESSOR || role == FreightBlocks.Role.RELAY)
                && level.getBlockEntity(pos) instanceof FreightPortBlockEntity tile) {
            cn.minerealms.ImmersiveAstra.workflow.FreightWiring.forget(level, tile.owner(), tile.socketId());
        }
        super.onRemove(state, world, pos, replacement, moving);
    }

    @Override
    protected com.mojang.serialization.MapCodec<FreightPortBlock> codec() { return com.mojang.serialization.MapCodec.unit(this); }

    @Override
    public ItemInteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player actor, InteractionHand hand,
                                 BlockHitResult hit) {
        if (actor.getItemInHand(hand).is(FreightBlocks.LINKER.get())) return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        if (actor instanceof ServerPlayer player && level.getBlockEntity(pos) instanceof FreightPortBlockEntity port) {
            if (role == FreightBlocks.Role.RELAY) {
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                        "immersiveastra.workflow.wire.legacy_relay"), true);
                return ItemInteractionResult.CONSUME;
            }
            if (!port.canOpen(player)) {
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("immersiveastra.freight.denied"), true);
                return ItemInteractionResult.FAIL;
            }
            if (role == FreightBlocks.Role.RECEIVE && player.isShiftKeyDown()
                    && player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty()) {
                ColonyPanel.open(player);
            } else {
                BlockEntityUIFactory.INSTANCE.openUI(port, player);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }
}
