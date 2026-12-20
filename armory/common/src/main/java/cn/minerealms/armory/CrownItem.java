package cn.minerealms.armory;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;

/** The figurine is also a placeable keepsake. Never consume it on a failed archive action. */
final class CrownItem extends BlockItem {
    CrownItem(Block block) { super(block, new Properties().stacksTo(1)); }

    @Override public InteractionResult useOn(UseOnContext ctx) {
        var pos = ctx.getClickedPos();
        if (ctx.getLevel().getBlockState(pos).is(Armory.BLOCKS.get(Gear.ARCHIVE_DESK).get())) {
            if (ctx.getHand() == InteractionHand.MAIN_HAND && ctx.getPlayer() instanceof ServerPlayer p)
                Colossus.offer(p, pos);
            return InteractionResult.SUCCESS;
        }
        return super.useOn(ctx);
    }
}
