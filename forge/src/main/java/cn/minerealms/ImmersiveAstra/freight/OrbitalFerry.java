package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.core.celestial.TransitPlan;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** The flight ledger owns this transient vehicle and releases riders at a safe exit. */
public final class OrbitalFerry extends Entity {
    private static final EntityDataAccessor<Integer> CLOCK = SynchedEntityData.defineId(OrbitalFerry.class, EntityDataSerializers.INT);
    Vec3 port, targetPort;
    boolean arriving;
    private static final EntityDataAccessor<Integer> DURATION = SynchedEntityData.defineId(OrbitalFerry.class, EntityDataSerializers.INT);
    private String originBody, destinationBody;

    private static final EntityDataAccessor<Integer> ENGINE = SynchedEntityData.defineId(OrbitalFerry.class, EntityDataSerializers.INT);
    public int engine(){return entityData.get(ENGINE);}
    void engine(int grade){entityData.set(ENGINE,grade);}
    void route(String origin, String destination, int engine) {
        engine(engine);
        originBody=origin;
        destinationBody=destination;
        entityData.set(DURATION,TransitPlan.duration(origin,destination,engine));
    }
    public int duration() { return entityData.get(DURATION); }
    public String skyBody() { return arriving ? destinationBody : originBody; }
    public cn.minerealms.ImmersiveAstra.core.celestial.CelestialView sky() {
        if (freighter() || originBody==null) return null;
        double t=FerryFlight.progress(elapsed(),duration());
        return cn.minerealms.ImmersiveAstra.platform.forge.CelestialService.passengerView(
                skyBody(),arriving?originBody:destinationBody,arriving?1-t:t);
    }
    private boolean releasing;
    private UUID pilot;
    private Vec3 next;
    private int steps;
    public OrbitalFerry(Level level) { this(cn.minerealms.ImmersiveAstra.rocket.RocketRegistry.ORBITAL_FERRY.get(), level); }
    public OrbitalFerry(EntityType<? extends OrbitalFerry> type, Level level) {
        super(type,level);
        setNoGravity(true);
        setInvulnerable(true);
    }
    public void freighter(boolean cargo) { entityData.set(CLOCK,cargo?-1:0); }
    public boolean freighter() { return entityData.get(CLOCK)<0; }
    public int elapsed() { return entityData.get(CLOCK); }
    void leg(UUID pilot,int elapsed) { this.pilot=pilot;entityData.set(CLOCK,elapsed); }
    @Override public boolean canAddPassenger(Entity e) {
        return !freighter() && !isRemoved() && e.getUUID().equals(pilot) && getPassengers().isEmpty();
    }
    boolean protectsRider(Entity rider) {
        return !releasing && !isRemoved() && rider.isAlive() && !rider.isSpectator() && rider.isShiftKeyDown()
                && rider.getUUID().equals(pilot);
    }
    void releasePassengers() {
        releasing = true;
        try {
            ejectPassengers();
        } finally {
            releasing = false;
        }
    }
    @Override protected void positionRider(Entity e,MoveFunction move) {
        if(!hasPassenger(e))return;
        move.accept(e,getX(),getY()+.36,getZ());
        e.fallDistance=0;
    }
    @Override public void tick() {
        super.tick();
        if(level().isClientSide && steps>0) setPos(position().lerp(next,1d/steps--));
        setDeltaMovement(Vec3.ZERO);
    }
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int count,boolean teleport) {
        next = new Vec3(x, y, z);
        setYRot(yaw);
        setXRot(pitch);
        if (distanceToSqr(next) > (freighter()?64:256*256)) {
            setPos(next);
            setOldPosAndRot();
            steps = 0;
        } else {
            steps = 2;
        }
    }
    @Override public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(8); }
    @Override public boolean shouldBeSaved() { return false; }
    @Override protected void readAdditionalSaveData(CompoundTag t) {}
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
    @Override protected void defineSynchedData() { entityData.define(CLOCK,0); entityData.define(DURATION,FerryFlight.DURATION); entityData.define(ENGINE,0); }
    @Override public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getAddEntityPacket() {
        return net.minecraftforge.network.NetworkHooks.getEntitySpawningPacket(this);
    }
}
