package cn.minerealms.ImmersiveAstra.elevator;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;
import java.util.HashSet;
import java.util.Set;

/** A physical cabin and its passenger follow the same distance coordinate in both worlds. */
public final class ElevatorCabinEntity extends Entity {
    public static final double LENGTH = 8192;
    static final double CROSSING = 8128;
    private static final EntityDataAccessor<CompoundTag> ROUTE =
            SynchedEntityData.defineId(ElevatorCabinEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private long updated;
    private Vec3 nextPosition;
    private int lerpTicks;
    private final Set<UUID> releasedBoardingKey = new HashSet<>();
    private boolean dismountAllowed;
    private final Set<UUID> dismountRequested = new HashSet<>();

    public ElevatorCabinEntity(EntityType<? extends ElevatorCabinEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) { builder.define(ROUTE, new CompoundTag()); }

    void configure(int lane, boolean heavy, boolean cargo, int facing, BlockPos ground, BlockPos orbit) {
        var data = new CompoundTag();
        data.putBoolean("Cargo", cargo);
        data.putInt("Lane", lane);
        data.putBoolean("Heavy", heavy);
        data.putInt("Facing", facing);
        data.putLong("Ground", ground.asLong());
        data.putLong("Orbit", orbit.asLong());
        entityData.set(ROUTE, data);
        setYRot(heading());
    }

    public boolean cargo() { return entityData.get(ROUTE).getBoolean("Cargo"); }
    public boolean heavy() { return entityData.get(ROUTE).getBoolean("Heavy"); }
    public int lane() { return entityData.get(ROUTE).getInt("Lane"); }
    public boolean moving() { return entityData.get(ROUTE).getBoolean("Moving"); }
    public boolean ground() { return level().dimension().equals(Level.OVERWORLD); }
    public BlockPos datum(boolean ground) { return BlockPos.of(entityData.get(ROUTE).getLong(ground ? "Ground" : "Orbit")); }

    public int capacity() { return cargo() ? 0 : heavy() ? 4 : 2; }
    public int countdown() { return entityData.get(ROUTE).getInt("Countdown"); }
    public int duration() { return entityData.get(ROUTE).getInt("Duration"); }

    public int seatIndex(UUID player) {
        var data = entityData.get(ROUTE);
        for (int i=0;i<capacity();i++) {
            String key = "Seat" + i;
            if (data.hasUUID(key) && player.equals(data.getUUID(key))) return i;
        }
        return -1;
    }

    void reserveRider(UUID player, int seat, boolean released) {
        var data = entityData.get(ROUTE).copy();
        data.putUUID("Seat" + seat,player);
        entityData.set(ROUTE,data);
        if (released) releasedBoardingKey.add(player);
    }

    void forgetRider(UUID player) {
        int seat = seatIndex(player);
        if (seat >= 0) {
            var data = entityData.get(ROUTE).copy();
            data.remove("Seat" + seat);
            entityData.set(ROUTE,data);
        }
        dismountRequested.remove(player);
        releasedBoardingKey.remove(player);
    }

    void schedule(int countdown, int duration) {
        if (countdown() == countdown && duration() == duration) return;
        var data = entityData.get(ROUTE).copy();
        data.putInt("Countdown",countdown);
        data.putInt("Duration",duration);
        entityData.set(ROUTE,data);
    }

    boolean accepts(ServerPlayer player) {
        return seatIndex(player.getUUID()) >= 0 && getPassengers().size() < capacity() && !hasPassenger(player);
    }
    boolean releasedBoardingKey(UUID player) { return releasedBoardingKey.contains(player); }
    boolean dismountRequested(UUID player) { return dismountRequested.contains(player); }

    void releaseRider(ServerPlayer player) {
        dismountAllowed = true;
        try {
            if (hasPassenger(player)) player.stopRiding();
        } finally {
            dismountAllowed = false;
        }
        forgetRider(player.getUUID());
    }

    void releaseRider() {
        dismountAllowed = true;
        try {
            ejectPassengers();
        } finally {
            dismountAllowed = false;
        }
    }

    boolean interceptDismount(ServerPlayer player) {
        if (dismountAllowed || !player.isAlive() || player.isRemoved()) return false;
        // Boarding itself uses sneak. A held key must be released before it can cancel a ride.
        if (releasedBoardingKey.contains(player.getUUID())) dismountRequested.add(player.getUUID());
        return true;
    }

    public int turns(boolean onGround) {
        return onGround && !heavy() ? Math.floorMod(2 - entityData.get(ROUTE).getInt("Facing"), 4) : 0;
    }

    private Vec3 anchor(boolean onGround) {
        var datum = datum(onGround);
        var lane = ElevatorRoutes.laneOffset(heavy(), lane());
        double hub = heavy() ? 0 : .5;
        return ElevatorRoutes.rotateLane(lane, turns(onGround)).add(datum.getX() + hub,
                datum.getY() + (onGround ? heavy() ? 30 : 9 : heavy() ? -14 : -10), datum.getZ() + hub);
    }

    private float heading() {
        return 90 * (ElevatorRoutes.podQuarterTurn(heavy(), ElevatorRoutes.laneOffset(heavy(), lane())) + turns(ground()));
    }

    public double distanceUp(double physicalY) {
        return physicalY - anchor(ground()).y + (ground() ? 0 : LENGTH);
    }

    Vec3 positionAt(double distance) {
        return positionAt(distance, ground());
    }

    Vec3 positionAt(double distance, boolean onGround) {
        return anchor(onGround).add(0, distance - (onGround ? 0 : LENGTH), 0);
    }

    void advance(double distance, boolean moving) {
        if (this.moving() != moving) {
            var data = entityData.get(ROUTE).copy();
            data.putBoolean("Moving", moving);
            entityData.set(ROUTE, data);
        }
        updated = level().getGameTime();
        var next = positionAt(distance);
        setDeltaMovement(Vec3.ZERO);
        setPos(next);
        setYRot(heading());
        for (Entity passenger : getPassengers()) {
            if (!passenger.isShiftKeyDown()) releasedBoardingKey.add(passenger.getUUID());
            positionRider(passenger);
        }
    }

    @Override protected boolean canAddPassenger(Entity passenger) {
        return passenger instanceof Player && seatIndex(passenger.getUUID()) >= 0 && getPassengers().size() < capacity();
    }
    @Override public boolean shouldRiderSit() { return false; }
    @Override public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(10, 6, 10); }
    @Override public boolean isInvulnerableTo(net.minecraft.world.damagesource.DamageSource source) { return true; }

    public Vec3 riderOffset(float yaw) {
        return riderOffset(0,yaw);
    }

    public Vec3 riderOffset(int seat, float yaw) {
        double x = (seat % 2 == 0 ? -1 : 1) * (heavy() ? .9 : .53);
        double z = heavy() ? (seat < 2 ? 3.25 : 1.75) : 1.4;
        return new Vec3(x,heavy() ? 2.05 : .95,z).yRot((float)Math.toRadians(yaw));
    }

    @Override protected void positionRider(Entity passenger, MoveFunction move) {
        if (!hasPassenger(passenger)) return;
        Vec3 seat = riderOffset(Math.max(0,seatIndex(passenger.getUUID())),getYRot());
        move.accept(passenger, getX() + seat.x, getY() + seat.y, getZ() + seat.z);
        passenger.fallDistance = 0;
    }

    @Override public void tick() {
        super.tick();
        if (!level().isClientSide && level().getGameTime() - updated > 5) discard();
        if (level().isClientSide && lerpTicks > 0 && nextPosition != null) {
            setPos(position().lerp(nextPosition, 1d / lerpTicks));
            lerpTicks--;
        }
    }

    @Override public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        if (!level().isClientSide) return;
        nextPosition = new Vec3(x, y, z);
        lerpTicks = moving() ? 2 : 1;
        setYRot(yaw);
    }

    // Cabins are short-lived views of trips. The route manifest, not the entity, owns freight.
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
}
