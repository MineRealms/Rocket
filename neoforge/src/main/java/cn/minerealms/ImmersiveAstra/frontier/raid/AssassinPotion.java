package cn.minerealms.ImmersiveAstra.frontier.raid;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/** Creative inventory only. Skips the random roll but never bypasses eligibility or the warrant. */
final class AssassinPotion extends Item {
    AssassinPotion() { super(new Properties().stacksTo(1).rarity(Rarity.EPIC)); }

    @Override public int getUseDuration(ItemStack stack, LivingEntity entity) { return 32; }
    @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.DRINK; }
    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return ItemUtils.startUsingInstantly(level, player, hand);
    }

    @Override public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity consumer) {
        if (consumer instanceof ServerPlayer player && Sin.request(player, true)
                && !player.getAbilities().instabuild) return new ItemStack(Items.GLASS_BOTTLE);
        return stack;
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("sin.immersiveastra.potion"));
    }
}
