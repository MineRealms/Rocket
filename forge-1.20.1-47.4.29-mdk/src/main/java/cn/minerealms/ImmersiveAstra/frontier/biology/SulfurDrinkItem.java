package cn.minerealms.ImmersiveAstra.frontier.biology;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;

final class SulfurDrinkItem extends Item {
    private static final int EXPERIENCE = 16;

    SulfurDrinkItem() { super(new Properties().stacksTo(16)); }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return ItemUtils.startUsingInstantly(level, player, hand);
    }

    @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.DRINK; }
    @Override public int getUseDuration(ItemStack stack) { return 32; }

    @Override public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (!(entity instanceof Player player)) return stack;
        if (player instanceof ServerPlayer server) {
            server.giveExperiencePoints(EXPERIENCE);
            if (ModList.get().isLoaded("thaumcraft")) {
                int restored = ThaumWandCharge.restore(server);
                server.displayClientMessage(Component.translatable("biology.immersiveastra.sulfur_vis", restored / 100.0), true);
            }
        }
        return ItemUtils.createFilledResult(stack, player, new ItemStack(Items.GLASS_BOTTLE));
    }

    @Override public void appendHoverText(ItemStack stack, @javax.annotation.Nullable Level level,
                                          List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("biology.immersiveastra.sulfur_tooltip"));
    }
}
