package cn.minerealms.ImmersiveAstra.elevator;

import cn.minerealms.ImmersiveAstra.dimension.FlightRoute;
import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import cn.minerealms.ImmersiveAstra.station.StationService;
import cn.minerealms.ImmersiveAstra.transition.FlightVehicle;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

import java.util.UUID;

/** A physical cabin and its passenger follow the same distance coordinate in both worlds. */
public final class ElevatorCabinEntity extends Entity implements FlightVehicle {
    public static final double LENGTH = 8192;
    private static final double CROSSING = 8128;
    private static final EntityDataAccessor<CompoundTag> ROUTE =
            SynchedEntityData.defineId(ElevatorCabinEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private boolean held;
    private Vec3 nextPosition;
    private int lerpTicks;

    public ElevatorCabinEntity(EntityType<? extends ElevatorCabinEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    @Override protected void defineSynchedData() { entityData.define(ROUTE, new CompoundTag()); }

    void configure(UUID route, int lane, boolean heavy, int facing, BlockPos ground, BlockPos orbit) {
        var data = new CompoundTag();
        data.putUUID("Route", route);
        data.putInt("Lane", lane);
        data.putBoolean("Heavy", heavy);
        data.putInt("Facing", facing);
        data.putLong("Ground", ground.asLong());
        data.putLong("Orbit", orbit.asLong());
        entityData.set(ROUTE, data);
        setYRot(heading());
    }

    UUID routeId() { return entityData.get(ROUTE).hasUUID("Route") ? entityData.get(ROUTE).getUUID("Route") : getUUID(); }
    public boolean heavy() { return entityData.get(ROUTE).getBoolean("Heavy"); }
    public int lane() { return entityData.get(ROUTE).getInt("Lane"); }
    public boolean moving() { return entityData.get(ROUTE).getBoolean("Moving"); }
    public boolean ground() { return level().dimension().equals(Level.OVERWORLD); }
    public BlockPos datum(boolean ground) { return BlockPos.of(entityData.get(ROUTE).getLong(ground ? "Ground" : "Orbit")); }

    public int turns(boolean onGround) {
        return onGround && !heavy() ? Math.floorMod(2 - entityData.get(ROUTE).getInt("Facing"), 4) : 0;
    }

    private Vec3 anchor(boolean onGround) {
        var datum = datum(onGround);
        var lane = ElevatorTrips.laneOffset(heavy(), lane());
        double hub = heavy() ? 0 : .5;
        return ElevatorTrips.rotateLane(lane, turns(onGround)).add(datum.getX() + hub,
                datum.getY() + (onGround ? heavy() ? 30 : 9 : heavy() ? -14 : -10), datum.getZ() + hub);
    }

    private float heading() {
        return 90 * (ElevatorTrips.podQuarterTurn(heavy(), ElevatorTrips.laneOffset(heavy(), lane())) + turns(ground()));
    }

    public double distanceUp(double physicalY) {
        return physicalY - anchor(ground()).y + (ground() ? 0 : LENGTH);
    }

    Vec3 positionAt(double distance) {
        return anchor(ground()).add(0, distance - (ground() ? 0 : LENGTH), 0);
    }

    public Vec3 handoffTranslation() {
        return anchor(!ground()).subtract(anchor(ground())).add(0, ground() ? -LENGTH : LENGTH, 0);
    }

    public float handoffRotation() {
        return 90 * (turns(!ground()) - turns(ground()));
    }

    public FlightRoute handoffRoute() {
        if (!(level() instanceof ServerLevel server) || !moving()) return null;
        var target = ground() ? StationService.host(server.getServer()) : Level.OVERWORLD;
        var from = PlanetRegistry.environment(level().dimension());
        var to = PlanetRegistry.environment(target);
        if (from == null || to == null) return null;
        double boundary = positionAt(CROSSING).y + 3;
        return new FlightRoute(level().dimension(), target, boundary, boundary + handoffTranslation().y,
                from, to, ground(), false);
    }

    void advance(double distance, boolean moving) {
        if (this.moving() != moving) {
            var data = entityData.get(ROUTE).copy();
            data.putBoolean("Moving", moving);
            entityData.set(ROUTE, data);
        }
        if (held) return;
        var next = positionAt(distance);
        setDeltaMovement(next.subtract(position()));
        setPos(next);
        setYRot(heading());
        for (Entity passenger : getPassengers()) positionRider(passenger);
    }

    boolean transferHeld() { return held; }
    @Override public boolean isPrimaryCraft() { return true; }
    @Override public boolean canCrossBoundary() { return moving(); }
    @Override public UUID flightId() { return getUUID(); }
    @Override public void setTransferHeld(boolean held) { this.held = held; }
    @Override public boolean isPickable() { return true; }
    @Override public boolean canRiderInteract() { return true; }
    @Override protected boolean canAddPassenger(Entity passenger) { return passenger instanceof Player && !isVehicle(); }
    @Override public boolean shouldRiderSit() { return false; }
    @Override public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(10, 6, 10); }
    @Override public boolean isInvulnerableTo(net.minecraft.world.damagesource.DamageSource source) { return true; }

    public Vec3 riderOffset(float yaw) {
        return new Vec3(0, heavy() ? 2.05 : .95, heavy() ? 3.4 : 1.4)
                .yRot((float) Math.toRadians(yaw));
    }

    @Override protected void positionRider(Entity passenger, MoveFunction move) {
        if (!hasPassenger(passenger)) return;
        Vec3 seat = riderOffset(getYRot());
        move.accept(passenger, getX() + seat.x, getY() + seat.y, getZ() + seat.z);
        passenger.fallDistance = 0;
    }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide && lerpTicks > 0 && nextPosition != null) {
            setPos(position().lerp(nextPosition, 1d / lerpTicks));
            lerpTicks--;
        }
    }

    @Override public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps, boolean teleport) {
        if (!level().isClientSide) return;
        nextPosition = new Vec3(x, y, z);
        lerpTicks = moving() ? 2 : 1;
        setYRot(yaw);
    }

    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || player.getVehicle() != this) return InteractionResult.PASS;
        if (player instanceof ServerPlayer serverPlayer) useControls(serverPlayer);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    public void useControls(ServerPlayer player) {
        if (player.getVehicle() == this) ElevatorTrips.get(player.server).operateVehicle(player, this);
    }

    @Override protected void readAdditionalSaveData(CompoundTag tag) { entityData.set(ROUTE, tag.getCompound("Elevator")); }
    @Override protected void addAdditionalSaveData(CompoundTag tag) { tag.put("Elevator", entityData.get(ROUTE).copy()); }
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }
}
