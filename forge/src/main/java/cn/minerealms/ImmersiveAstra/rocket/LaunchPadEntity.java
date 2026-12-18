package cn.minerealms.ImmersiveAstra.rocket;

import cn.minerealms.ImmersiveAstra.launch.*;
import cn.minerealms.ImmersiveAstra.launch.physics.LaunchCollisions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import cn.minerealms.ImmersiveAstra.launch.physics.HatchClearance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.minecraftforge.network.NetworkHooks;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

/** Presentation anchor with separately transformed lift and telescopic access bridge. */
public class LaunchPadEntity extends Entity {
    public static final float LOWER=8.25f,UPPER=119.15f;
    private static final EntityDataAccessor<CompoundTag> STATE=SynchedEntityData.defineId(LaunchPadEntity.class,EntityDataSerializers.COMPOUND_TAG);
    private UUID rocketId;
    private float previousLift=LOWER,previousBridge,previousRelease;
    private float clientLift=LOWER,clientBridge,clientRelease;
    private boolean clientPoseReady;
    private boolean mask;
    public LaunchPadEntity(EntityType<? extends LaunchPadEntity> type,Level level) { super(type,level);noCulling=true; }
    @Override protected void defineSynchedData() {
        CompoundTag t=new CompoundTag();t.putFloat("Lift",LOWER);t.putFloat("LiftTarget",LOWER);entityData.define(STATE,t);
    }
    private final HatchClearance hatchClearance = new HatchClearance();

    public java.util.List<AABB> hatchClearance() { return hatchClearance.volumes(state()); }

    public void setHatchCells(long[] cells) {
        if (!java.util.Arrays.equals(state().getLongArray("Hatches"), cells)) {
            change(tag -> HatchClearance.write(tag, cells));
        }
    }

    public CompoundTag state() { return entityData.get(STATE); }
    private void change(java.util.function.Consumer<CompoundTag> edit) { var t=state().copy();edit.accept(t);entityData.set(STATE,t); }
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }
    @Override public boolean isPickable() { return false; }
    @Override public boolean isNoGravity() { return true; }
    @Override public AABB getBoundingBoxForCulling() { return new AABB(getX()-46,getY(),getZ()-46,getX()+46,getY()+140,getZ()+46); }
    public boolean managed() { return state().contains("Controller"); }
    public boolean active() { return !managed()||state().getBoolean("Active"); }
    public BlockPos controller() { return BlockPos.of(state().getLong("Controller")); }
    public Direction front() { return Direction.from2DDataValue(state().getInt("Facing")); }
    public UUID siteId() { return state().hasUUID("Site")?state().getUUID("Site"):getUUID(); }
    public boolean released() { return state().getBoolean("Released"); }
    public float elevatorY() { return level().isClientSide&&clientPoseReady?clientLift:state().getFloat("Lift"); }
    public float bridge() { return level().isClientSide&&clientPoseReady?clientBridge:state().getFloat("Bridge"); }
    public float liftRender(float partial) { return previousLift+(elevatorY()-previousLift)*partial; }
    public float bridgeRender(float partial) { return previousBridge+(bridge()-previousBridge)*partial; }
    public float releaseRender(float partial) { return previousRelease+((level().isClientSide&&clientPoseReady?clientRelease:state().getFloat("Release"))-previousRelease)*partial; }
    public Vec3 mechanismPivot(String part) {
        if(part.startsWith("hold_down_")) {
            int i=part.charAt(part.length()-1)-'0';
            return new Vec3(i<2?-10.2:10.2,9,i%2==0?-6.3:6.3);
        }
        if(part.startsWith("umbilical_")) {
            int i=part.charAt(part.length()-1)-'0';
            return new Vec3(18.5,new double[]{14.7,61,92.4,115.3}[i],-2.7);
        }
        return Vec3.ZERO;
    }
    public Quaternionf mechanismRotation(String part,float partial) {
        float opening=releaseRender(partial);
        if(part.startsWith("hold_down_"))return new Quaternionf().rotationZ((part.endsWith("0")||part.endsWith("1")?1:-1)*opening*1.22f);
        if(part.startsWith("umbilical_"))return new Quaternionf().rotationY(-opening*1.48f);
        return new Quaternionf();
    }
    public boolean parked() { return elevatorY()<=LOWER+.01f; }
    public boolean bridgeStowed() { return bridge()>=.999f; }
    public boolean moving() { return state().getInt("LiftDelay")==0&&Math.abs(elevatorY()-state().getFloat("LiftTarget"))>.01f; }
    public Quaternionf orientation() { return new Quaternionf().rotationY((float)Math.toRadians(managed()?180-front().toYRot():0)); }
    public Vec3 local(Vec3 p) { var v=orientation().transform(new Vector3f((float)p.x,(float)p.y,(float)p.z));return position().add(v.x,v.y,v.z); }
    public AABB localBounds(AABB box) {
        Vec3 a=local(new Vec3(box.minX,box.minY,box.minZ)),b=local(new Vec3(box.maxX,box.maxY,box.maxZ));
        return new AABB(a,b);
    }
    /** Whether the launch vehicle and tower envelopes hold only air, from the pad's own frame. */
    public boolean clearAirspace() {
        for(AABB envelope:List.of(new AABB(-9,8.5,-9,9,137,9),new AABB(18,8.5,-2,26,137,6))) {
            AABB world=localBounds(envelope);
            for(BlockPos p:BlockPos.betweenClosed(BlockPos.containing(world.minX,world.minY,world.minZ),BlockPos.containing(world.maxX,world.maxY,world.maxZ))) {
                if(!level().hasChunkAt(p)||!level().getBlockState(p).isAir())return false;
            }
        }
        return true;
    }
    public void configure(BlockPos controller,Direction facing,UUID site) {
        change(t->{t.putLong("Controller",controller.asLong());t.putInt("Facing",facing.get2DDataValue());t.putUUID("Site",site);t.putBoolean("Active",true);});
    }
    public void attach(RocketEntity rocket) { rocketId=rocket.getUUID(); }
    public RocketEntity rocket() { return rocketId!=null&&level() instanceof ServerLevel server&&server.getEntity(rocketId) instanceof RocketEntity r?r:null; }
    public void activate(boolean enabled) { if(managed())change(t->t.putBoolean("Active",enabled));if(!enabled)clearPresentation(); }
    public boolean callLift(boolean upper) {
        if(!active()||released())return false;
        float target=upper?UPPER:LOWER;
        if(Math.abs(target-state().getFloat("LiftTarget"))<.01f)return true;
        if(gateOccupied())return false;
        change(t->{t.putFloat("LiftTarget",target);t.putInt("LiftDelay",40);});return true;
    }
    private boolean gateOccupied() {
        return !level().getEntitiesOfClass(LivingEntity.class,localBounds(new AABB(19.95,elevatorY(),.1,20.5,elevatorY()+2.8,3.9)),e->!e.isPassenger()&&!e.isSpectator()).isEmpty();
    }
    public boolean setBridge(boolean stowed) {
        if(!active()||(released()&&!stowed)||stowed&&bridgeOccupied()) return false;
        change(t->t.putBoolean("BridgeTarget",stowed));return true;
    }
    public boolean bridgeOccupied() {
        return !level().getEntitiesOfClass(LivingEntity.class,localBounds(new AABB(4.4,118.7,.1,20.5,122,3.9)),e->!e.isPassenger()).isEmpty();
    }
    public void prepareLaunch() { setBridge(true);callLift(false); }
    @Override public void tick() {
        super.tick();
        if(level().isClientSide) {
            if(!clientPoseReady) {
                clientLift=state().getFloat("Lift");clientBridge=state().getFloat("Bridge");clientRelease=state().getFloat("Release");
                clientPoseReady=true;
            }
            previousLift=clientLift;previousBridge=clientBridge;previousRelease=clientRelease;
            clientLift=state().getFloat("Lift");clientBridge=state().getFloat("Bridge");clientRelease=state().getFloat("Release");
        } else {
            previousLift=elevatorY();previousBridge=bridge();previousRelease=state().getFloat("Release");
        }
        if(!level().isClientSide) {
            if(managed()) {
                var host=GroundOperations.get(level(),controller());
                boolean valid=host!=null&&host.siteId().equals(siteId())&&host.commissioned();
                if(valid!=active())activate(valid);
            }
            RocketEntity rocket=rocket();
            // Synchronize the deluge edges only. The cloud stays at the pad after liftoff.
            boolean spraying = active() && rocket != null && rocket.engineThrottle(0) > .04f
                    && (rocket.phase() == MissionPhase.COUNTDOWN ||
                    rocket.phase() == MissionPhase.ASCENT1 && rocket.getY() - getY() < 164);
            if (spraying != (state().contains("VentStart") && !state().contains("VentStop"))) {
                long now = level().getGameTime();
                change(t -> {
                    if (spraying) {
                        t.putLong("VentStart", now);
                        t.remove("VentStop");
                    } else t.putLong("VentStop", now);
                });
            }
            boolean flight=rocket!=null?rocket.phase()!=MissionPhase.PAD&&rocket.phase()!=MissionPhase.COUNTDOWN:released();
            if(flight!=released())change(t->t.putBoolean("Released",flight));
            if(active()) {
                boolean release=flight||rocket!=null&&rocket.releaseGroundConnections();
                float targetRelease=release?1:0;
                float nextRelease=previousRelease+Math.max(-.1f,Math.min(.1f,targetRelease-previousRelease));
                if(nextRelease!=previousRelease)change(t->t.putFloat("Release",nextRelease));
                float target=state().getFloat("LiftTarget"),next=elevatorY()+Math.max(-.35f,Math.min(.35f,target-elevatorY()));
                int delay=state().getInt("LiftDelay");
                if(delay>0)change(t->t.putInt("LiftDelay",delay-1));
                else if(!gateOccupied()) {
                    AABB swept=localBounds(new AABB(20.15,Math.min(elevatorY(),next)-.3,.15,23.7,Math.max(elevatorY(),next)+2.95,3.85));
                    boolean blocked=false;
                    for(var shape:level().getBlockCollisions(this,swept))if(!shape.isEmpty()){blocked=true;break;}
                    if(!blocked)change(t->t.putFloat("Lift",next));
                }
                boolean stow=state().getBoolean("BridgeTarget");
                if(!stow||!bridgeOccupied())change(t->t.putFloat("Bridge",Math.max(0,Math.min(1,bridge()+(stow?.025f:-.025f)))));
            }
        }
        if(active()&&LaunchMeshes.available()) {
            if(managed()&&!mask) {
                SiteMasks.activate(level(),getUUID(),foundationCorner(),front());mask=true;dirtyFoundation();
            }
            if(!level().isClientSide)updateCollision();
        } else clearPresentation();
    }
    /** Carry after the local player's old position and movement have both been recorded. */
    public void finishClientTick() {
        if(level().isClientSide&&active()&&LaunchMeshes.available())updateCollision();
    }
    private void updateCollision() {
        Set<String> activeParts=new HashSet<>();Quaternionf q=orientation();
        var cuts = hatchClearance();
        for(var mesh:LaunchMeshes.all()) {
            String part=mesh.part();if(part.startsWith("rocket_")||!mesh.collision())continue;
            Vec3 center=mesh.origin(),scale=new Vec3(1,1,1);
            if(part.equals("lift_door")&&!moving())continue;
            if(part.startsWith("lift"))center=center.add(0,elevatorY(),0);
            if(part.equals("bridge")) {
                double sx=1-bridge()*.96;
                center=new Vec3(20.2+(center.x-20.2)*sx,center.y,center.z);scale=new Vec3(sx,1,1);
            }
            Quaternionf mechanism=mechanismRotation(part,1);
            Vec3 pivot=mechanismPivot(part);
            Vector3f offset=mechanism.transform(new Vector3f((float)(center.x-pivot.x),(float)(center.y-pivot.y),(float)(center.z-pivot.z)));
            center=pivot.add(offset.x,offset.y,offset.z);
            activeParts.add(part);LaunchCollisions.update(this,part,local(center),new Quaternionf(q).mul(mechanism),scale,cuts);
        }
        LaunchCollisions.retain(this,activeParts);
    }
    private void clearPresentation() {
        LaunchCollisions.remove(this);
        if(mask) { SiteMasks.remove(level(),getUUID());mask=false;dirtyFoundation(); }
    }
    private BlockPos foundationCorner() {
        var right = front().getClockWise();
        var back = front().getOpposite();
        return BlockPos.containing(position().add(-31.5 * right.getStepX() - 27.5 * back.getStepX(),
                0, -31.5 * right.getStepZ() - 27.5 * back.getStepZ()));
    }
    private void dirtyFoundation() {
        if(!level().isClientSide||!managed())return;
        BlockPos corner=foundationCorner();
        for(int x=0;x<64;x+=8)for(int z=0;z<56;z+=8) {
            BlockPos p=corner.relative(front().getClockWise(),x).relative(front().getOpposite(),z);
            for(int y=0;y<8;y+=4) { BlockPos at=p.above(y);var state=level().getBlockState(at);level().sendBlockUpdated(at,state,state,8); }
        }
    }
    @Override public void onRemovedFromWorld() { clearPresentation();super.onRemovedFromWorld(); }
    @Override protected void addAdditionalSaveData(CompoundTag t) { t.put("Ground",state().copy());if(rocketId!=null)t.putUUID("Rocket",rocketId); }
    @Override protected void readAdditionalSaveData(CompoundTag t) {
        if(t.contains("Ground"))entityData.set(STATE,t.getCompound("Ground").copy());
        else change(s->{s.putFloat("Lift",LOWER);s.putFloat("LiftTarget",LOWER);});
        rocketId=t.hasUUID("Rocket")?t.getUUID("Rocket"):null;previousLift=elevatorY();previousBridge=bridge();previousRelease=state().getFloat("Release");
    }
}
