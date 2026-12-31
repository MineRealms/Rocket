package cn.minerealms.ImmersiveAstra.frontier.raid;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

final class OmenPotion extends Item {
    OmenPotion() { super(new Properties().stacksTo(1).rarity(Rarity.RARE)); }

    @Override public int getUseDuration(ItemStack stack, LivingEntity entity) { return 32; }
    @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.DRINK; }
    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return ItemUtils.startUsingInstantly(level, player, hand);
    }

    @Override public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity consumer) {
        if (consumer instanceof ServerPlayer player) {
            player.addEffect(new MobEffectInstance(Raiders.OMEN, 20 * 60 * 20));
            if (!Incursions.tryStart(player))
                player.displayClientMessage(Component.translatable("raid.immersiveastra.pending"), false);
        }
        if (consumer instanceof Player player && !player.getAbilities().instabuild)
            return new ItemStack(Items.GLASS_BOTTLE);
        return stack;
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("raid.immersiveastra.hint"));
    }
}
