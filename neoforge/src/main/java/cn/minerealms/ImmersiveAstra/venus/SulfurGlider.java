package cn.minerealms.ImmersiveAstra.venus;

import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

public final class SulfurGlider extends FlyingMob implements Enemy {
    private static final EntityDataAccessor<Boolean> DIVING =
            SynchedEntityData.defineId(SulfurGlider.class, EntityDataSerializers.BOOLEAN);
    private Vec3 home;
    private int nextDive;
    private int diveEnd;
    private float orbitAngle;

    SulfurGlider(EntityType<? extends SulfurGlider> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 18).add(Attributes.ATTACK_DAMAGE, 4)
                .add(Attributes.MOVEMENT_SPEED, 0.24).add(Attributes.FOLLOW_RANGE, 20);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);

        builder.define(DIVING, false);
    }

    public boolean isDiving() {
        return entityData.get(DIVING);
    }

    @Override protected void registerGoals() {
        targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, 16, true, false, null));
    }

    @Override protected boolean shouldDespawnInPeaceful() {
        return true;
    }

    @Override protected void customServerAiStep() {
        if (home == null) {
            home = position().add(0, 4, 0);
            orbitAngle = random.nextFloat() * Mth.TWO_PI;
            nextDive = tickCount + 55;
        }
        var target = getTarget();
        boolean canAttack = target != null && target.isAlive() && distanceToSqr(target) < 400 && hasLineOfSight(target);
        if (isDiving() && (!canAttack || tickCount >= diveEnd || horizontalCollision)) stopDive();

        if (!isDiving() && canAttack && tickCount >= nextDive && getY() >= target.getY() + 2.5) {
            entityData.set(DIVING, true);
            diveEnd = tickCount + 23;
            playSound(SoundEvents.BAT_TAKEOFF, 0.9f, 0.65f);
        }

        if (isDiving()) {
            if (getBoundingBox().inflate(0.40).intersects(target.getBoundingBox())) {
                doHurtTarget(target);
                stopDive();
            } else {
                steer(target.position().add(0, 1, 0), 0.72);
                return;
            }
        }
        orbit(canAttack ? target : null);
    }

    private void stopDive() {
        entityData.set(DIVING, false);
        nextDive = tickCount + 90;
    }

    private void orbit(LivingEntity target) {
        orbitAngle += 0.055f;
        Vec3 center = target == null ? home : target.position().add(0, 6, 0);
        double x = center.x + Mth.cos(orbitAngle) * 7;
        double z = center.z + Mth.sin(orbitAngle) * 7;
        BlockPos column = BlockPos.containing(x, getY(), z);
        if (!level().hasChunkAt(column)) {
            steer(center, 0.20);
            return;
        }
        double floor = level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
        double height = Math.min(level().getMaxBuildHeight() - 3, Math.max(center.y, floor + 4));
        steer(new Vec3(x, height, z), 0.28);
    }

    private void steer(Vec3 destination, double speed) {
        Vec3 movement = getDeltaMovement().lerp(destination.subtract(position()).normalize().scale(speed), 0.22);
        if (!level().hasChunkAt(BlockPos.containing(position().add(movement.scale(4))))) {
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        setDeltaMovement(movement);
        if (movement.horizontalDistanceSqr() > 1.0e-4) {
            setYRot((float) Math.atan2(movement.z, movement.x) * Mth.RAD_TO_DEG - 90);
            yBodyRot = getYRot();
            yHeadRot = getYRot();
        }
    }
}
