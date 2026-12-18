package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

public final class ArmoredVehicle extends Entity {
    static final float MAX_INTEGRITY = 300;
    private static final float LEGACY_INTEGRITY = 80;
    static final int MAX_ELEVATION = 35, MAX_DEPRESSION = 12;
    static final int RELOAD_TICKS = 8;
    private static final float DRIVE_SPEED = .34f;
    static final double GUN_HEIGHT = 2.125;
    static final double BARREL_LENGTH = 2.125;
    static final double TURRET_LIFT = .5;
    static final double HALF_WIDTH = 1;
    static final double HALF_LENGTH = 1.5;
    static final double HEIGHT = 2;
    private static final double RAM_SPEED = .11;
    private static final double SPRING_LAUNCH_SPEED = .60;
    private static final double SEAT_HEIGHT = GUN_HEIGHT - 1.62;
    private static final float NORMAL_STEP = .55f;
    private static final float CLIMB_STEP = 1.05f;
    private static final EntityDataAccessor<Float> INTEGRITY =
            SynchedEntityData.defineId(ArmoredVehicle.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> CLIMBING =
            SynchedEntityData.defineId(ArmoredVehicle.class, EntityDataSerializers.BOOLEAN);

    final Map<UUID, Long> recentImpacts = new HashMap<>();
    final Map<BlockPos, Long> deniedBlocks = new HashMap<>();
    private static final EntityDataAccessor<Long> READY_AT =
            SynchedEntityData.defineId(ArmoredVehicle.class, EntityDataSerializers.LONG);
    private int firingUntil = -1;
    private int nextAmmoHint;
    private float clientTravel;
    private float speed;
    private float turnSpeed;
    private ServerPlayer jumpDriver;
    private boolean jumpPressed;
    private boolean jumpRequested;
    private int lastClimbToggle = -1;
    private Vec3 nextPosition = Vec3.ZERO;
    private float nextYaw;
    private int interpolation;
    private final float[] treadAngles = new float[2];
    private final float[] previousTreadAngles = new float[2];

    public ArmoredVehicle(EntityType<? extends ArmoredVehicle> type, Level level) {
        super(type, level);
        blocksBuilding = true;
        setMaxUpStep(NORMAL_STEP);
    }

    @Override protected void defineSynchedData() {
        entityData.define(INTEGRITY, MAX_INTEGRITY);
        entityData.define(CLIMBING, false);
        entityData.define(READY_AT, 0L);
    }

    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }

    @Override protected AABB makeBoundingBox() {
        return hullAt(position(), getYRot(), clearanceFor(getFirstPassenger()));
    }

    private static double clearanceFor(Entity passenger) {
        // The roof gun retracts into the cabin when parked. Check its deployed height before boarding.
        return passenger == null ? HEIGHT : Math.max(HEIGHT + TURRET_LIFT, SEAT_HEIGHT + passenger.getBbHeight());
    }

    private static AABB hullAt(Vec3 center, float yaw, double height) {
        double heading = yaw * Mth.DEG_TO_RAD;
        double width = HALF_WIDTH * Math.abs(Math.cos(heading)) + HALF_LENGTH * Math.abs(Math.sin(heading));
        double length = HALF_WIDTH * Math.abs(Math.sin(heading)) + HALF_LENGTH * Math.abs(Math.cos(heading));
        return new AABB(center.x - width, center.y, center.z - length,
                center.x + width, center.y + height, center.z + length);
    }

    private boolean clearsBlocks(AABB box) {
        return level().getWorldBorder().isWithinBounds(box)
                && !level().getBlockCollisions(this, box.deflate(1.0e-5)).iterator().hasNext();
    }

    public boolean springTank() { return getType() == ArmoredVehicles.SPRING_TANK.get(); }

    void toggleClimbing(ServerPlayer driver) {
        if (!isDriver(driver) || lastClimbToggle == tickCount) return;
        lastClimbToggle = tickCount;
        setClimbing(!climbing());
        driver.displayClientMessage(Component.translatable(climbing()
                ? "vehicle.immersiveastra.climb_on" : "vehicle.immersiveastra.climb_off"), true);
    }

    public void setJumpInput(ServerPlayer driver, boolean pressed) {
        if (!springTank() || !isDriver(driver)) return;
        if (jumpDriver != driver) {
            jumpDriver = driver;
            jumpPressed = jumpRequested = false;
        }
        if (pressed && !jumpPressed) jumpRequested = true;
        jumpPressed = pressed;
    }

    private boolean isDriver(ServerPlayer player) {
        return getFirstPassenger() == player && player.isAlive() && !player.isSpectator();
    }

    long readyAt() { return entityData.get(READY_AT); }
    float clientTravel() { return clientTravel; }

    void controls(ServerPlayer player, int flags) {
        if (isDriver(player)) firingUntil = (flags & Aircraft.FIRE) != 0 ? tickCount + 10 : -1;
    }

    @Override protected void removePassenger(Entity rider) {
        firingUntil = -1;
        nextAmmoHint = 0;
        super.removePassenger(rider);
    }

    static boolean inArc(float pitch) {
        return pitch >= -MAX_ELEVATION && pitch <= MAX_DEPRESSION;
    }

    private void fireTurret(ServerLevel level, ServerPlayer driver) {
        if (tickCount > firingUntil || level.getGameTime() < readyAt() || !inArc(driver.getXRot())) return;
        if (!MountedGun.consumeRound(driver, false)) {
            if (tickCount >= nextAmmoHint) {
                driver.displayClientMessage(Component.translatable("gun.immersiveastra.empty",
                        ArmoredVehicles.FIELD_ROUND.get().getDescription()), true);
                nextAmmoHint = tickCount + 20;
            }
            return;
        }
        entityData.set(READY_AT, level.getGameTime() + RELOAD_TICKS);
        AirWeapons.shoot(level, this, driver, driver.getLookAngle(), AirWeapons.FIELD_RANGE, AirWeapons.FIELD_DAMAGE);
        level.gameEvent(GameEvent.PROJECTILE_SHOOT, driver.position(), GameEvent.Context.of(driver));
    }

    public boolean climbing() { return entityData.get(CLIMBING); }

    void setClimbing(boolean enabled) {
        entityData.set(CLIMBING, enabled);
        setMaxUpStep(enabled ? CLIMB_STEP : NORMAL_STEP);
    }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide) {
            animateMotion();
            return;
        }
        if (!(level() instanceof ServerLevel server)) return;
        var driver = getFirstPassenger() instanceof ServerPlayer player && player.isAlive() && !player.isSpectator() ? player : null;
        if (driver == null) {
            jumpDriver = null;
            jumpPressed = jumpRequested = false;
        } else {
            fireTurret(server, driver);
        }
        setBoundingBox(makeBoundingBox());
        float throttle = driver == null ? 0 : Mth.clamp(driver.zza, -1, 1);
        if (!springTank() && getFirstPassenger() instanceof net.minecraft.world.entity.Mob crew && RebelCrew.operator(crew)) {
            if (server.getGameTime() >= readyAt() && tickCount % 4 == 0 && RebelCrew.fire(server, this, crew))
                entityData.set(READY_AT, server.getGameTime() + RELOAD_TICKS);
            throttle = RebelCrew.patrol(this);
        }
        float desiredSpeed = throttle >= 0 ? throttle * (climbing() ? .18f : DRIVE_SPEED)
                : throttle * (climbing() ? .12f : .20f);
        if (isInWaterOrBubble()) desiredSpeed *= .68f;
        else if (isInLava()) desiredSpeed *= .35f;
        boolean reversing = speed * throttle < 0;
        // Brake through neutral before reversing. Do not ram while coasting.
        speed = Mth.approach(speed, reversing ? 0 : desiredSpeed,
                reversing ? .10f : throttle == 0 ? .085f : .038f);
        steer(driver == null ? 0 : driver.xxa, throttle);

        Vec3 travel = Vec3.directionFromRotation(0, getYRot()).scale(speed);
        var origin = position();
        var startBox = getBoundingBox();
        boolean ramming = driver != null && !isInWater() && !isInLava()
                && Math.abs(throttle) > .1 && Math.abs(speed) >= RAM_SPEED && Math.signum(throttle) == Math.signum(speed);
        if (ramming && !climbing()) VehicleImpact.breakAhead(this, server, driver, travel);
        boolean jump = jumpRequested && driver != null && jumpDriver == driver && onGround()
                && !isNoGravity() && !isInWaterOrBubble() && !isInLava();
        jumpRequested = false;
        double fall = jump ? SPRING_LAUNCH_SPEED
                : isNoGravity() ? getDeltaMovement().y : Math.max(-.75, getDeltaMovement().y - .08);
        if (isInWaterOrBubble()) {
            double depth = getFluidHeight(net.minecraft.tags.FluidTags.WATER);
            fall = Mth.clamp((depth - .38) * .55 + getDeltaMovement().y * .28, -.12, .36);
            resetFallDistance();
        }
        move(MoverType.SELF, new Vec3(travel.x, fall, travel.z));
        var moved = position().subtract(origin);
        if (ramming && moved.horizontalDistance() >= RAM_SPEED)
            VehicleImpact.crush(this, server, driver, startBox, origin, moved);
        if (horizontalCollision) {
            // Retain enough traction to ram a breakable block, without storing full speed against a wall.
            speed = climbing() || throttle == 0 ? 0 : Math.copySign(Math.min(Math.abs(speed), .13f), speed);
        }
        setDeltaMovement(new Vec3(moved.x, verticalCollision ? 0 : fall, moved.z));
    }

    private void steer(float input, float throttle) {
        // At rest A/D pivot the tracks. Under reverse power, steer the rear toward the key.
        float fraction = Mth.clamp(Math.abs(speed) / DRIVE_SPEED, 0, 1);
        float limit = Mth.lerp(fraction, climbing() ? 4.5f : 5.5f, 3.2f);
        float desired = Mth.clamp(input, -1, 1) * limit;
        if (throttle < 0) desired = -desired;
        if (speed * throttle < 0) desired = 0;
        if (desired * turnSpeed < 0) turnSpeed = 0;
        turnSpeed = Mth.approach(turnSpeed, desired, desired == 0 ? 3.6f : 1.45f);
        if (Math.abs(turnSpeed) < .03f) return;
        float yaw = Mth.wrapDegrees(getYRot() - turnSpeed);
        var turningBox = hullAt(position(), yaw, getBoundingBox().getYsize());
        if (!clearsBlocks(turningBox)) {
            turnSpeed = 0;
            return;
        }
        setYRot(yaw);
        setBoundingBox(turningBox);
    }

    @Override public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps, boolean teleport) {
        nextPosition = new Vec3(x, y, z);
        nextYaw = yaw;
        if (teleport || position().distanceToSqr(nextPosition) > 25) {
            interpolation = 0;
            setYRot(yaw);
            setPos(nextPosition);
            setOldPosAndRot();
        } else interpolation = 2;
    }

    private void animateMotion() {
        System.arraycopy(treadAngles, 0, previousTreadAngles, 0, treadAngles.length);
        clientTravel = 0;
        if (interpolation <= 0) return;
        Vec3 from = position();
        float fromYaw = getYRot();
        double height = clearanceFor(getFirstPassenger());
        float yaw = Mth.rotLerp(1f / interpolation, fromYaw, nextYaw);
        Vec3 next = from.lerp(nextPosition, 1d / interpolation--);
        boolean upStep = (!springTank() || onGround()) && nextPosition.y - from.y > .45
                && nextPosition.subtract(from).horizontalDistance() < 1;
        if (upStep) next = new Vec3(next.x, nextPosition.y, next.z);

        if (!clearsBlocks(hullAt(next, yaw, height))) {
            // An interpolated pose can clip an obstacle although the authoritative end pose cleared it.
            setYRot(nextYaw);
            setPos(nextPosition);
            setOldPosAndRot();
            interpolation = 0;
        } else {
            setYRot(yaw);
            setPos(next);
            if (upStep) yo = yOld = getY();
        }

        float distance = (float) position().subtract(from).dot(Vec3.directionFromRotation(0, getYRot()));
        clientTravel = distance;
        float turn = Mth.wrapDegrees(getYRot() - fromYaw);
        // Preserve the driver's relative viewing angle instead of leaving the camera
        // behind on a turn. Never force the turret back to the center of the hull.
        if (getFirstPassenger() instanceof Player player && player.isLocalPlayer()) {
            player.setYRot(player.getYRot() + turn);
            player.setYHeadRot(player.getYHeadRot() + turn);
        }
        float pivot = turn * Mth.DEG_TO_RAD * (float) HALF_WIDTH;
        for (int side = 0; side < treadAngles.length; side++) {
            treadAngles[side] += (distance + (side == 0 ? pivot : -pivot)) * 6;
            if (Math.abs(treadAngles[side]) > Mth.TWO_PI) {
                float wrap = Math.copySign(Mth.TWO_PI, treadAngles[side]);
                previousTreadAngles[side] -= wrap;
                treadAngles[side] -= wrap;
            }
        }
    }

    public float treadAngle(int side, float partialTick) {
        return Mth.lerp(partialTick, previousTreadAngles[side], treadAngles[side]);
    }

    @Override public boolean isPickable() { return !isRemoved(); }
    @Override public boolean canBeCollidedWith() { return !isRemoved(); }
    @Override public boolean canCollideWith(Entity other) {
        return other.canBeCollidedWith() && !isPassengerOfSameVehicle(other);
    }
    @Override public boolean canRiderInteract() { return true; }
    @Override protected boolean canAddPassenger(Entity passenger) {
        return (passenger instanceof Player || !springTank() && RebelCrew.operator(passenger)) && !isVehicle() && (level().isClientSide
                || clearsBlocks(hullAt(position(), getYRot(), clearanceFor(passenger))));
    }

    @Override public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        AABB hull = hullAt(position(), getYRot(), HEIGHT);
        double clearance = passenger.getBbWidth() / 2 + .15;
        double x = hull.getXsize() / 2 + clearance;
        double z = hull.getZsize() / 2 + clearance;
        for (Vec3 side : new Vec3[]{new Vec3(x, 0, 0), new Vec3(-x, 0, 0), new Vec3(0, 0, z), new Vec3(0, 0, -z)}) {
            BlockPos spot = BlockPos.containing(position().add(side));
            for (int dy : new int[]{0, 1, -1}) {
                BlockPos cell = spot.above(dy);
                if (!level().hasChunkAt(cell) || !level().getWorldBorder().isWithinBounds(cell)) continue;
                var feet = DismountHelper.findSafeDismountLocation(passenger.getType(), level(), cell, true);
                if (feet != null && !passenger.getBoundingBox().move(feet.subtract(passenger.position())).intersects(hull)) {
                    return feet;
                }
            }
        }
        return super.getDismountLocationForPassenger(passenger);
    }

    @Override protected void positionRider(Entity passenger, MoveFunction move) {
        if (!hasPassenger(passenger)) return;
        move.accept(passenger, getX(), getY() + SEAT_HEIGHT, getZ());
        passenger.resetFallDistance();
    }

    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || isVehicle()) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        float repaired=VehicleMaintenance.repair(this,player,integrity(),MAX_INTEGRITY,onGround() && Math.abs(speed)<.05);
        if(repaired>=0){
            if(repaired>0)setIntegrity(repaired);
            return InteractionResult.CONSUME;
        }
        if (player.isShiftKeyDown() && player.getItemInHand(hand).isEmpty() && Math.abs(speed) < .05
                && player.mayBuild() && level().mayInteract(player, blockPosition())) {
            VehicleRecovery.recover(this, player);
            return InteractionResult.CONSUME;
        }
        if (!player.startRiding(this)) return InteractionResult.PASS;
        player.stopUsingItem();
        VehicleRecovery.claim(this, player);
        return InteractionResult.CONSUME;
    }

    @Override public ItemStack getPickResult() {
        var stack = new ItemStack(springTank() ? ArmoredVehicles.SPRING_KIT.get() : ArmoredVehicles.KIT.get());
        if (integrity() < MAX_INTEGRITY || climbing() || readyAt() > level().getGameTime())
            addAdditionalSaveData(stack.getOrCreateTag());
        return stack;
    }

    float integrity() { return entityData.get(INTEGRITY); }

    void setIntegrity(float integrity) {
        entityData.set(INTEGRITY, Float.isFinite(integrity) ? Mth.clamp(integrity, Float.MIN_NORMAL, MAX_INTEGRITY) : MAX_INTEGRITY);
    }

    @Override public boolean hurt(DamageSource source, float damage) {
        if (isInvulnerableTo(source) || isRemoved() || !Float.isFinite(damage) || damage <= 0
                || source.getEntity() != null && hasPassenger(source.getEntity())) return false;
        if (level().isClientSide) return true;
        damage = ImpactBomb.damage(source, damage);
        if (damage >= integrity()) {
            if (level().getGameRules().getBoolean(GameRules.RULE_DOENTITYDROPS))
                spawnAtLocation(new ItemStack(ArmoredVehicles.TRACK.get()));
            discard();
        } else setIntegrity(integrity() - damage);
        return true;
    }

    @Override protected void addAdditionalSaveData(CompoundTag data) {
        data.putFloat("HullIntegrity", integrity());
        data.putFloat("HullMaxIntegrity", MAX_INTEGRITY);
        if (readyAt() > level().getGameTime()) data.putLong("WeaponReady", readyAt());
        data.putBoolean("ClimbMode", climbing());
    }

    @Override protected void readAdditionalSaveData(CompoundTag data) {
        if (data.contains("HullIntegrity")) {
            float previousMax = data.contains("HullMaxIntegrity") ? data.getFloat("HullMaxIntegrity") : LEGACY_INTEGRITY;
            float saved = data.getFloat("HullIntegrity");
            setIntegrity(previousMax > 0 && previousMax != MAX_INTEGRITY ? saved * MAX_INTEGRITY / previousMax : saved);
        }
        entityData.set(READY_AT, Math.min(level().getGameTime() + RELOAD_TICKS, data.getLong("WeaponReady")));
        setClimbing(data.getBoolean("ClimbMode"));
        reapplyPosition();
    }
}
