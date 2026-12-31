package cn.minerealms.ImmersiveAstra.frontier.proxima;

import java.util.List;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.neoforged.fml.ModList;

final class MycelialScepter extends Item {
    static final TagKey<Block> MUSHROOMS = TagKey.create(Registries.BLOCK, ProximaFrontier.id("transformable_mushrooms"));

    MycelialScepter() { super(new Properties().stacksTo(1)); }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flags) {
        lines.add(Component.translatable("proxima.immersiveastra.scepter_hint"));
        if (ModList.get().isLoaded("thaumcraft")) lines.add(Component.translatable("proxima.immersiveastra.thaum_hint"));
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        var player = context.getPlayer();
        var level = context.getLevel();
        var pos = context.getClickedPos();
        if (player == null || !level.getBlockState(pos).is(MUSHROOMS)) return InteractionResult.PASS;
        if (!player.mayBuild() || !level.mayInteract(player, pos) || player.getCooldowns().isOnCooldown(this))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            var follower = ProximaFrontier.MUSHROOM_FOLLOWER.get().create(server);
            if (follower == null) return InteractionResult.FAIL;
            follower.moveTo(pos, player.getYRot(), 0);
            follower.tame(player);
            if (!server.noCollision(follower) || !server.addFreshEntity(follower)) return InteractionResult.FAIL;
            if (!server.removeBlock(pos, false)) {
                follower.discard();
                return InteractionResult.FAIL;
            }
            server.sendParticles(ParticleTypes.MYCELIUM, pos.getX() + .5, pos.getY() + .55, pos.getZ() + .5, 16, .4, .55, .4, .05);
            player.getCooldowns().addCooldown(this, 100);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var scepter = player.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown() || !ModList.get().isLoaded("thaumcraft"))
            return InteractionResultHolder.pass(scepter);
        if (player.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.fail(scepter);
        if (player instanceof ServerPlayer caster) {
            if (!MycelialThaumcraft.pay(caster)) {
                player.displayClientMessage(Component.translatable("proxima.immersiveastra.vis_required"), true);
                return InteractionResultHolder.fail(scepter);
            }
            var server = caster.serverLevel();
            for (var mob : server.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(6),
                    target -> target instanceof Enemy && player.distanceToSqr(target) <= 36 && player.hasLineOfSight(target)
                            && !target.isAlliedTo(player))) {
                mob.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 100), player);
                mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80), player);
            }
            server.sendParticles(ParticleTypes.MYCELIUM, player.getX(), player.getY(.5), player.getZ(), 48, 2, .55, 2, .12);
            player.getCooldowns().addCooldown(this, 160);
        }
        return InteractionResultHolder.sidedSuccess(scepter, level.isClientSide);
    }
}
