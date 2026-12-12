package cn.minerealms.ImmersiveAstra.civilization;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/** A survey instrument with one replaceable reference point per stack. */
final class DriftRangefinder extends Item {
    private static final String MARK = "SurveyBenchmark";

    DriftRangefinder() { super(new Properties().stacksTo(1)); }

    @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || !player.isShiftKeyDown()) return InteractionResult.PASS;
        Level level = context.getLevel();
        if (!level.isClientSide) {
            var datum = new net.minecraft.nbt.CompoundTag();
            BlockPos pos = context.getClickedPos();
            datum.putLong("Pos", pos.asLong());
            datum.putString("Dimension", level.dimension().location().toString());
            CustomData.update(DataComponents.CUSTOM_DATA,
                    stack, data -> data.put(MARK, datum));
            player.displayClientMessage(Component.translatable("range.immersiveastra.marked", pos.getX(), pos.getY(), pos.getZ()), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide) {
            var mark = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound(MARK);
            Component reading;
            if (mark.isEmpty() || !mark.contains("Pos", Tag.TAG_LONG)) {
                reading = Component.translatable("range.immersiveastra.hint");
            } else if (!level.dimension().location().toString().equals(mark.getString("Dimension"))) {
                reading = Component.translatable("range.immersiveastra.other", mark.getString("Dimension"));
            } else {
                var delta = BlockPos.of(mark.getLong("Pos")).subtract(player.blockPosition());
                long horizontal = Math.round(Math.hypot(delta.getX(), delta.getZ()));
                reading = Component.translatable("range.immersiveastra.reading", horizontal, delta.getX(), delta.getY(), delta.getZ());
            }
            player.displayClientMessage(reading, true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flags) {
        lines.add(Component.translatable("range.immersiveastra.hint").withStyle(ChatFormatting.GRAY));
    }
}
