package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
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
    static final int ASCEND = 1, DESCEND = 2, FIRE = 4;
    private float hull;
    private int input, inputUntil, driverId;
    private long readyAt;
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

    @Override protected void defineSynchedData() {}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }
    boolean bomber() { return getType() == ArmoredVehicles.BOMBER.get(); }
    static int maxHull(boolean bomber) { return bomber ? 320 : 200; }
    private float maxHull() { return maxHull(bomber()); }
    boolean patrol() { return patrol; }
    void beginPatrol() { patrol = true; }
    @Override public boolean shouldBeSaved() { return !patrol && super.shouldBeSaved(); }
    @Override public boolean isPickable() { return !isRemoved(); }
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
        if (player.isShiftKeyDown() && player.getMainHandItem().isEmpty() && onGround()
                && player.mayBuild() && level().mayInteract(player, blockPosition())) {
            var kit = getPickResult();
            if (!player.addItem(kit)) player.drop(kit, false);
            discard();
            return InteractionResult.CONSUME;
        }
        if (!player.startRiding(this)) return InteractionResult.PASS;
        player.displayClientMessage(Component.translatable("aircraft.immersiveastra.controls",
                Component.keybind("key.jump"), Component.keybind("key.sprint"), Component.keybind("key.attack")), true);
        return InteractionResult.CONSUME;
    }

    @Override public ItemStack getPickResult() {
        var kit = new ItemStack((bomber() ? ArmoredVehicles.BOMBER_KIT : ArmoredVehicles.FIGHTER_KIT).get());
        if (hull < maxHull() || readyAt > level().getGameTime()) addAdditionalSaveData(kit.getOrCreateTag());
        return kit;
    }

    void controls(ServerPlayer driver, int flags) {
        if (getFirstPassenger() != driver || driver.isSpectator() || !driver.isAlive()) return;
        driverId = driver.getId();
        input = flags & 7;
        inputUntil = tickCount + 10;
    }

    private Vec3 fly(ServerPlayer driver) {
        if (driver.getId() != driverId || tickCount > inputUntil) input = 0;
        setYRot(Mth.approachDegrees(getYRot(), driver.getYRot(), bomber() ? 6 : 10));
        float pitch = Mth.clamp(driver.getXRot(), -60, 60);
        setXRot(Mth.approach(getXRot(), pitch, 5));
        double vertical = ((input & ASCEND) != 0 ? 1 : 0) - ((input & DESCEND) != 0 ? 1 : 0);
        if ((input & FIRE) != 0) fire(driver, driver.getLookAngle());
        var forward = Vec3.directionFromRotation(getXRot(), getYRot());
        var left = Vec3.directionFromRotation(0, getYRot() - 90);
        var travel = forward.scale(Mth.clamp(driver.zza, -.45f, 1))
                .add(left.scale(Mth.clamp(driver.xxa, -1, 1) * .6)).add(0, vertical * .65, 0);
        return (travel.lengthSqr() > 1 ? travel.normalize() : travel).scale(bomber() ? .64 : .92);
    }

    boolean fire(LivingEntity driver, Vec3 direction) {
        if (!(level() instanceof ServerLevel level) || level.getGameTime() < readyAt
                || driver != getFirstPassenger() || !driver.isAlive() || driver.isSpectator()) return false;
        if (!AirWeapons.fire(level, this, driver, direction)) return false;
        readyAt = level.getGameTime() + (bomber() ? 60 : 4);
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
            if (lerpTicks > 0) {
                float fraction = 1f / lerpTicks--;
                setYRot(Mth.rotLerp(fraction, getYRot(), nextYaw));
                setXRot(Mth.lerp(fraction, getXRot(), nextPitch));
                setPos(position().lerp(next, fraction));
            }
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
            wanted = new Vec3(0, -.18, 0);
        }
        var motion = getDeltaMovement().lerp(wanted, wanted.lengthSqr() < .001 ? .34 : .20);
        if (horizontalCollision && occupant instanceof StarPilot) motion = new Vec3(0, .45, 0);
        if (getY() + motion.y + getBbHeight() >= level.getMaxBuildHeight()) motion = motion.with(net.minecraft.core.Direction.Axis.Y, -.1);
        var nextBox = getBoundingBox().move(motion);
        if (!level.getWorldBorder().isWithinBounds(nextBox) || !level.hasChunksAt(
                BlockPos.containing(nextBox.minX, nextBox.minY, nextBox.minZ),
                BlockPos.containing(nextBox.maxX, nextBox.maxY, nextBox.maxZ))
                || patrol && !level.isPositionEntityTicking(BlockPos.containing(position().add(motion)))) {
            if (patrol) {
                occupant.discard();
                discard();
            } else setDeltaMovement(Vec3.ZERO);
            return;
        }
        setDeltaMovement(motion);
        move(MoverType.SELF, motion);
        resetFallDistance();
    }

    @Override public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps, boolean teleport) {
        next = new Vec3(x,y,z);
        nextYaw = yaw;
        nextPitch = pitch;
        lerpTicks = 2;
        if (teleport || position().distanceToSqr(next) > 25) {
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
        tag.putLong("WeaponReady", readyAt);
    }

    void restoreHull(CompoundTag tag) {
        float saved = tag.getFloat("Hull");
        // Old deployed planes and recovered kits stored only the absolute 42/64-point hull.
        float previousMax = tag.contains("HullMax") ? tag.getFloat("HullMax") : (bomber() ? 64 : 42);
        if (Float.isFinite(saved) && saved > 0 && Float.isFinite(previousMax) && previousMax > 0)
            hull = Math.min(maxHull(), previousMax == maxHull() ? saved : saved / previousMax * maxHull());
        readyAt = Math.max(0L, Math.min(tag.getLong("WeaponReady"), level().getGameTime() + 60));
    }

    @Override protected void readAdditionalSaveData(CompoundTag data) { restoreHull(data); }
}
