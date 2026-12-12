package cn.minerealms.ImmersiveAstra.frontier.mars;

import static cn.minerealms.ImmersiveAstra.frontier.mars.MarsFrontier.*;

import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

final class VaultWarden extends PathfinderMob implements ResidentBehavior.Resident {
    private final ResidentBehavior resident = new ResidentBehavior(this, ResidentBehavior.Community.MARTIAN, ResidentBehavior.Role.GUARD);

    VaultWarden(EntityType<? extends VaultWarden> type, Level level) {
        super(type, level);
        resident.install(goalSelector, 2);
    }

    @Override public ResidentBehavior residentBehavior() { return resident; }

    static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 68).add(Attributes.MOVEMENT_SPEED, .26)
                .add(Attributes.FOLLOW_RANGE, 24).add(Attributes.ATTACK_DAMAGE, 7)
                .add(Attributes.ARMOR, 9).add(Attributes.KNOCKBACK_RESISTANCE, .75);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.15, false));
        goalSelector.addGoal(2, new MoveTowardsRestrictionGoal(this, 1.1));
        goalSelector.addGoal(3, new WaterAvoidingRandomStrollGoal(this, .65));
        goalSelector.addGoal(4, new LookAtPlayerGoal(this, Player.class, 8));
        targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, 6, true, false,
                target -> target instanceof Player player && isWithinRestriction(player.blockPosition())
                        && (resident.wantsToDefend(player) || GuildRecord.embargo(player))));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Mob.class, 12, true, false,
                target -> target instanceof Enemy && isWithinRestriction(target.blockPosition())));
    }

    @Override public void aiStep() {
        if (!level().isClientSide) {
            if (!hasRestriction()) restrictTo(blockPosition(), 19);
            var target = getTarget();
            if (target != null && (!isWithinRestriction(target.blockPosition())
                    || target instanceof Player player && !resident.wantsToDefend(player) && !GuildRecord.embargo(player))) {
                setTarget(null);
                getNavigation().stop();
            }
        }
        super.aiStep();
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        if (hurt && !level().isClientSide && source.getEntity() instanceof Player player) GuildRecord.alarm(player);
        return hurt;
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator()) return InteractionResult.PASS;
        if (!level().isClientSide) {
            var stack = player.getItemInHand(hand);
            if (GuildRecord.embargo(player)) player.displayClientMessage(message("closed"), true);
            else if (stack.is(Items.COPPER_INGOT) && getHealth() < getMaxHealth()) {
                if (!player.isCreative()) stack.shrink(1);
                heal(12);
                playSound(SoundEvents.IRON_GOLEM_REPAIR, 1f, .9f);
            } else player.displayClientMessage(message("warden"), true);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override public boolean removeWhenFarAway(double distance) { return false; }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (hasRestriction()) tag.putLong("Post", getRestrictCenter().asLong());
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("Post")) restrictTo(BlockPos.of(tag.getLong("Post")), 19);
    }
}
