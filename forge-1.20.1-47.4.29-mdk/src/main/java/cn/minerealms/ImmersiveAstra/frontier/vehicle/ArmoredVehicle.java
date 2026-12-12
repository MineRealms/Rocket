package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

public final class ArmoredVehicle extends Entity {
    static final float MAX_INTEGRITY = 80;
    static final double HALF_WIDTH = 1;
    static final double HALF_LENGTH = 1.5;
    static final double HEIGHT = 2;
    private static final double RAM_SPEED = .11;
    private static final EntityDataAccessor<Float> INTEGRITY =
            SynchedEntityData.defineId(ArmoredVehicle.class, EntityDataSerializers.FLOAT);

    final Map<UUID, Long> recentImpacts = new HashMap<>();
    final Map<BlockPos, Long> deniedBlocks = new HashMap<>();
    private float speed;
    private Vec3 nextPosition = Vec3.ZERO;
    private float nextYaw;
    private int interpolation;
    private float treadAngle, previousTreadAngle;

    public ArmoredVehicle(EntityType<? extends ArmoredVehicle> type, Level level) {
        super(type, level);
        blocksBuilding = true;
        setMaxUpStep(.55f);
    }

    @Override protected void defineSynchedData() { entityData.define(INTEGRITY, MAX_INTEGRITY); }

    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }

    @Override protected AABB makeBoundingBox() {
        double heading = getYRot() * Mth.DEG_TO_RAD;
        double width = HALF_WIDTH * Math.abs(Math.cos(heading)) + HALF_LENGTH * Math.abs(Math.sin(heading));
        double length = HALF_WIDTH * Math.abs(Math.sin(heading)) + HALF_LENGTH * Math.abs(Math.cos(heading));
        return new AABB(getX() - width, getY(), getZ() - length, getX() + width, getY() + HEIGHT, getZ() + length);
    }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide) {
            animateMotion();
            return;
        }
        if (!(level() instanceof ServerLevel server)) return;
        // Vanilla sends steering input while mounted. The vehicle itself stays under server authority.
        var driver = getFirstPassenger() instanceof ServerPlayer player && player.isAlive() && !player.isSpectator() ? player : null;
        if (driver != null) steer(driver.xxa);
        var throttle = driver == null ? 0 : driver.zza;
        float desiredSpeed = throttle >= 0 ? throttle * .30f : throttle * .16f;
        if (isInWater()) desiredSpeed *= .35f;
        speed = Mth.approach(speed, desiredSpeed, throttle == 0 ? .064f : .045f);
        Vec3 travel = Vec3.directionFromRotation(0, getYRot()).scale(speed);
        var origin = position();
        var startBox = getBoundingBox();
        boolean ramming = driver != null && !isInWater() && !isInLava()
                && Math.abs(throttle) > .1 && Math.abs(speed) >= RAM_SPEED && Math.signum(throttle) == Math.signum(speed);
        if (ramming) VehicleImpact.breakAhead(this, server, driver, travel);
        double fall = isNoGravity() ? getDeltaMovement().y : Math.max(-.75, getDeltaMovement().y - .08);
        move(MoverType.SELF, new Vec3(travel.x, fall, travel.z));
        var moved = position().subtract(origin);
        if (ramming && moved.horizontalDistance() >= RAM_SPEED)
            VehicleImpact.crush(this, server, driver, startBox, origin, moved);
        // Keep building drive force against an obstacle while the driver holds the throttle.
        if (horizontalCollision && throttle == 0) speed = 0;
        setDeltaMovement(new Vec3(moved.x, verticalCollision ? 0 : fall, moved.z));
    }

    private void steer(float input) {
        if (Math.abs(input) < .05f) return;
        float oldYaw = getYRot();
        setYRot(Mth.wrapDegrees(oldYaw - Mth.clamp(input, -1, 1) * 5f));
        var turningBox = makeBoundingBox();
        if (level().getBlockCollisions(this, turningBox.deflate(1.0e-5)).iterator().hasNext()) setYRot(oldYaw);
        else setBoundingBox(turningBox);
    }

    @Override public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps, boolean teleport) {
        nextPosition = new Vec3(x, y, z);
        nextYaw = yaw;
        if (teleport || position().distanceToSqr(nextPosition) > 25) {
            interpolation = 0;
            setYRot(yaw);
            setPos(nextPosition);
        } else interpolation = 3;
    }

    private void animateMotion() {
        previousTreadAngle = treadAngle;
        if (interpolation <= 0) return;
        var from = position();
        setYRot(Mth.rotLerp(1f / interpolation, getYRot(), nextYaw));
        setPos(from.lerp(nextPosition, 1d / interpolation--));
        float distance = (float) position().subtract(from).dot(Vec3.directionFromRotation(0, getYRot()));
        treadAngle += distance * 6;
        if (Math.abs(treadAngle) > Mth.TWO_PI) {
            float wrap = Math.copySign(Mth.TWO_PI, treadAngle);
            previousTreadAngle -= wrap;
            treadAngle -= wrap;
        }
    }

    public float treadAngle(float partialTick) { return Mth.lerp(partialTick, previousTreadAngle, treadAngle); }

    @Override public boolean isPickable() { return !isRemoved(); }
    @Override public boolean canBeCollidedWith() { return !isRemoved(); }
    @Override public boolean canCollideWith(Entity other) {
        return other.canBeCollidedWith() && !isPassengerOfSameVehicle(other);
    }
    @Override public boolean canRiderInteract() { return true; }
    @Override protected boolean canAddPassenger(Entity passenger) { return passenger instanceof Player && !isVehicle(); }

    @Override protected void positionRider(Entity passenger, MoveFunction move) {
        if (!hasPassenger(passenger)) return;
        var position = position().add(new Vec3(0, .56, .35).yRot(-getYRot() * Mth.DEG_TO_RAD));
        move.accept(passenger, position.x, position.y, position.z);
        passenger.resetFallDistance();
    }

    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || isVehicle()) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (player.isShiftKeyDown() && player.getItemInHand(hand).isEmpty() && Math.abs(speed) < .05
                && player.mayBuild() && level().mayInteract(player, blockPosition())) {
            var kit = getPickResult();
            if (!player.addItem(kit)) player.drop(kit, false);
            discard();
            return InteractionResult.CONSUME;
        }
        return player.startRiding(this) ? InteractionResult.CONSUME : InteractionResult.PASS;
    }

    @Override public ItemStack getPickResult() {
        var stack = new ItemStack(ArmoredVehicles.KIT.get());
        if (integrity() < MAX_INTEGRITY) stack.getOrCreateTag().putFloat("HullIntegrity", integrity());
        return stack;
    }

    float integrity() { return entityData.get(INTEGRITY); }

    void setIntegrity(float integrity) {
        entityData.set(INTEGRITY, Float.isFinite(integrity) ? Mth.clamp(integrity, 1, MAX_INTEGRITY) : MAX_INTEGRITY);
    }

    @Override public boolean hurt(DamageSource source, float damage) {
        if (isInvulnerableTo(source) || isRemoved() || !(damage > 0) || hasPassenger(source.getEntity())) return false;
        if (level().isClientSide) return true;
        if (source.getEntity() instanceof Player player && player.getAbilities().instabuild) discard();
        else if (damage >= integrity()) {
            if (level().getGameRules().getBoolean(GameRules.RULE_DOENTITYDROPS))
                spawnAtLocation(new ItemStack(ArmoredVehicles.TRACK.get()));
            discard();
        } else setIntegrity(integrity() - damage);
        return true;
    }

    @Override protected void addAdditionalSaveData(CompoundTag data) { data.putFloat("HullIntegrity", integrity()); }

    @Override protected void readAdditionalSaveData(CompoundTag data) {
        if (data.contains("HullIntegrity")) setIntegrity(data.getFloat("HullIntegrity"));
        reapplyPosition();
    }
}
