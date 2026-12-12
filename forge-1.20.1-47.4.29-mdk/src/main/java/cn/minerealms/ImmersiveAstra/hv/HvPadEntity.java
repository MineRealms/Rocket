package cn.minerealms.ImmersiveAstra.hv;

import net.minecraft.core.BlockPos;
import cn.minerealms.ImmersiveAstra.launch.physics.HatchClearance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.UUID;

/** Visual pad anchor; the GT structure and hatches remain real blocks. */
public final class HvPadEntity extends Entity {
    private static final EntityDataAccessor<CompoundTag> STATE=SynchedEntityData.defineId(HvPadEntity.class,EntityDataSerializers.COMPOUND_TAG);
    private final UUID[] controls=new UUID[3];
    private float previousLift,previousFront=1,previousSide,previousBridge,previousRelease;
    private float clientLift,clientFront=1,clientSide,clientBridge,clientRelease;
    private boolean clientPoseReady;
    public HvPadEntity(EntityType<? extends HvPadEntity> type,Level level){super(type,level);setNoGravity(true);noPhysics=true;}
    @Override protected void defineSynchedData(){entityData.define(STATE,new CompoundTag());}
    public void configure(HvVehicle vehicle,BlockPos controller,float yaw){CompoundTag t=new CompoundTag();t.putString("Vehicle",vehicle.name());t.putLong("Controller",controller.asLong());t.putBoolean("Active",true);t.putFloat("Yaw",yaw);t.putFloat("FrontOpen",1);entityData.set(STATE,t);}
    private void change(java.util.function.Consumer<CompoundTag> edit){var t=state().copy();edit.accept(t);if(!t.equals(state()))entityData.set(STATE,t);}
    public void retract(boolean value){change(t->t.putBoolean("Retract",value));}
    public void activate(boolean value){change(t->{t.putBoolean("Active",value);if(!value){t.putBoolean("LaunchLock",false);t.putBoolean("Retract",false);t.putFloat("LiftTarget",t.getFloat("Lift"));t.putInt("LiftDelay",0);}});if(!value){cn.minerealms.ImmersiveAstra.launch.SiteMasks.remove(level(),getUUID());cn.minerealms.ImmersiveAstra.launch.physics.LaunchCollisions.remove(this);clearControls();}}
    private final HatchClearance hatchClearance = new HatchClearance();

    public java.util.List<AABB> hatchClearance() { return hatchClearance.volumes(state()); }

    public void setHatchCells(long[] cells) {
        if (!java.util.Arrays.equals(state().getLongArray("Hatches"), cells)) {
            change(tag -> HatchClearance.write(tag, cells));
        }
    }

    public CompoundTag state(){return entityData.get(STATE);}
    public boolean active(){return state().getBoolean("Active");}
    public HvVehicle vehicle(){String id = state().getString("Vehicle"); return id.isEmpty() ? HvVehicle.P01 : HvVehicle.parse(id);}
    public Quaternionf orientation(){return new Quaternionf().rotationY((float)Math.toRadians(180-state().getFloat("Yaw")));}
    public Vec3 local(Vec3 point){var v=orientation().transform(new Vector3f((float)point.x,(float)point.y,(float)point.z));return position().add(v.x,v.y,v.z);}
    public Vec3 localPosition(Vec3 point){var d=point.subtract(position());var v=orientation().conjugate().transform(new Vector3f((float)d.x,(float)d.y,(float)d.z));return new Vec3(v.x,v.y,v.z);}
    private AABB localBounds(AABB box){return new AABB(local(new Vec3(box.minX,box.minY,box.minZ)),local(new Vec3(box.maxX,box.maxY,box.maxZ)));}
    public float liftTravel(){return (float)HvMeshData.hardpoint(HvVehicle.C20,"lp2","elevator_travel").y;}
    public float liftHeight(){return level().isClientSide&&clientPoseReady?clientLift:state().getFloat("Lift");}
    public float liftRender(float partial){return previousLift+(liftHeight()-previousLift)*partial;}
    public boolean liftMoving(){return Math.abs(liftHeight()-state().getFloat("LiftTarget"))>.001f;}
    public boolean liftBlocked(){return state().getBoolean("LiftBlocked");}
    public Vec3 partOffset(String part,float partial){
        if (vehicle() == HvVehicle.H40) {
            double release = renderValue("Release", previousRelease, clientRelease, partial);
            if (part.endsWith("umbilical")) return new Vec3(5 * release, 0, 0);
            if (part.endsWith("clamp_left")) return new Vec3(-3 * release, 0, 0);
            if (part.endsWith("clamp_right")) return new Vec3(3 * release, 0, 0);
            return Vec3.ZERO;
        }
        if(vehicle()!=HvVehicle.C20)return part.endsWith("umbilical")&&state().getBoolean("Retract")?new Vec3(2.2,0,0):Vec3.ZERO;
        float lift=liftRender(partial),front=renderValue("FrontOpen",previousFront,clientFront,partial),side=renderValue("SideOpen",previousSide,clientSide,partial);
        if(part.equals("lp2_elevator"))return new Vec3(0,lift,0);
        if(part.equals("lp2_gate_front"))return new Vec3(0,lift+front*2.5,0);
        if(part.equals("lp2_gate_side"))return new Vec3(0,lift+side*2.5,0);
        if(part.equals("lp2_walkway"))return new Vec3(5.5*renderValue("Bridge",previousBridge,clientBridge,partial),0,0);
        if(part.equals("lp2_umbilical"))return new Vec3(5.5*renderValue("Release",previousRelease,clientRelease,partial),0,0);
        return Vec3.ZERO;
    }
    private float renderValue(String key,float previous,float client,float partial){float current=level().isClientSide&&clientPoseReady?client:state().getFloat(key);return previous+(current-previous)*partial;}
    public Vec3 controlPosition(int role){
        String name=switch(role){case 0->"elevator_lower_call";case 1->"elevator_upper_call";case 2->"elevator_cabin_control";default->throw new IllegalArgumentException("Invalid lift control");};
        Vec3 point=HvMeshData.hardpoint(HvVehicle.C20,"lp2",name).add(0,role==2?liftHeight():0,0);
        return local(point).add(0,-.35,0);
    }
    private cn.minerealms.ImmersiveAstra.hv.gt.HvGroundMachine host(){
        var machine=com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level(),BlockPos.of(state().getLong("Controller")));
        return machine instanceof cn.minerealms.ImmersiveAstra.hv.gt.HvGroundMachine pad&&pad.isFormed()&&pad.pad()==this?pad:null;
    }
    public boolean requestLift(Player player,int role){
        if(level().isClientSide||role<0||role>2||!active()||vehicle()!=HvVehicle.C20||player.level()!=level()||player.isSpectator()
                ||player.distanceToSqr(controlPosition(role))>25||host()==null||state().getBoolean("LaunchLock")||state().getBoolean("Retract")||!HvMeshData.padReady(this,vehicle()))return false;
        if(liftMoving()||doorOccupied())return false;
        float target=(role==2?liftHeight()<liftTravel()/2:role==1)?liftTravel():0;
        change(t->{t.putFloat("LiftTarget",target);t.putInt("LiftDelay",20);t.putBoolean("LiftBlocked",false);});
        player.displayClientMessage(net.minecraft.network.chat.Component.translatable(target==0?"immersiveastra.ground.lift_down":"immersiveastra.ground.lift_up"),true);
        return true;
    }
    public boolean mayPrepareLaunch(){
        return active() && vehicle()==HvVehicle.C20 && HvMeshData.padReady(this,vehicle()) && !liftMoving() && !bridgeOccupied();
    }
    public boolean prepareLaunch(){
        if(!active()||vehicle()!=HvVehicle.C20||liftMoving()||bridgeOccupied())return false;
        change(t->{t.putBoolean("LaunchLock",true);t.putBoolean("Retract",true);t.putFloat("LiftTarget",0);t.putInt("LiftDelay",20);});return true;
    }
    public void resetAccess(){change(t->{t.putBoolean("LaunchLock",false);t.putBoolean("Retract",false);t.putFloat("LiftTarget",t.getFloat("Lift"));});}
    public boolean launchReady(){
        if (vehicle() == HvVehicle.H40) return active() && state().getBoolean("Retract") && state().getFloat("Release") >= .999f;
        return active()&&HvMeshData.padReady(this,vehicle())&&liftHeight()<.001&&state().getFloat("FrontOpen")<.001&&state().getFloat("SideOpen")<.001
                &&state().getFloat("Bridge")>.999&&state().getFloat("Release")>.999&&!liftBlocked()&&!liftOccupied()&&!doorOccupied()&&!bridgeOccupied();
    }
    private boolean occupied(AABB box){return !level().getEntities(this,localBounds(box),e->
            !e.isSpectator()&&!(e.getRootVehicle() instanceof HvRocketEntity)
                    &&(e instanceof LivingEntity||e instanceof net.minecraft.world.entity.vehicle.Boat||e instanceof net.minecraft.world.entity.vehicle.AbstractMinecart)).isEmpty();}
    public boolean liftOccupied(){double y=5.2+liftHeight();return occupied(new AABB(7.6,y-.05,-1.4,10.4,y+3.2,1.4));}
    public boolean bridgeOccupied(){return occupied(new AABB(2.2,48.6,-1.05,7.9,51.2,1.05));}
    private boolean doorOccupied(){double y=5.2+liftHeight();return occupied(new AABB(8.0,y-.05,-1.65,10.0,y+2.4,-1.05))||occupied(new AABB(7.35,y-.05,-1.05,7.95,y+2.4,1.05));}
    private static float approach(float value,float target,float step){return value+Math.max(-step,Math.min(step,target-value));}
    private void tickMechanisms(){
        var t=state().copy();float lift=t.getFloat("Lift"),target=t.getFloat("LiftTarget");boolean moving=Math.abs(lift-target)>.001f,door=doorOccupied();
        boolean locked=t.getBoolean("LaunchLock");
        boolean openFront=!moving&&!locked&&lift<.001,openSide=!moving&&!locked&&Math.abs(lift-liftTravel())<.001;
        // Keep a closing gate stationary while someone crosses its threshold.
        if(!door){t.putFloat("FrontOpen",approach(t.getFloat("FrontOpen"),openFront?1:0,.1f));t.putFloat("SideOpen",approach(t.getFloat("SideOpen"),openSide?1:0,.1f));}
        int delay=t.getInt("LiftDelay");if(delay>0)t.putInt("LiftDelay",delay-1);
        t.putBoolean("LiftBlocked",false);
        if(moving&&delay==0&&t.getFloat("FrontOpen")<.001&&t.getFloat("SideOpen")<.001&&!door){
            float next=approach(lift,target,.15f);
            AABB swept=localBounds(new AABB(7.6,5.0+Math.min(lift,next)+.001,-1.4,10.4,8.4+Math.max(lift,next),1.4));
            boolean blocked=false;for(var shape:level().getBlockCollisions(this,swept))if(!shape.isEmpty()){blocked=true;break;}
            t.putBoolean("LiftBlocked",blocked);if(!blocked)t.putFloat("Lift",next);
        }
        if(moving&&door)t.putBoolean("LiftBlocked",true);
        float bridgeTarget=locked&&t.getFloat("Lift")<.001&&!liftOccupied()?1:0;
        if(!bridgeOccupied())t.putFloat("Bridge",approach(t.getFloat("Bridge"),bridgeTarget,.025f));
        t.putFloat("Release",approach(t.getFloat("Release"),t.getBoolean("Retract")?1:0,.05f));
        if(!t.equals(state()))entityData.set(STATE,t);
    }
    private void ensureControls(){
        if(!(level() instanceof ServerLevel server)||vehicle()!=HvVehicle.C20||!active()||tickCount%20!=0)return;
        for(int role=0;role<controls.length;role++)if(controls[role]==null||server.getEntity(controls[role])==null){
            var control=HvEntities.CONTROL.get().create(server);if(control==null)continue;control.configure(this,role);if(server.addFreshEntity(control))controls[role]=control.getUUID();
        }
    }
    private void clearControls(){if(level() instanceof ServerLevel server)for(int i=0;i<controls.length;i++){var control=controls[i]==null?null:server.getEntity(controls[i]);if(control!=null)control.discard();controls[i]=null;}}
    @Override public void tick(){
        super.tick();
        if(level().isClientSide){
            if(!clientPoseReady){clientLift=state().getFloat("Lift");clientFront=state().getFloat("FrontOpen");clientSide=state().getFloat("SideOpen");clientBridge=state().getFloat("Bridge");clientRelease=state().getFloat("Release");clientPoseReady=true;}
            previousLift=clientLift;previousFront=clientFront;previousSide=clientSide;previousBridge=clientBridge;previousRelease=clientRelease;
            clientLift=state().getFloat("Lift");clientFront=state().getFloat("FrontOpen");clientSide=state().getFloat("SideOpen");clientBridge=state().getFloat("Bridge");clientRelease=state().getFloat("Release");
        }else{
            previousLift=state().getFloat("Lift");previousFront=state().getFloat("FrontOpen");previousSide=state().getFloat("SideOpen");previousBridge=state().getFloat("Bridge");previousRelease=state().getFloat("Release");
            if(active()&&host()==null)activate(false);
            if (active() && vehicle() == HvVehicle.C20) tickMechanisms();
            else if (active() && vehicle() == HvVehicle.H40)
                change(t -> t.putFloat("Release", approach(t.getFloat("Release"), t.getBoolean("Retract") ? 1 : 0, .05f)));
            HvMeshData.pad(this);ensureControls();
        }
        boolean fitted=state().getBoolean("Active")&&HvMeshData.padReady(this,vehicle());
        boolean changed=fitted&&vehicle()!=HvVehicle.H40?cn.minerealms.ImmersiveAstra.launch.SiteMasks.activateHv(level(),getUUID(),BlockPos.containing(position()),net.minecraft.core.Direction.fromYRot(state().getFloat("Yaw")),vehicle())
                :cn.minerealms.ImmersiveAstra.launch.SiteMasks.remove(level(),getUUID());
        if(changed&&level().isClientSide){
            BlockPos origin=BlockPos.of(state().getLong("Controller"));level().sendBlockUpdated(origin,level().getBlockState(origin),level().getBlockState(origin),8);
            // Rebuild only this foundation's render chunks after its mask changes.
            ClientRebuild.request(level(),origin,vehicle().foundationWidth());
        }
    }
    public void finishClientTick(){if(level().isClientSide)HvMeshData.pad(this);}
    @Override public void remove(RemovalReason reason){clearControls();cn.minerealms.ImmersiveAstra.launch.SiteMasks.remove(level(),getUUID());cn.minerealms.ImmersiveAstra.launch.physics.LaunchCollisions.remove(this);super.remove(reason);}
    private static final class ClientRebuild {
        static void request(Level level,BlockPos controller,int width){
            if(level.isClientSide)net.minecraft.client.Minecraft.getInstance().levelRenderer.setBlocksDirty(controller.getX()-width,controller.getY()-2,controller.getZ()-width,controller.getX()+width,controller.getY()+5,controller.getZ()+width);
        }
    }
    @Override public boolean isPickable(){return false;}
    @Override public boolean isInvulnerableTo(net.minecraft.world.damagesource.DamageSource source){return true;}
    @Override public AABB getBoundingBoxForCulling(){return new AABB(position().add(-21,0,-21),position().add(21,60,21));}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(){return NetworkHooks.getEntitySpawningPacket(this);}
    @Override protected void addAdditionalSaveData(CompoundTag tag){tag.put("State",state().copy());}
    @Override protected void readAdditionalSaveData(CompoundTag tag){
        var t=tag.getCompound("State").copy();if(!t.contains("FrontOpen"))t.putFloat("FrontOpen",1);
        for(String key:new String[]{"Lift","LiftTarget","FrontOpen","SideOpen","Bridge","Release"}){float n=t.getFloat(key);t.putFloat(key,Float.isFinite(n)?Math.max(0,Math.min(key.startsWith("Lift")?43.65f:1,n)):0);}
        t.putInt("LiftDelay",Math.max(0,Math.min(20,t.getInt("LiftDelay"))));entityData.set(STATE,t);
    }
}
