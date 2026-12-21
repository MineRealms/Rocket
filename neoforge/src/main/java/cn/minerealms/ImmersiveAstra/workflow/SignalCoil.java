package cn.minerealms.ImmersiveAstra.workflow;

import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;

import java.util.List;

final class SignalCoil extends Item {
    SignalCoil() { super(new Properties()); }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flags) {
        lines.add(Component.translatable("immersiveastra.workflow.wire.tooltip", SignalLinks.WIRE_RANGE));
    }

    @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel level) || context.getPlayer() == null
                || context.getPlayer().isSpectator()) return InteractionResult.PASS;
        var player = context.getPlayer();
        var pos = context.getClickedPos();
        var end = SignalLinks.terminal(level, pos, player.getUUID(), SignalEndpoint.clicked(level, pos, player));
        if (end == null) return InteractionResult.PASS;
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        var dimension = level.dimension().location().toString();
        if (!tag.hasUUID("Anchor")) {
            tag.putUUID("Anchor", end.anchor().id());
            tag.putLong("Pos", end.anchor().pos().asLong());
            tag.putString("Dimension", dimension);
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
            player.displayClientMessage(Component.translatable("immersiveastra.workflow.wire.selected"), true);
            return InteractionResult.CONSUME;
        }
        var posStart = BlockPos.of(tag.getLong("Pos"));
        var remembered = tag.getUUID("Anchor");
        var start = dimension.equals(tag.getString("Dimension")) ? SignalLinks.terminal(level, posStart,
                player.getUUID(), SignalEndpoint.at(level, posStart, remembered)) : null;
        tag.remove("Anchor");
        tag.remove("Pos");
        tag.remove("Dimension");
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        var links = SignalLinks.get(level.getServer());
        String result;
        if (start == null || !remembered.equals(start.anchor().id())) result = "unavailable";
        else if (player.isShiftKeyDown()) {
            result = start.network().equals(end.network()) && links.cut(start.network(), start.anchor(), end.anchor())
                    ? "cut" : "unavailable";
        } else {
            result = links.connect(start, end);
            if (result.equals("connected") && !player.getAbilities().instabuild) stack.shrink(1);
        }
        player.displayClientMessage(Component.translatable("immersiveastra.workflow.wire." + result), true);
        return InteractionResult.CONSUME;
    }
}
