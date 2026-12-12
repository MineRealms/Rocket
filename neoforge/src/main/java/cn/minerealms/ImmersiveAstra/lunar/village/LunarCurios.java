package cn.minerealms.ImmersiveAstra.lunar.village;

import java.util.List;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

final class LunarCurios {
    static final class Prism extends Item {
        Prism() {
            super(new Properties().durability(24));
        }

        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("item.immersiveastra.moonshade_prism.usage"));
        }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack stack = player.getItemInHand(hand);
            if (!level.isClientSide()) {
                player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 300));
                player.getCooldowns().addCooldown(this, 600);
                stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
        }
    }

    static final class Whistle extends Item {
        Whistle() {
            super(new Properties().stacksTo(1));
        }

        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("item.immersiveastra.lunar_echo_whistle.usage"));
        }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            if (level instanceof ServerLevel server) {
                server.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1, 0.7f);
                for (var resident : server.getEntitiesOfClass(LunarVillager.class, player.getBoundingBox().inflate(8))) {
                    if (!resident.hasLineOfSight(player)) continue;
                    resident.getLookControl().setLookAt(player);
                    server.sendParticles(ParticleTypes.NOTE, resident.getX(), resident.getEyeY() + 0.3, resident.getZ(),
                            1, 0, 0, 0, 0);
                }
                player.getCooldowns().addCooldown(this, 60);
            }
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide());
        }
    }

    private LunarCurios() {}
}
