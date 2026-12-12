package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

final class BandSeal extends Item {
    BandSeal() { super(new Properties().stacksTo(1)); }

    @Override public InteractionResult onItemUseFirst(net.minecraft.world.item.ItemStack stack, UseOnContext context) {
        if (context.getPlayer() instanceof ServerPlayer player) {
            var pos = context.getClickedPos();
            boolean sneaking = player.isShiftKeyDown();
            if (!sneaking || !HandTerrain.mark(player, pos)) BandService.seal(player, pos, sneaking);
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }
}
