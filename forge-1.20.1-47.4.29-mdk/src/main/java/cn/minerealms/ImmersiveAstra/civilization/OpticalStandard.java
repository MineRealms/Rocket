package cn.minerealms.ImmersiveAstra.civilization;

import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class OpticalStandard extends Item {
    public OpticalStandard(Properties properties) {
        super(properties);
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        var player = context.getPlayer();
        var level = context.getLevel();
        var pos = context.getClickedPos();
        var state = level.getBlockState(pos);
        if (player == null || !player.isShiftKeyDown() || !state.is(Civilization.ARCHIVE.get())
                || !state.getValue(BlockStateProperties.LIT) || state.getValue(FieldSite.ANNEX))
            return InteractionResult.PASS;
        if (!level.isClientSide()) {
            String message = ((SiteConsole) state.getBlock()).operate(state, level, pos, player, context.getHand());
            player.displayClientMessage(Component.translatable("site.immersiveastra." + message), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }
}
