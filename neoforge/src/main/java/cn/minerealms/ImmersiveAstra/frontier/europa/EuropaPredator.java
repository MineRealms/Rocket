package cn.minerealms.ImmersiveAstra.frontier.europa;

import cn.minerealms.ImmersiveAstra.frontier.biology.BioResources;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.SmoothSwimmingLookControl;
import net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomSwimmingGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec3;

final class EuropaPredator extends Monster {
    private static final EntityDataAccessor<Integer> BELL_WIDTH =
            SynchedEntityData.defineId(EuropaPredator.class, EntityDataSerializers.INT);
    private final boolean jelly;

    EuropaPredator(EntityType<? extends EuropaPredator> type, Level level, boolean jelly) {
        super(type, level);
        this.jelly = jelly;
        moveControl = new SmoothSwimmingMoveControl(this, 75, 12, .36f, .1f, false);
        lookControl = new SmoothSwimmingLookControl(this, 12);
    }

    static AttributeSupplier.Builder attributes(boolean jelly) {
        return createMonsterAttributes().add(Attributes.MAX_HEALTH, jelly ? 44 : 32)
                .add(Attributes.ATTACK_DAMAGE, jelly ? 6 : 5).add(Attributes.FOLLOW_RANGE, 18)
                .add(Attributes.MOVEMENT_SPEED, jelly ? .23 : .32);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.1, true) {
            @Override protected boolean canPerformAttack(LivingEntity target) {
                return jelly ? isTimeToAttack() && getSensing().hasLineOfSight(target)
                        && distanceToSqr(target) <= Mth.square(getBbWidth() * .5 + target.getBbWidth() * .5 + 1.35)
                        : super.canPerformAttack(target);
            }
        });
        goalSelector.addGoal(3, new RandomSwimmingGoal(this, .85, 30));
        targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false, LivingEntity::isInWater));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, EuropaPredator.class, 16, true, false,
                other -> other.getType() != getType() && other.isInWater()));
    }

    @Override protected WaterBoundPathNavigation createNavigation(Level level) {
        return new WaterBoundPathNavigation(this, level);
    }

    @Override public boolean canDrownInFluidType(net.neoforged.neoforge.fluids.FluidType type) { return false; }
    @Override public boolean isPushedByFluid() { return false; }
    @Override public int getMaxSpawnClusterSize() { return 2; }

    @Override public void travel(Vec3 motion) {
        if (isEffectiveAi() && isInWater()) {
            moveRelative(getSpeed(), motion);
            move(MoverType.SELF, getDeltaMovement());
            setDeltaMovement(getDeltaMovement().scale(.85));
        } else {
            super.travel(motion);
        }
    }

    @Override public void aiStep() {
        super.aiStep();
        if (!level().isClientSide && !isInWaterOrBubble() && tickCount % 20 == 0)
            hurt(damageSources().dryOut(), 2);
    }

    @Override public boolean doHurtTarget(Entity target) {
        if (!isInWater() || !target.isInWater()) return false;
        swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        if (!super.doHurtTarget(target)) return false;
        if (jelly && target instanceof LivingEntity living)
            living.addEffect(new MobEffectInstance(MobEffects.POISON, 80), this);
        return true;
    }

    @Override protected void dropCustomDeathLoot(ServerLevel server, DamageSource source, boolean recentlyHit) {
        super.dropCustomDeathLoot(server, source, recentlyHit);
        int looting = source.getEntity() instanceof LivingEntity killer ? EnchantmentHelper.getEnchantmentLevel(
                server.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.LOOTING), killer) : 0;
        spawnAtLocation(new net.minecraft.world.item.ItemStack(jelly ? Europa.GEL.get() : BioResources.FAT.get(),
                1 + random.nextInt(2) + (looting > 0 ? random.nextInt(looting + 1) : 0)));
    }

    static boolean maySpawn(EntityType<EuropaPredator> type, ServerLevelAccessor level, MobSpawnType reason,
                            BlockPos pos, RandomSource random) {
        return level.getLevel().dimension().equals(Europa.DIMENSION) && level.getDifficulty() != Difficulty.PEACEFUL
                && pos.getY() > -42 && pos.getY() < Europa.OCEAN_TOP - 3
                && level.getFluidState(pos).is(FluidTags.WATER) && level.getFluidState(pos.above()).is(FluidTags.WATER);
    }

    @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty,
            MobSpawnType reason, @Nullable SpawnGroupData group) {
        if (jelly) {
            setBellWidth(2 + random.nextInt(3));
            if (!level.noCollision(this, getBoundingBox())) setBellWidth(2);
        }
        return super.finalizeSpawn(level, difficulty, reason, group);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(BELL_WIDTH, 2);
    }

    int bellWidth() { return entityData.get(BELL_WIDTH); }
    void setBellWidth(int width) { entityData.set(BELL_WIDTH, Mth.clamp(width, 2, 4)); }

    @Override protected EntityDimensions getDefaultDimensions(Pose pose) {
        return jelly ? EntityDimensions.scalable(bellWidth(), 2) : super.getDefaultDimensions(pose);
    }

    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (BELL_WIDTH.equals(key)) refreshDimensions();
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (jelly) tag.putInt("BellWidth", bellWidth());
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (jelly && tag.contains("BellWidth")) setBellWidth(tag.getInt("BellWidth"));
    }
}
