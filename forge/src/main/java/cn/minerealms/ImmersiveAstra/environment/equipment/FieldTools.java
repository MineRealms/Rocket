package cn.minerealms.ImmersiveAstra.environment.equipment;

import cn.minerealms.ImmersiveAstra.environment.Habitats;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import org.jetbrains.annotations.Nullable;

import java.util.List;

final class FieldTools {
    private FieldTools() {}

    static final class Monitor extends Item {
        Monitor() { super(new Properties().stacksTo(1)); }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            if (player instanceof ServerPlayer server) reading(server, BlockPos.containing(server.getEyePosition()));
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
        }

        @Override public InteractionResult useOn(UseOnContext context) {
            if (context.getPlayer() instanceof ServerPlayer server)
                reading(server, context.getClickedPos().relative(context.getClickedFace()));
            return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
        }

        @Override public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable(getDescriptionId() + ".hint"));
        }

        private static void reading(ServerPlayer player, BlockPos pos) {
            var sample = Habitats.sample(player.serverLevel(), pos);
            var air = Component.translatable("immersiveastra.habitat_gear." + (sample.breathable() ? "safe" : "unsafe"));
            var soil = Component.translatable("immersiveastra.habitat_gear." + (sample.humid() ? "moist" : "dry"));
            player.displayClientMessage(Component.translatable("immersiveastra.habitat_gear.monitor_readout",
                    air, sample.pressure(), sample.temperature(), soil, pos.toShortString()), true);
        }
    }

    static final class EmergencyAir extends Item {
        EmergencyAir() { super(new Properties().stacksTo(8)); }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            var stack = player.getItemInHand(hand);
            if (player instanceof ServerPlayer server) {
                if (!HabitatEquipment.activateEmergency(server)) {
                    server.displayClientMessage(Component.translatable("immersiveastra.habitat_gear.air_not_needed"), true);
                    return InteractionResultHolder.fail(stack);
                }
                if (!player.getAbilities().instabuild) stack.shrink(1);
                player.getCooldowns().addCooldown(this, 20);
                server.displayClientMessage(Component.translatable("immersiveastra.habitat_gear.air_started",
                        HabitatEquipment.emergencySeconds(server)), true);
                level.playSound(null, player.blockPosition(), SoundEvents.BOTTLE_FILL, SoundSource.PLAYERS, .75F, .85F);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }

        @Override public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable(getDescriptionId() + ".hint"));
        }
    }

    private abstract static class PoweredTool extends Item implements GearPower.Device {
        private final int capacity;

        PoweredTool(int capacity) {
            super(new Properties().stacksTo(1));
            this.capacity = capacity;
        }

        @Override public int capacity() { return capacity; }
        @Override public ICapabilityProvider initCapabilities(ItemStack stack, @Nullable CompoundTag nbt) {
            return GearPower.provider(stack);
        }
        @Override public boolean isBarVisible(ItemStack stack) { return true; }
        @Override public int getBarWidth(ItemStack stack) { return GearPower.barWidth(stack); }
        @Override public int getBarColor(ItemStack stack) { return GearPower.stored(stack) == 0 ? 0xC57958 : 0x42C6C4; }
        @Override public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable(getDescriptionId() + ".hint"));
            lines.add(Component.translatable("item.immersiveastra.habitat_gear.charge", GearPower.stored(stack), capacity));
        }
    }

    static final class PulseDefender extends PoweredTool {
        static final int COST = 1600;
        private static final double RANGE = 12;

        PulseDefender() { super(40_000); }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            var stack = player.getItemInHand(hand);
            if (player.isSpectator() || player.getCooldowns().isOnCooldown(this) || GearPower.stored(stack) < COST)
                return InteractionResultHolder.fail(stack);
            if (level instanceof ServerLevel world) {
                var start = player.getEyePosition();
                var rayEnd = start.add(player.getLookAngle().scale(RANGE));
                var block = level.clip(new ClipContext(start, rayEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                var end = block.getType() == HitResult.Type.BLOCK ? block.getLocation() : rayEnd;
                var hit = ProjectileUtil.getEntityHitResult(world, player, start, end,
                        player.getBoundingBox().expandTowards(end.subtract(start)).inflate(1),
                        entity -> entity instanceof LivingEntity living && living.isAlive() && !living.isSpectator()
                                && (living instanceof Player || living.isPickable()));
                if (hit == null || !(hit.getEntity() instanceof LivingEntity target) || !pulse(player, target, stack)) {
                    player.displayClientMessage(Component.translatable("immersiveastra.habitat_gear.no_hostile"), true);
                    return InteractionResultHolder.fail(stack);
                }
                world.sendParticles(ParticleTypes.ELECTRIC_SPARK, target.getX(), target.getY() + .6, target.getZ(),
                        14, .3, .5, .3, .09);
                level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE,
                        SoundSource.PLAYERS, .7F, 1.5F);
                player.getCooldowns().addCooldown(this, 35);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }

        static boolean pulse(Player operator, LivingEntity target, ItemStack stack) {
            if (!stack.is(HabitatEquipment.PULSE.get()) || !target.isAlive() || target.isAlliedTo(operator)
                    || target instanceof Player || !(target instanceof Enemy)
                    || target instanceof NeutralMob neutral && !neutral.isAngryAt(operator)
                    || !GearPower.spend(stack, COST)) return false;
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 3), operator);
            target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100, 1), operator);
            return true;
        }
    }

    static final class RescueTether extends PoweredTool {
        private static final int COST = 400;

        RescueTether() { super(36_000); }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            var stack = player.getItemInHand(hand);
            if (player.isSpectator() || player.isPassenger() || player.getAbilities().flying
                    || player.getCooldowns().isOnCooldown(this) || GearPower.stored(stack) < COST)
                return InteractionResultHolder.fail(stack);
            var eye = player.getEyePosition();
            var hit = level.clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(10)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (hit.getType() != HitResult.Type.BLOCK || eye.distanceToSqr(hit.getLocation()) < 2.25)
                return InteractionResultHolder.fail(stack);
            if (level instanceof ServerLevel world && GearPower.spend(stack, COST)) {
                var pull = hit.getLocation().subtract(eye).normalize().scale(.48);
                var velocity = player.getDeltaMovement().scale(.35).add(pull);
                player.setDeltaMovement(velocity.lengthSqr() > .64 ? velocity.normalize().scale(.8) : velocity);
                player.hurtMarked = true;
                player.fallDistance = Math.min(player.fallDistance, 3F);
                player.getCooldowns().addCooldown(this, 16);
                world.sendParticles(ParticleTypes.END_ROD, hit.getLocation().x, hit.getLocation().y, hit.getLocation().z,
                        6, .1, .1, .1, .01);
                level.playSound(null, player.blockPosition(), SoundEvents.CROSSBOW_LOADING_MIDDLE,
                        SoundSource.PLAYERS, .55F, 1.55F);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
    }
}
