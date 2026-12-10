package cn.minerealms.ImmersiveAstra.bandfolk;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

final class BandSeal extends Item {
    BandSeal() { super(new Properties().stacksTo(1)); }

    @Override public InteractionResult onItemUseFirst(net.minecraft.world.item.ItemStack stack, UseOnContext context) {
        if (context.getPlayer() instanceof ServerPlayer player) {
            BandService.seal(player, context.getClickedPos(), player.isShiftKeyDown());
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }
}
