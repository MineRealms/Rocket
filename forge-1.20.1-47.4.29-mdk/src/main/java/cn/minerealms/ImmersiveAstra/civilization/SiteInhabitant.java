package cn.minerealms.ImmersiveAstra.civilization;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class SiteInhabitant extends PathfinderMob {
    public SiteInhabitant(EntityType<? extends SiteInhabitant> type, Level level) {
        super(type, level);
    }

    static AttributeSupplier.Builder attributes(EntityType<?> type) {
        boolean sentry = type == Civilization.SENTRY.get();
        boolean lurker = type == Civilization.LURKER.get();
        return createMobAttributes().add(Attributes.MAX_HEALTH, sentry ? 30 : 18)
                .add(Attributes.MOVEMENT_SPEED, lurker ? 0.31 : 0.22)
                .add(Attributes.FOLLOW_RANGE, lurker ? 5 : 10)
                .add(Attributes.ATTACK_DAMAGE, sentry ? 4 : 3);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        if (getType() == Civilization.SENTRY.get() || getType() == Civilization.LURKER.get()) {
            targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
                    target -> level().getDifficulty() != Difficulty.PEACEFUL));
            goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.1, false));
        } else {
            goalSelector.addGoal(1, new PanicGoal(this, 1.25));
        }
        if (getType() != Civilization.LURKER.get()) goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.65));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 7));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (tickCount % 100 != 0 || getType() != Civilization.MENDER.get() || getLastHurtByMob() != null) return;
        BlockPos origin = blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-5,-1,-5), origin.offset(5,1,5))) {
            if (!level().hasChunkAt(pos) || !level().getBlockState(pos).is(Civilization.MIRROR.get())) continue;
            if (pos.closerToCenterThan(position(), 2.5)) {
                ((ServerLevel)level()).sendParticles(ParticleTypes.ELECTRIC_SPARK,
                        pos.getX()+0.5, pos.getY()+1.05, pos.getZ()+0.5, 4, 0.15, 0.05, 0.15, 0.02);
            } else getNavigation().moveTo(pos.getX()+0.5, pos.getY()+1, pos.getZ()+0.5, 0.85);
            break;
        }
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        boolean engineer = getType() == Civilization.ENGINEER.get();
        if (!engineer && getType() != Civilization.PORTER.get()) return super.mobInteract(player, hand);
        if (level().isClientSide) return InteractionResult.SUCCESS;
        String reply = "porter";
        BlockPos origin = blockPosition();
        boolean flowing = false;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-8,-2,-8), origin.offset(8,2,8))) {
            if (!level().hasChunkAt(pos)) continue;
            var state = level().getBlockState(pos);
            if (state.is(Civilization.PUMP.get()) && state.getValue(BlockStateProperties.LIT)) {
                flowing = true;
                break;
            }
        }
        if (engineer) reply = flowing ? "water_running" : "engineer";
        else if (flowing) {
            reply = "trade_offer";
            var payment = player.getItemInHand(hand);
            if (payment.is(Items.CLAY_BALL) && payment.getCount() >= 3) {
                if (!player.getAbilities().instabuild) payment.shrink(3);
                ItemStack ration = new ItemStack(Items.BREAD);
                if (!player.getInventory().add(ration)) player.drop(ration, false);
                reply = "traded";
            }
        }
        player.displayClientMessage(Component.translatable("site.immersiveastra." + reply), true);
        return InteractionResult.CONSUME;
    }
}
