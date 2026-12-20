package cn.minerealms.ImmersiveAstra.frontier.vehicle;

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
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

import javax.annotation.Nullable;
import java.util.UUID;

/** Server-authoritative, single-seat VTOL. The two variants have different flight and weapon envelopes. */
public final class Aircraft extends Entity {
    static final int ASCEND = 1, DESCEND = 2, FIRE = 4, ROLL_LEFT = 8, ROLL_RIGHT = 16;
    static final int MAX_ALTITUDE = 1000;
    static final int FIGHTER_ELEVATION = 30;
    private static final double SAFE_SPEED = .30;
    private static final double CRUISE_IMPACT = .30;
    private static final double DROP_PER_BLOCK = .015;
    private static final EntityDataAccessor<Long> ROLL = SynchedEntityData.defineId(Aircraft.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> READY_AT = SynchedEntityData.defineId(Aircraft.class, EntityDataSerializers.LONG);
    private static final int ROLL_TICKS = 24;
    private double diveDistance;
    private int nextWaterDamage;
    private float bank, previousBank;
    private float hull;
    private int input, inputUntil, driverId;
    private boolean patrol;
    private UUID aggressor;
    private int alertUntil;
    private Vec3 next = Vec3.ZERO;
    private int lerpTicks;
    private float nextYaw, nextPitch;

    public Aircraft(EntityType<? extends Aircraft> type, Level level) {
        super(type, level);
        blocksBuilding = true;
        setNoGravity(true);
        hull = maxHull();
    }

    @Override protected void defineSynchedData() {
        entityData.define(ROLL, 0L);
        entityData.define(READY_AT, 0L);
    }

    long readyAt() { return entityData.get(READY_AT); }
    int reloadTicks() { return bomber() ? AirWeapons.BOMB_TICKS : AirWeapons.SHOT_TICKS; }

    float roll(float partial) {
        float lean = Mth.lerp(partial, previousBank, bank);
        long start = entityData.get(ROLL);
        if (start == 0) return lean;
        float elapsed = (level().getGameTime() + 1 - Math.abs(start)) + partial;
        if (elapsed < 0 || elapsed >= ROLL_TICKS) return lean;
        float t = elapsed / ROLL_TICKS;
        return lean + Math.signum(start) * 360f * t * t * (3 - 2 * t);
    }
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }
    boolean bomber() { return getType() == ArmoredVehicles.BOMBER.get(); }
    static int maxHull(boolean bomber) { return bomber ? 320 : 200; }
    private float maxHull() { return maxHull(bomber()); }
    boolean patrol() { return patrol; }
    void beginPatrol() { patrol = true; }
    @Override public boolean shouldBeSaved() { return !patrol && super.shouldBeSaved(); }
    @Override public boolean isPickable() { return !isRemoved(); }
    @Override public boolean shouldRenderAtSqrDistance(double distance) {
        return distance <= AirWeapons.AA_RANGE * AirWeapons.AA_RANGE || super.shouldRenderAtSqrDistance(distance);
    }
    @Override public boolean canBeCollidedWith() { return !isRemoved(); }
    @Override public boolean canCollideWith(Entity other) {
        return !isPassengerOfSameVehicle(other) && other.canBeCollidedWith();
    }

    @Override protected boolean canAddPassenger(Entity passenger) {
        return !isVehicle() && (passenger instanceof Player || passenger instanceof StarPilot);
    }

    @Override protected void positionRider(Entity passenger, MoveFunction move) {
        if (!hasPassenger(passenger)) return;
        Vec3 seat = position().add(Vec3.directionFromRotation(0, getYRot()).scale(bomber() ? .39 : .22));
        move.accept(passenger, seat.x, seat.y + .04, seat.z);
        passenger.resetFallDistance();
    }

    @Override protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        input = inputUntil = driverId = 0;
        aggressor = null;
        patrol = false;
    }

    @Override public Vec3 getDismountLocationForPassenger(LivingEntity rider) {
        int radius = Mth.ceil(getBbWidth() / 2 + .4);
        for (var dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            var pos = blockPosition().relative(dir, radius);
            if (!level().hasChunkAt(pos) || !level().getWorldBorder().isWithinBounds(pos)) continue;
            var dismount = DismountHelper.findSafeDismountLocation(rider.getType(), level(), pos, true);
            if (dismount != null && !getBoundingBox().intersects(rider.getBoundingBox().move(dismount.subtract(rider.position()))))
                return dismount;
        }
        return super.getDismountLocationForPassenger(rider);
    }

    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || isVehicle()) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        float repaired=VehicleMaintenance.repair(this,player,hull,maxHull(),onGround() && getDeltaMovement().horizontalDistanceSqr()<.0025);
        if(repaired>=0){
            if(repaired>0)hull=repaired;
            return InteractionResult.CONSUME;
        }
        if (player.isShiftKeyDown() && player.getMainHandItem().isEmpty() && onGround()
                && player.mayBuild() && level().mayInteract(player, blockPosition())) {
            VehicleRecovery.recover(this, player);
            return InteractionResult.CONSUME;
        }
        if (!player.startRiding(this)) return InteractionResult.PASS;
        player.stopUsingItem();
        VehicleRecovery.claim(this, player);
        player.displayClientMessage(Component.translatable("aircraft.immersiveastra.controls",
                Component.keybind("key.jump"), Component.keybind("key.sprint"), Component.keybind("key.attack")), true);
        return InteractionResult.CONSUME;
    }

    @Override public ItemStack getPickResult() {
        var kit = new ItemStack((bomber() ? ArmoredVehicles.BOMBER_KIT : ArmoredVehicles.FIGHTER_KIT).get());
        if (hull < maxHull() || readyAt() > level().getGameTime()) addAdditionalSaveData(kit.getOrCreateTag());
        return kit;
    }

    void controls(ServerPlayer driver, int flags) {
        if (getFirstPassenger() != driver || driver.isSpectator() || !driver.isAlive()) return;
        driverId = driver.getId();
        int requested = flags & (ROLL_LEFT | ROLL_RIGHT);
        long now = level().getGameTime() + 1;
        long last = Math.abs(entityData.get(ROLL));
        if ((requested == ROLL_LEFT || requested == ROLL_RIGHT) && (input & requested) == 0
                && (last == 0 || now - last >= ROLL_TICKS) && !onGround()
                && level().noCollision(this, getBoundingBox().move(0, -1, 0))) {
            entityData.set(ROLL, requested == ROLL_LEFT ? -now : now);
        }
        input = flags & 31;
        inputUntil = tickCount + 10;
    }

    private double cruiseSpeed() { return bomber() ? .64 : .92; }

    boolean inArc(float pitch) { return bomber() || pitch >= -FIGHTER_ELEVATION; }

    private Vec3 fly(ServerPlayer driver) {
        if (driver.getId() != driverId || tickCount > inputUntil) input = 0;
        float turn = Mth.wrapDegrees(driver.getYRot() - getYRot());
        float limit = bomber() ? 7 : 11;
        setYRot(getYRot() + Mth.clamp(turn * .32f, -limit, limit));
        float upper = bomber() ? -60 : -FIGHTER_ELEVATION;
        float pitch = Mth.clamp(driver.getXRot(), upper, 60);
        float noseUpRate = !bomber() && pitch < 0 ? 3 : 6;
        setXRot(Math.max(upper, getXRot() + Mth.clamp((pitch - getXRot()) * .26f, -noseUpRate, 6)));
        double vertical = ((input & ASCEND) != 0 ? 1 : 0) - ((input & DESCEND) != 0 ? 1 : 0);
        if ((input & FIRE) != 0) fire(driver, driver.getLookAngle());
        var forward = Vec3.directionFromRotation(getXRot(), getYRot());
        var left = Vec3.directionFromRotation(0, getYRot() - 90);
        var travel = forward.scale(Mth.clamp(driver.zza, -.45f, 1))
                .add(left.scale(Mth.clamp(driver.xxa, -1, 1) * .6)).add(0, vertical * .65, 0);
        return (travel.lengthSqr() > 1 ? travel.normalize() : travel).scale(cruiseSpeed());
    }

    boolean fire(LivingEntity driver, Vec3 direction) {
        if (!(level() instanceof ServerLevel level) || level.getGameTime() < readyAt()
                || driver != getFirstPassenger() || !driver.isAlive() || driver.isSpectator()) return false;
        if (driver instanceof ServerPlayer && !inArc(driver.getXRot())) return false;
        if (!AirWeapons.fire(level, this, driver, direction)) return false;
        entityData.set(READY_AT, level.getGameTime() + reloadTicks());
        return true;
    }

    void retaliate(@Nullable Entity attacker) {
        if (level().isClientSide || !(getFirstPassenger() instanceof StarPilot pilot)
                || !(attacker instanceof LivingEntity living) || !living.isAlive()
                || living.isSpectator() || living == pilot || living instanceof StarPilot) return;
        aggressor = living.getUUID();
        alertUntil = tickCount + 20 * 20;
    }

    @Nullable LivingEntity target(ServerLevel level) {
        if (aggressor != null && tickCount < alertUntil && level.getEntity(aggressor) instanceof LivingEntity target
                && target.isAlive() && !target.isSpectator() && distanceToSqr(target) < 96 * 96) return target;
        aggressor = null;
        return null;
    }

    private Vec3 autopilot(ServerLevel level, StarPilot pilot) {
        var enemy = target(level);
        if (enemy != null) {
            var separation = enemy.getEyePosition().subtract(pilot.getEyePosition());
            double distance = separation.horizontalDistance();
            float yaw = (float)Math.toDegrees(Math.atan2(-separation.x, separation.z));
            setYRot(Mth.approachDegrees(getYRot(), yaw, bomber() ? 5 : 9));
            setXRot(Mth.approach(getXRot(), bomber() ? 0 : 22, 3));
            boolean inArc = distance < 2 || Math.abs(Mth.wrapDegrees(getYRot() - yaw)) < 22;
            if (pilot.hasLineOfSight(enemy) && (bomber() ? distance < 3.5 && getY() - enemy.getY() >= 8
                    : inArc && separation.lengthSqr() < AirWeapons.RANGE * AirWeapons.RANGE)) {
                fire(pilot, separation.normalize());
            }
            double speed = bomber() ? (distance < 3 ? 0 : .56) : (distance < 17 ? 0 : .70);
            double lift = Mth.clamp((enemy.getY() + 16 - getY()) * .04, -.20, .32);
            return Vec3.directionFromRotation(0, getYRot()).scale(speed).add(0, lift, 0);
        }
        setXRot(Mth.approach(getXRot(), 0, 3));
        return Vec3.directionFromRotation(0, getYRot()).scale(bomber() ? .42 : .60);
    }

    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            previousBank = bank;
            float yawBefore = getYRot();
            if (lerpTicks > 0) {
                float fraction = 1f / lerpTicks--;
                setYRot(Mth.rotLerp(fraction, getYRot(), nextYaw));
                setXRot(Mth.lerp(fraction, getXRot(), nextPitch));
                setPos(position().lerp(next, fraction));
            }
            float turn = Mth.wrapDegrees(getYRot() - yawBefore);
            float desired = onGround() ? 0 : Mth.clamp(turn * 3.2f, -32, 32);
            bank = Mth.lerp(.23f, bank, desired);
            return;
        }
        var occupant = getFirstPassenger();
        if (patrol && !(occupant instanceof StarPilot)) patrol = false;
        Vec3 wanted;
        if (occupant instanceof ServerPlayer driver && driver.isAlive() && !driver.isSpectator()) {
            wanted = fly(driver);
        } else if (occupant instanceof StarPilot pilot && pilot.isAlive()) {
            if (patrol && tickCount > 20 * 24 && target(level) == null) {
                pilot.discard();
                discard();
                return;
            }
            wanted = autopilot(level, pilot);
        } else {
            input = 0;
            setXRot(Mth.approach(getXRot(), 0, 4));
            wanted = Vec3.ZERO;
        }
        var motion = getDeltaMovement().lerp(wanted, wanted.lengthSqr() < .001 ? .29 : .22);
        if (occupant == null) {
            // An unpiloted aircraft cannot hover. Keep its inertia and use vanilla falling drag.
            motion = new Vec3(motion.x, (getDeltaMovement().y - .08) * .98, motion.z);
        }
        if (horizontalCollision && occupant instanceof StarPilot) motion = new Vec3(0, .45, 0);
        if (isInWaterOrBubble()) {
            if (tickCount >= nextWaterDamage) {
                nextWaterDamage = tickCount + 20;
                hurt(level.damageSources().drown(), 10);
                if (occupant instanceof ServerPlayer pilot)
                    pilot.displayClientMessage(Component.translatable("aircraft.immersiveastra.flood", Math.max(0, Mth.ceil(hull))), true);
                if (isRemoved()) return;
            }
            double depth = getFluidHeight(net.minecraft.tags.FluidTags.WATER);
            motion = new Vec3(motion.x * .36, Math.max(motion.y, Mth.clamp(depth - .12, 0, .42)), motion.z * .36);
        }
        // Cap the aircraft's Y coordinate, preserving horizontal velocity and allowing immediate descent.
        // Above-limit imports descend gradually rather than teleporting through terrain.
        double maxRise = Math.max(-.75, MAX_ALTITUDE - getY());
        if (motion.y > maxRise) motion = motion.with(net.minecraft.core.Direction.Axis.Y, maxRise);
        var nextBox = getBoundingBox().move(motion);
        // The 3D overload rejects positions above build height, even over a loaded column.
        if (!level.getWorldBorder().isWithinBounds(nextBox) || !level.hasChunksAt(
                Mth.floor(nextBox.minX), Mth.floor(nextBox.minZ), Mth.floor(nextBox.maxX), Mth.floor(nextBox.maxZ))
                || patrol && !level.isPositionEntityTicking(BlockPos.containing(position().add(motion)))) {
            if (patrol) {
                occupant.discard();
                discard();
            } else setDeltaMovement(Vec3.ZERO);
            return;
        }
        setDeltaMovement(motion);
        var before = position();
        move(MoverType.SELF, motion);
        accountForImpact(level, motion, position().subtract(before));
        resetFallDistance();
    }

    private void accountForImpact(ServerLevel level, Vec3 requested, Vec3 moved) {
        // Accumulate only an uninterrupted dive. Braking to a hover cancels the fall.
        if (requested.y < -SAFE_SPEED && !isInWater()) diveDistance += Math.max(0, -moved.y);
        else diveDistance = 0;
        // Contact stops the entire velocity component normal to the surface, even
        // when the wall is reached at the end of the tick. Sliding speed is harmless.
        double x = horizontalCollision && !Mth.equal(requested.x, moved.x) ? requested.x : 0;
        double z = horizontalCollision && !Mth.equal(requested.z, moved.z) ? requested.z : 0;
        double up = verticalCollision && requested.y > 0 ? requested.y : 0;
        double speed = Math.sqrt(x * x + z * z + up * up);
        double loss = CRUISE_IMPACT * (speed - SAFE_SPEED) / (cruiseSpeed() - SAFE_SPEED);
        if (verticalCollision) {
            if (requested.y < 0) loss = Math.max(loss, DROP_PER_BLOCK * Math.ceil(diveDistance - 3));
            diveDistance = 0;
        }
        if (loss <= 0) return;
        double impact = Math.round(maxHull() * Math.min(1, loss));
        if (impact < 1) return;
        var driver = getFirstPassenger();
        hurt(level.damageSources().flyIntoWall(), (float)impact);
        playSound(net.minecraft.sounds.SoundEvents.ANVIL_LAND, .55f, 1.35f);
        if (driver instanceof ServerPlayer player)
            player.displayClientMessage(Component.translatable("aircraft.immersiveastra.crash",
                    Math.max(0, Mth.ceil(hull)), (int)maxHull()), true);
    }

    @Override public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps, boolean teleport) {
        next = new Vec3(x,y,z);
        nextYaw = yaw;
        nextPitch = pitch;
        lerpTicks = Mth.clamp(steps, 2, 3);
        if (position().distanceToSqr(next) > 25) {
            lerpTicks = 0;
            setYRot(yaw);
            setXRot(pitch);
            setPos(next);
            setOldPosAndRot();
        }
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        if (isRemoved() || isInvulnerableTo(source) || !Float.isFinite(amount) || amount <= 0
                || source.getEntity() != null && hasPassenger(source.getEntity())) return false;
        if (level().isClientSide) return true;
        retaliate(source.getEntity());
        hull -= ImpactBomb.damage(source, amount);
        if (hull <= 0) discard();
        return true;
    }

    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putFloat("Hull", hull);
        tag.putFloat("HullMax", maxHull());
        tag.putLong("WeaponReady", readyAt());
        if (diveDistance > 0) tag.putDouble("Dive", diveDistance);
    }

    void restoreHull(CompoundTag tag) {
        float saved = tag.getFloat("Hull");
        // Old deployed planes and recovered kits stored only the absolute 42/64-point hull.
        float previousMax = tag.contains("HullMax") ? tag.getFloat("HullMax") : (bomber() ? 64 : 42);
        if (Float.isFinite(saved) && saved > 0 && Float.isFinite(previousMax) && previousMax > 0)
            hull = Math.min(maxHull(), previousMax == maxHull() ? saved : saved / previousMax * maxHull());
        entityData.set(READY_AT, Math.max(0L, Math.min(tag.getLong("WeaponReady"), level().getGameTime() + reloadTicks())));
    }

    @Override protected void readAdditionalSaveData(CompoundTag data) {
        restoreHull(data);
        diveDistance = data.getDouble("Dive");
    }
}
