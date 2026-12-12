package cn.minerealms.ImmersiveAstra.venus;

import static cn.minerealms.ImmersiveAstra.venus.VenusGlazeworks.*;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;

final class TempleAltar extends Block {
    static final String OATH = "AstraGlazeOath";
    static final String FAVORS = "AstraGlazeFavors";
    static final String VIGIL_REWARD = "AstraGlazeVigil";

    TempleAltar() {
        super(Properties.ofFullCopy(Blocks.DEEPSLATE_BRICKS).strength(-1, 3600000).noLootTable()
                .pushReaction(PushReaction.BLOCK).lightLevel(state -> 10));
    }

    private static void notify(Player player, String key) {
        player.displayClientMessage(Component.translatable("glaze.immersiveastra." + key), true);
    }

    @Override public ItemInteractionResult useItemOn(ItemStack heldStack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.isSpectator() || !level.mayInteract(player, pos)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        var flags = Resonator.flags(player);
        var held = player.getItemInHand(hand);
        if (this == VIGIL.get()) {
            if (flags.getBoolean(VIGIL_REWARD)) {
                notify(player, "done");
            } else if (flags.getInt(FAVORS) != 3 || !held.is(DeepVenus.PASS.get())) {
                notify(player, "vigil");
            } else if (!level.getEntitiesOfClass(TempleHorror.class, new AABB(pos).inflate(8),
                    TempleHorror::isAlive).isEmpty()) {
                notify(player, "occupied");
            } else {
                flags.putBoolean(VIGIL_REWARD, true);
                var prize = new ItemStack(LAMP.get(), 8);
                if (!player.addItem(prize)) player.drop(prize, false);
                notify(player, "reward");
            }
        } else {
            int order = this == AMBER.get() ? 1 : 2;
            if (flags.getInt(OATH) == order) {
                notify(player, order == 1 ? "gather" : "guard");
            } else if (held.is(GLASS.get())) {
                if (!player.getAbilities().instabuild) held.shrink(1);
                flags.putInt(OATH, order);
                level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1, order * .55f);
                notify(player, order == 1 ? "gather" : "guard");
            } else {
                notify(player, order == 1 ? "amber" : "jade");
            }
        }
        return ItemInteractionResult.CONSUME;
    }

    static boolean redeem(Player player, InteractionHand hand, boolean gatherer) {
        var held = player.getItemInHand(hand);
        var level = player.level();
        boolean peaceful = level.getDifficulty() == Difficulty.PEACEFUL
                || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING);
        if (!held.is(CINDER.get()) && !(peaceful && held.is(GLASS.get()))) return false;
        var flags = Resonator.flags(player);
        int order = gatherer ? 1 : 2;
        if (flags.getInt(OATH) != order) {
            notify(player, gatherer ? "amber" : "jade");
            return true;
        }
        if (!player.getAbilities().instabuild) held.shrink(1);
        flags.putInt(FAVORS, flags.getInt(FAVORS) | order);
        player.addEffect(new MobEffectInstance(gatherer ? MobEffects.NIGHT_VISION : MobEffects.DAMAGE_RESISTANCE, 2400));
        notify(player, gatherer ? "light" : "shield");
        return true;
    }
}
