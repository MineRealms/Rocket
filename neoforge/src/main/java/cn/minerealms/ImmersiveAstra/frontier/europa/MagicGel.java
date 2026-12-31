package cn.minerealms.ImmersiveAstra.frontier.europa;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

final class MagicGel extends Item {
    MagicGel() { super(new Properties()); }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> text, TooltipFlag flags) {
        text.add(Component.translatable("europa.immersiveastra.gel_hint"));
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (player.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.fail(stack);
        if (level instanceof ServerLevel server) {
            var aim = player.pick(20, 1, false).getLocation();
            if (player.isShiftKeyDown()) {
                var poison = new AreaEffectCloud(server, aim.x, aim.y, aim.z);
                poison.setOwner(player);
                poison.setRadius(3);
                poison.setWaitTime(0);
                poison.setDuration(80);
                poison.setPotionContents(new net.minecraft.world.item.alchemy.PotionContents(
                        java.util.Optional.empty(), java.util.Optional.empty(),
                        List.of(new MobEffectInstance(MobEffects.POISON, 100))));
                if (!server.addFreshEntity(poison)) return InteractionResultHolder.fail(stack);
            } else {
                var lightning = EntityType.LIGHTNING_BOLT.create(server);
                if (lightning == null) return InteractionResultHolder.fail(stack);
                if (player instanceof ServerPlayer caster) lightning.setCause(caster);
                lightning.moveTo(aim);
                if (!server.addFreshEntity(lightning)) return InteractionResultHolder.fail(stack);
            }
            if (!player.getAbilities().instabuild) stack.shrink(1);
            player.getCooldowns().addCooldown(this, 20);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
