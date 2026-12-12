package cn.minerealms.ImmersiveAstra.civilization;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import java.util.UUID;

public final class SaltSwarm extends PathfinderMob {
    private static final EntityDataAccessor<Boolean> AGITATED = SynchedEntityData.defineId(SaltSwarm.class, EntityDataSerializers.BOOLEAN);
    private UUID operator;
    private int emergenceTicks = -1;

    public SaltSwarm(EntityType<? extends SaltSwarm> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 6).add(Attributes.MOVEMENT_SPEED, 0.29)
                .add(Attributes.ATTACK_DAMAGE, 1.5).add(Attributes.FOLLOW_RANGE, 10);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.0, false));
        goalSelector.addGoal(3, new WaterAvoidingRandomStrollGoal(this, 0.65));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(AGITATED, false);
    }

    public boolean isAgitated() { return entityData.get(AGITATED); }

    void disturb(Player player) {
        emergenceTicks = 600;
        if (!player.isCreative() && !player.isSpectator()) {
            operator = player.getUUID();
            setTarget(player);
        }
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (emergenceTicks > 0 && --emergenceTicks == 0) {
            discard();
            return;
        }
        if (operator != null && tickCount % 10 == 0) {
            Player player = level().getPlayerByUUID(operator);
            if (player == null || !player.isAlive() || player.isSpectator() || player.isCreative() || distanceToSqr(player) > 100) {
                if (getTarget() != null && operator.equals(getTarget().getUUID())) setTarget(null);
                operator = null;
            } else if (getTarget() == null) setTarget(player);
        }
        entityData.set(AGITATED, getTarget() != null);
    }

    @Override protected SoundEvent getAmbientSound() { return SoundEvents.SILVERFISH_AMBIENT; }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.SILVERFISH_HURT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.SILVERFISH_DEATH; }
    @Override public MobType getMobType() { return MobType.ARTHROPOD; }
    @Override protected boolean shouldDespawnInPeaceful() { return true; }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("EmergenceTicks", emergenceTicks);
        if (operator != null) tag.putUUID("PumpOperator", operator);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        emergenceTicks = tag.contains("EmergenceTicks") ? tag.getInt("EmergenceTicks") : -1;
        operator = tag.hasUUID("PumpOperator") ? tag.getUUID("PumpOperator") : null;
    }
}
