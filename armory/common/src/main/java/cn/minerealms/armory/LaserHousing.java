package cn.minerealms.armory;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;

abstract class LaserHousing extends WorkshopBlock implements EntityBlock {
    LaserHousing(Gear variant) { super(variant); }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LaserTile(pos, state);
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide || type != Platform.LASER_TILE.get() ? null :
                (world, pos, block, tile) -> ((LaserStation)tile).step();
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity user, ItemStack stack) {
        super.setPlacedBy(level, pos, state, user, stack);
        if (user instanceof ServerPlayer p && level.getBlockEntity(pos) instanceof LaserStation tile)
            tile.bind(p);
    }

    InteractionResult open(Level level, BlockPos pos, Player player) {
        if (player instanceof ServerPlayer p && level.getBlockEntity(pos) instanceof LaserStation tile) {
            if (tile.access(p)) p.openMenu(tile);
            else p.displayClientMessage(LaserStation.label("owner"), true);
        }
        return InteractionResult.SUCCESS;
    }
}
