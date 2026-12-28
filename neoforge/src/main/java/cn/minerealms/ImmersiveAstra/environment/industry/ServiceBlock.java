package cn.minerealms.ImmersiveAstra.environment.industry;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;

final class ServiceBlock extends Block implements EntityBlock {
    ServiceBlock() {
        super(Properties.of().strength(4, 9).sound(SoundType.METAL).pushReaction(PushReaction.BLOCK));
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ServiceTile(pos, state);
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (!(level instanceof ServerLevel server) || type != ServiceBlocks.TILE.get()) return null;
        return (world, pos, current, tile) -> ((ServiceTile) tile).tick(server);
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (placer instanceof ServerPlayer player && level.getBlockEntity(pos) instanceof ServiceTile tile) {
            tile.place(player.getUUID());
        }
    }

    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!next.is(this) && level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof ServiceTile tile) {
            tile.broken(server);
        }
        super.onRemove(state, level, pos, next, moving);
    }

    @Override public ItemInteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos,
                                                      Player actor, InteractionHand hand, BlockHitResult hit) {
        if (level instanceof ServerLevel server && actor instanceof ServerPlayer player
                && level.getBlockEntity(pos) instanceof ServiceTile tile) {
            tile.interact(server, player, hand);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player actor,
                                                       BlockHitResult hit) {
        if (level instanceof ServerLevel server && actor instanceof ServerPlayer player
                && level.getBlockEntity(pos) instanceof ServiceTile tile) {
            tile.interact(server, player, InteractionHand.MAIN_HAND);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
