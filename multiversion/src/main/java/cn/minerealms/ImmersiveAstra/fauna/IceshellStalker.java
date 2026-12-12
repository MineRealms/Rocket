package cn.minerealms.ImmersiveAstra.fauna;

import cn.minerealms.ImmersiveAstra.frontier.proxima.ProximaFrontier;
import cn.minerealms.ImmersiveAstra.frontier.proxima.VeilFauna;
import java.util.EnumSet;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

public final class IceshellStalker extends Monster {
    private static final EntityDataAccessor<Boolean> COILED =
            SynchedEntityData.defineId(IceshellStalker.class, EntityDataSerializers.BOOLEAN);

    IceshellStalker(EntityType<? extends IceshellStalker> type, Level level) {
        super(type, level);
    }

    static AttributeSupplier.Builder attributes() {
        return createMonsterAttributes().add(Attributes.MAX_HEALTH, 16)
                .add(Attributes.MOVEMENT_SPEED, 0.23).add(Attributes.FOLLOW_RANGE, 8)
                .add(Attributes.ATTACK_DAMAGE, 3);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);

        builder.define(COILED, false);
    }

    boolean isCoiled() {
        return entityData.get(COILED);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new Pounce());
        goalSelector.addGoal(2, new WaterAvoidingRandomStrollGoal(this, 0.65));
        targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, 12, true, false, null));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, VeilFauna.class, 22, true, false,
                prey -> tickCount >= fedUntil && prey.getType() == ProximaFrontier.DEER.get()));
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Mossback.class, 35, true, false,
                prey -> tickCount >= fedUntil));
    }

    private int fedUntil;

    @Override public boolean doHurtTarget(net.minecraft.world.entity.Entity target) {
        boolean hit = super.doHurtTarget(target);
        if (hit && !target.isAlive() && (target instanceof VeilFauna || target instanceof Mossback)) {
            heal(5);
            fedUntil = tickCount + 2400;
        }
        return hit;
    }

    private final class Pounce extends Goal {
        private LivingEntity target;
        private int elapsed;
        private int nextPounce;

        Pounce() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
        }

        @Override public boolean canUse() {
            target = getTarget();
            return tickCount >= nextPounce && onGround() && target != null && target.isAlive()
                    && distanceToSqr(target) <= 30.25 && hasLineOfSight(target);
        }

        @Override public boolean canContinueToUse() {
            return target != null && target == getTarget() && target.isAlive()
                    && elapsed < 27 && distanceToSqr(target) < 100 && (elapsed >= 12 || hasLineOfSight(target));
        }

        @Override public void start() {
            elapsed = 0;
            getNavigation().stop();
            entityData.set(COILED, true);
            playSound(SoundEvents.POWDER_SNOW_STEP, 0.8f, 0.65f);
        }

        @Override public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override public void tick() {
            getLookControl().setLookAt(target, 30, 20);
            elapsed++;
            if (elapsed == 12) {
                entityData.set(COILED, false);
                var heading = target.position().subtract(position()).multiply(1, 0, 1).normalize();
                setDeltaMovement(heading.x * 0.65, 0.36, heading.z * 0.65);
                hasImpulse = true;
            }
            if (elapsed >= 12 && distanceToSqr(target) < 2.56 && hasLineOfSight(target)) {
                doHurtTarget(target);
                elapsed = 27;
            }
        }

        @Override public void stop() {
            nextPounce = tickCount + 32;
            entityData.set(COILED, false);
            target = null;
        }
    }
}
