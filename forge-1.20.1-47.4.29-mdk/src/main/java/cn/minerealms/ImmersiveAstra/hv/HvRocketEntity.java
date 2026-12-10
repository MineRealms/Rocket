package cn.minerealms.ImmersiveAstra.hv;

import cn.minerealms.ImmersiveAstra.Config;
import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import cn.minerealms.ImmersiveAstra.station.*;
import cn.minerealms.ImmersiveAstra.lunar.SpaceTransit;
import cn.minerealms.ImmersiveAstra.rocket.CapsuleSafety;
import cn.minerealms.ImmersiveAstra.rocket.RocketSounds;
import com.google.gson.Gson;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.ITeleporter;
import net.minecraftforge.network.NetworkHooks;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** Unmanned HV vehicle; clients interpolate authoritative poses and never run guidance. */
public final class HvRocketEntity extends Entity {
    public static final TicketType<UUID> FLIGHT_TICKET=TicketType.create("astra_hv_flight",Comparator.comparing(UUID::toString),300);
    private static final EntityDataAccessor<CompoundTag> STATE=SynchedEntityData.defineId(HvRocketEntity.class,EntityDataSerializers.COMPOUND_TAG);
    private static final Gson JSON=new Gson();
    private HvFlightComputer computer=new HvFlightComputer(HvVehicle.P01);
    private UUID owner,mission;
    private BlockPos controller=BlockPos.ZERO;
    private ResourceKey<Level> home=Level.OVERWORLD;
    private double homeX,homeFootY,homeZ;
    private int fuel,oxygen;
    private long battery;
    private String fuelId="gtceu:light_fuel";
    private boolean debris;
    private int debrisMask,debrisAge,unseenTicks,transfers;
    private float debrisPitch;
    private float launchYaw=180;
    private ResourceKey<Level> preparing;
    private List<CompletableFuture<?>> preparation=List.of();
    private int preparationStarted;
    private Vec3 interpolation=Vec3.ZERO;
    private int interpolationSteps;
    private UUID stationId;
    private boolean stationDelivery,free;
    private HvMissionPurpose missionPurpose=HvMissionPurpose.CREW;
    private double serviceSeconds,dockingSeconds;
    private int docking,exitTicks,lastExit=-100;
    private double cabinOxygen=3600,returnAltitude;
    private Vec3 cabin=new Vec3(0,1.08,-.4),cabinInput=Vec3.ZERO;
    private UUID hatchControl;

    public HvRocketEntity(EntityType<? extends HvRocketEntity> type,Level level){super(type,level);noPhysics=true;setNoGravity(true);}
    @Override protected void defineSynchedData(){entityData.define(STATE,new CompoundTag());}
    public void initialize(HvVehicle vehicle,UUID owner,BlockPos site,Vec3 foot,float launchYaw){
        initialize(vehicle,owner,site,foot,launchYaw,HvPropulsion.CHEMICAL);
    }
    public void initialize(HvVehicle vehicle,UUID owner,BlockPos site,Vec3 foot,float launchYaw,HvPropulsion propulsion){
        computer=new HvFlightComputer(vehicle,propulsion);this.owner=owner;controller=site.immutable();home=level().dimension();
        if(propulsion.arcane())fuelId=propulsion.fuelId();
        this.launchYaw=launchYaw;
        homeX=foot.x;homeFootY=foot.y;homeZ=foot.z;setPos(homeX,homeFootY+vehicle.payloadOrigin,homeZ);synchronize();
    }
    public HvFlightComputer computer(){return computer;}
    public UUID missionId(){return mission;}
    public UUID owner(){return owner;}
    public UUID stationId(){return stationId;}
    public HvMissionPurpose missionPurpose(){return level().isClientSide?HvMissionPurpose.valueOf(state().getString("Purpose").isEmpty()?(state().getBoolean("StationDelivery")?"CONSTRUCTION":"CREW"):state().getString("Purpose")):missionPurpose;}
    public boolean docked(){return level().isClientSide?state().getInt("Docking")==3:docking==3;}
    public boolean isCabinFree(){return level().isClientSide?state().getBoolean("Free"):free;}
    public boolean habitableCabin(){return vehicle()==HvVehicle.C20&&cabinOxygen>0;}
    public boolean boardingOpen(){String phase=level().isClientSide?state().getString("Phase"):computer.phase().name();return vehicle()==HvVehicle.C20&&!isDebris()&&!missionPurpose().uncrewed()&&(docked()||phase.equals("PAD")||phase.equals("LANDED"));}
    public Vec3 hatchPosition(){return localToWorld(HvMeshData.hardpoint(HvVehicle.C20,"c20","hatch_center").add(0,-vehicle().payloadOrigin,0)).add(0,-.35,0);}
    public boolean board(net.minecraft.world.entity.player.Player player){
        if(!(level() instanceof ServerLevel server)||!boardingOpen()||!player.isAlive()||player.isSpectator()||player.level()!=level()||!player.getUUID().equals(owner)||player.isPassenger()||player.distanceToSqr(hatchPosition())>25)return false;
        if(docking==3){
            var station=crewDockingStation(server);
            if(station==null||!station.isElevator()&&station.travel!=StationData.Travel.IDLE)return false;
        }
        if(!player.startRiding(this,true))return false;seatCabin();synchronize();return true;
    }
    private void ensureHatch(){
        if(!(level() instanceof ServerLevel server)||!boardingOpen()||tickCount%20!=0||hatchControl!=null&&server.getEntity(hatchControl)!=null)return;
        var control=HvEntities.CONTROL.get().create(server);if(control==null)return;control.configure(this,3);if(server.addFreshEntity(control))hatchControl=control.getUUID();
    }
    public Vec3 localToWorld(Vec3 local){var v=new org.joml.Vector3f((float)local.x,(float)local.y,(float)local.z);visualRotation().transform(v);return position().add(v.x,v.y,v.z);}
    public Vec3 renderLocalToWorld(Vec3 local,float partial){Vec3 point=localToWorld(local);return point.add(net.minecraft.util.Mth.lerp(partial,xo,getX())-getX(),net.minecraft.util.Mth.lerp(partial,yo,getY())-getY(),net.minecraft.util.Mth.lerp(partial,zo,getZ())-getZ());}
    public Vec3 renderEye(float partial){var t=state();Vec3 p=level().isClientSide?new Vec3(t.getDouble("CabinX"),t.getDouble("CabinY"),t.getDouble("CabinZ")):cabin;return renderLocalToWorld(p.add(0,1.5,0),partial);}
    public boolean configureStation(UUID actor,UUID id,boolean delivery){
        return configureStation(actor,id,delivery?HvMissionPurpose.CONSTRUCTION:HvMissionPurpose.CREW);
    }
    public boolean configureStation(UUID actor,UUID id,HvMissionPurpose purpose){
        if(!(level() instanceof ServerLevel level)||vehicle()!=HvVehicle.C20||computer.phase()!=HvFlightComputer.Phase.PAD||!Objects.equals(owner,actor))return false;
        var s=StationData.get(level.getServer()).station(id);
        if(purpose==null||!StationLogistics.targetAllowed(s,purpose,actor))return false;
        stationId=id;missionPurpose=purpose;stationDelivery=purpose==HvMissionPurpose.CONSTRUCTION;synchronize();return true;
    }
    public boolean crewAction(net.minecraft.world.entity.player.Player actor,int action){
        if(!(level() instanceof ServerLevel level)||vehicle()!=HvVehicle.C20||actor.getVehicle()!=this||!actor.getUUID().equals(owner))return false;
        if(action==1&&computer.phase()==HvFlightComputer.Phase.PAD&&!stationDelivery&&!free){
            var machine=com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level,controller);
            return machine instanceof cn.minerealms.ImmersiveAstra.hv.gt.HvGroundMachine pad&&pad.craft()==this&&pad.action("launch",owner);
        }
        if(action==2&&canExitCabin()){free=!free;cabin=free?new Vec3(0,.33,0):new Vec3(0,1.08,-.4);synchronize();return true;}
        if(action==3&&docking==3){var s=StationData.get(level.getServer()).station(stationId);if(s==null||!s.orbiting("earth")||getFirstPassenger()==null)return false;
            if(!computer.returnFromOrbit())return false;s.undock(getUUID());StationData.get(level.getServer()).setDirty();returnAltitude=computer.altitude();docking=0;seatCabin();synchronize();return true;}
        return false;
    }
    public void crewControl(net.minecraft.server.level.ServerPlayer actor,int action,float x,float z,boolean exit){
        if(actor.getVehicle()!=this||!actor.getUUID().equals(owner))return;crewAction(actor,action);
        cabinInput=new Vec3(Float.isFinite(x)?Math.max(-1,Math.min(1,x)):0,0,Float.isFinite(z)?Math.max(-1,Math.min(1,z)):0);
        if(exit&&safeEgress())lastExit=tickCount;else {exitTicks=0;lastExit=-100;}
    }
    private boolean canExitCabin(){return docking==3||computer.phase()==HvFlightComputer.Phase.PAD||computer.phase()==HvFlightComputer.Phase.LANDED||computer.phase()==HvFlightComputer.Phase.FAILED;}
    private Vec3 egressPosition(){
        // Clear the fitted bridge top, which extends slightly above the authored surface.
        return localToWorld(HvMeshData.hardpoint(HvVehicle.C20,"c20","hatch_outside").add(0,.25-vehicle().payloadOrigin,0));
    }
    private boolean safeEgress(){
        if(!free||!canExitCabin()||cabin.distanceTo(new Vec3(1.7,.33,0))>=1.5
                ||!(level() instanceof ServerLevel server)||!(getFirstPassenger() instanceof net.minecraft.world.entity.player.Player player))return false;
        Vec3 exit=egressPosition();
        boolean requireSupport=computer.phase()==HvFlightComputer.Phase.PAD||computer.phase()==HvFlightComputer.Phase.LANDED;
        if(docking==3){
            var station=crewDockingStation(server);
            if(station==null)return false;
            if(!station.isElevator()){
                if(station.travel!=StationData.Travel.IDLE||!StationTemplate.supportsDockExit(server,station,exit))return false;
                requireSupport=true;
            }
        }
        return CapsuleSafety.clearExit(server,player,exit,requireSupport);
    }

    private StationData.Station crewDockingStation(ServerLevel level){
        if(docking==0||missionPurpose!=HvMissionPurpose.CREW)return null;
        var station=StationData.get(level.getServer()).station(stationId);
        return station!=null&&station.owns(owner)?station:null;
    }

    private float visualYaw(){
        if(!(level() instanceof ServerLevel server))return state().getFloat("LaunchYaw");
        var station=crewDockingStation(server);
        // Align the +X hatch with the deck at the fixed S-0 berth.
        return station!=null&&!station.isElevator()?180:launchYaw;
    }
    private void seatCabin(){free=false;cabin=new Vec3(0,1.08,-.4);cabinInput=Vec3.ZERO;exitTicks=0;lastExit=-100;}
    public BlockPos controller(){return controller;}
    public boolean isDebris(){return level().isClientSide?state().getBoolean("Debris"):debris;}
    public HvVehicle vehicle(){return level().isClientSide?HvVehicle.valueOf(state().getString("Vehicle")):computer.vehicle();}
    public CompoundTag state(){CompoundTag t=entityData.get(STATE);if(!t.contains("Vehicle")){t=t.copy();t.putString("Vehicle","P01");t.putString("Phase","PAD");}return t;}
    public int parts(){return level().isClientSide?state().getInt("Parts"):mask();}
    public float visualPitch(){return level().isClientSide?state().getFloat("Pitch"):pitch();}
    public org.joml.Quaternionf visualRotation(){
        float yaw=visualYaw();
        return new org.joml.Quaternionf().rotationY((float)Math.toRadians(180-yaw)).rotateZ((float)Math.toRadians(-visualPitch()));
    }
    public double throttle(){return level().isClientSide?state().getDouble("Throttle"):computer.thrust()/Math.max(1,computer.propulsion().firstStageThrust(vehicle()));}
    public int transfers(){return transfers;}
    public String fuelId(){return fuelId;}
    public int fuelLoaded(){return fuel;}
    public int oxygenLoaded(){return oxygen;}
    public long batteryLoaded(){return battery;}
    public int fuelCapacity(){return computer.propulsion().fuelMb(vehicle());}
    public int oxygenCapacity(){return computer.propulsion().oxygenMb(vehicle());}
    public boolean loaded(){return fuel==fuelCapacity()&&oxygen==oxygenCapacity()&&battery==vehicle().batteryEu;}
    public boolean addResources(int f,int o,long e,String profile){
        if(computer.phase()!=HvFlightComputer.Phase.PAD||f<0||o<0||e<0||f>fuelCapacity()-fuel||o>oxygenCapacity()-oxygen||e>vehicle().batteryEu-battery)return false;
        if((computer.propulsion().arcane()||fuel>0)&&!fuelId.equals(profile))return false;
        fuelId=profile;fuel+=f;oxygen+=o;battery+=e;synchronize();return true;
    }
    public boolean launch(UUID actor){
        if(!(level() instanceof ServerLevel server)||!home.equals(Level.OVERWORLD)||!Objects.equals(owner,actor)||debris||!loaded()||computer.phase()!=HvFlightComputer.Phase.PAD)return false;
        if(vehicle()==HvVehicle.C20){var ground=com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(server,controller);if(!(ground instanceof cn.minerealms.ImmersiveAstra.hv.gt.HvGroundMachine pad)||pad.craft()!=this||pad.pad()==null||!pad.pad().launchReady())return false;}
        var data=HvProgramData.get(server.getServer());if(!data.mayLaunch(actor,vehicle()))return false;
        if(computer.propulsion().arcane()&&(!ArcaneContent.enabled(computer.propulsion())||!data.progress(actor).orbital
                ||!computer.propulsion().fuelId().equals(fuelId)||!getPassengers().isEmpty()))return false;
        if(vehicle()==HvVehicle.C20){var s=StationData.get(server.getServer()).station(stationId);
            if(!StationLogistics.targetAllowed(s,missionPurpose,actor)||stationDelivery&&!StationService.hasPreparedConstruction(s,getUUID()))return false;
            if(missionPurpose.uncrewed()&&!getPassengers().isEmpty())return false;
            if(missionPurpose.returnsAutomatically()&&StationService.hasServiceFlight(server.getServer(),stationId,getUUID()))return false;
            if(missionPurpose==HvMissionPurpose.CREW&&StationService.hasCrewFlight(server.getServer(),stationId,getUUID()))return false;
            if(!missionPurpose.uncrewed()&&(!data.mayCrew(actor)||free||getFirstPassenger()==null||!owner.equals(getFirstPassenger().getUUID())||!getFirstPassenger().isAlive()))return false;
            if(missionPurpose.logistics()&&!StationLogistics.get(server.getServer()).prepared(this))return false;
        }
        var route=flightRoute();if(route==null||!route.targetEnv().orbitLike())return false;
        if(vehicle()==HvVehicle.C20){
            double payload=vehicle().payloadMass;
            if(stationDelivery)payload=StationService.constructionPayload(StationData.get(server.getServer()).station(stationId));
            else if(missionPurpose.logistics())payload=StationLogistics.get(server.getServer()).payloadMass(this);
            if(payload>HvCargo.MAX_PAYLOAD)return false;
            computer.loadPayload(payload);
        }
        if(mission==null){if(!data.capacity())return false;mission=data.create(owner,getUUID(),vehicle(),home,controller).id;}
        boolean begun=computer.begin();
        if(begun&&vehicle()==HvVehicle.C20){
            if(stationDelivery){var s=StationData.get(server.getServer()).station(stationId);s.delivery=getUUID();StationData.get(server.getServer()).setDirty();}
            if(missionPurpose.logistics())StationLogistics.get(server.getServer()).launched(this);
            seatCabin();
        }
        data.update(this);synchronize();return begun;
    }
    public void hold(){
        computer.hold();
        if(level() instanceof ServerLevel level&&computer.phase()==HvFlightComputer.Phase.PAD){
            StationLogistics.get(level.getServer()).held(this);
            if(stationDelivery)StationService.holdConstruction(this,level.getServer());
            HvProgramData.get(level.getServer()).update(this);
        }
        synchronize();
    }
    private int mask(){
        if(debris)return debrisMask;
        if(vehicle()==HvVehicle.C20){int m=8|16|32;if(!computer.firstStageDropped())m|=1;if(!computer.payloadReleased())m|=2|4;if(!computer.fairingDropped())m|=64;if(computer.phase()==HvFlightComputer.Phase.PARACHUTE||computer.phase()==HvFlightComputer.Phase.LANDED)m|=128;return m;}
        if(vehicle()==HvVehicle.P01){if(!computer.payloadReleased())return 31;return computer.phase()==HvFlightComputer.Phase.PARACHUTE||computer.phase()==HvFlightComputer.Phase.LANDED?8|32:8|16;}
        int mask=16;if(!computer.firstStageDropped())mask|=1;if(!computer.payloadReleased())mask|=2;
        if(!computer.fairingDropped())mask|=4|8;
        if(computer.phase()==HvFlightComputer.Phase.PARACHUTE||computer.phase()==HvFlightComputer.Phase.LANDED)mask|=32;return mask;
    }
    private float pitch(){return debris?debrisPitch:docking>0?0:computer.payloadReleased()?0:(float)(computer.phase()==HvFlightComputer.Phase.DEORBIT?-90:computer.pitchDegrees());}
    @Override public void tick(){
        super.tick();
        if(level().isClientSide){if(interpolationSteps>0){setPos(position().add(interpolation.subtract(position()).scale(1d/interpolationSteps--)));}HvMeshData.rocket(this);return;}
        ensureHatch();
        if(debris){
            debrisAge++;setDeltaMovement(getDeltaMovement().add(0,-.015,0).scale(.998));setPos(position().add(getDeltaMovement()));
            if(tickCount%20==0){boolean seen=level().getNearestPlayer(this,256)!=null;unseenTicks=seen?0:unseenTicks+20;}
            if(unseenTicks>=600||debrisAge>=3600||getY()<level().getMinBuildHeight()-32)discard();HvMeshData.rocket(this);return;
        }
        if(vehicle()==HvVehicle.C20){
            if(free){cabin=cabin.add(cabinInput.scale(.08));cabin=new Vec3(Math.max(-1.4,Math.min(1.8,cabin.x)),.33,Math.max(-1.1,Math.min(1.1,cabin.z)));}
            if(!getPassengers().isEmpty())cabinOxygen=Math.max(0,cabinOxygen-.001);
            if(tickCount-lastExit<=10&&safeEgress()){if(++exitTicks>=60&&getFirstPassenger() instanceof net.minecraft.server.level.ServerPlayer p){Vec3 exit=egressPosition();SpaceTransit.authorized(p::stopRiding);p.teleportTo(exit.x,exit.y,exit.z);p.setDeltaMovement(Vec3.ZERO);p.fallDistance=0;free=false;exitTicks=0;lastExit=-100;}}else exitTicks=0;
        }
        int steps=HvEntities.flightSteps.applyAsInt(this);
        for(int i=0;i<steps&&!isRemoved();i++)if(!advance(.05))break;
        if(isRemoved())return;
        if(tickCount%5==0)synchronize();
        if(tickCount%20==0&&mission!=null){keepTickets();HvProgramData.get(((ServerLevel)level()).getServer()).update(this);}
        if(!isRemoved())HvMeshData.rocket(this);
    }
    private boolean advance(double dt){
        if(computer.phase()==HvFlightComputer.Phase.PAD||computer.terminal())return false;
        ServerLevel server=(ServerLevel)level();
        var route=flightRoute();
        if(route==null){computer.fail("route_missing");finishUpdate();return false;}
        if(vehicle()==HvVehicle.C20&&computer.phase()==HvFlightComputer.Phase.ORBIT){
            var s=StationData.get(server.getServer()).station(stationId);if(s==null){computer.fail("station_missing");finishUpdate();return false;}
            if(docking==0)docking=1;
            Vec3 target=orbitBerth(s),delta=target.subtract(position());
            if(docking==1){
                if(delta.length()<.2){
                    setPos(target);docking=2;
                    if(stationDelivery){
                        var receipt=StationService.arrived(s,getUUID(),server.getServer());
                        if(receipt==StationService.DeliveryReceipt.REJECTED){
                            computer.fail("construction_shipment_invalid");finishUpdate();return false;
                        }
                        if(receipt==StationService.DeliveryReceipt.PARTIAL){
                            computer.unloadPayload(HvCargo.BUS_MASS);
                            returnAutomatically(server,s);return false;
                        }
                    }
                }else{
                    Vec3 step=delta.normalize().scale(Math.min(delta.length(),dt*8));
                    setPos(position().add(step));setDeltaMovement(step);
                }
            }
            boolean readyBerth=stationDelivery?s.status==StationData.Status.READY
                    :s.canVisit()||missionPurpose.returnsAutomatically()&&s.status==StationData.Status.DAMAGED;
            if(docking==2&&readyBerth){
                if(stationDelivery)computer.unloadPayload(HvCargo.BUS_MASS);
                docking=3;setDeltaMovement(Vec3.ZERO);s.dock(getUUID(),computer.totalMass());StationData.get(server.getServer()).setDirty();
            }
            if(docking<3&&missionPurpose.returnsAutomatically()){
                dockingSeconds+=dt;
                if(dockingSeconds>=120){
                    if(missionPurpose.logistics())StationLogistics.get(server.getServer()).abort(this,"Docking timeout; cargo returning");
                    returnAutomatically(server,s);return false;
                }
            }
            if(docking==3&&missionPurpose.returnsAutomatically()){
                if(missionPurpose.logistics()){
                    if(tickCount%20!=0)return false;
                    var logistics=StationLogistics.get(server.getServer());
                    if(!logistics.deliver(this))return false;
                    computer.unloadPayload(logistics.payloadMass(this));
                    s.dock(getUUID(),computer.totalMass());StationData.get(server.getServer()).setDirty();
                    serviceSeconds+=1;
                }else serviceSeconds+=dt;
                if(serviceSeconds>=30)returnAutomatically(server,s);
            }
            return false;
        }
        if(computer.altitude()>15_000&&computer.verticalSpeed()>0&&level().dimension().equals(home))prepare(route.target());
        if(computer.altitude()<180_000&&computer.verticalSpeed()<0&&!level().dimension().equals(home))prepare(home);
        if(computer.altitude()>95_000&&computer.verticalSpeed()>0&&level().dimension().equals(home)&&!prepared(route.target()))return waitForPreparation();
        if(computer.altitude()<105_000&&computer.verticalSpeed()<0&&!level().dimension().equals(home)&&!prepared(home))return waitForPreparation();
        int oldMask=mask();var oldPhase=computer.phase();computer.step(dt);
        if((oldMask&~mask())!=0)release(oldMask&~mask());
        if(oldPhase!=computer.phase()){
            LogUtils.getLogger().info("ASTRA_HV_PHASE mission={} vehicle={} phase={} elapsed={} altitude={} used={} energy={}",mission,vehicle(),computer.phase(),computer.snapshot().elapsed(),computer.altitude(),computer.usedPropellant(),computer.energyUsed());
            if(computer.phase()==HvFlightComputer.Phase.IGNITION||computer.phase()==HvFlightComputer.Phase.ASCENT2)level().playSound(null,blockPosition(),RocketSounds.IGNITION.get(),SoundSource.NEUTRAL,2,.9f);
        }
        boolean ascending=level().dimension().equals(home)&&computer.altitude()>=100_000;
        boolean descending=!level().dimension().equals(home)&&computer.altitude()<100_000;
        if(ascending||descending){
            ResourceKey<Level> target=ascending?route.target():home;
            Vec3 position=scenePosition(target);ServerLevel destination=server.getServer().getLevel(target);
            if(destination==null){computer.fail("destination_missing");finishUpdate();return false;}
            Vec3 velocity=position.subtract(position());
            Entity moved=vehicle()==HvVehicle.C20?SpaceTransit.move(this,destination,position):changeDimension(destination,new ITeleporter(){
                @Override public PortalInfo getPortalInfo(Entity entity,ServerLevel level,Function<ServerLevel,PortalInfo> fallback){return new PortalInfo(position,velocity,getYRot(),0);}
                @Override public boolean isVanilla(){return false;}
                @Override public boolean playTeleportSound(net.minecraft.server.level.ServerPlayer player,ServerLevel a,ServerLevel b){return false;}
            });
            if(moved instanceof HvRocketEntity next){next.transfers++;next.setPos(position);next.keepTickets();next.synchronize();HvProgramData.get(server.getServer()).update(next);}
            else {computer.fail("dimension_handoff_failed");finishUpdate();}
            return false;
        }
        Vec3 next=scenePosition(level().dimension());setDeltaMovement(next.subtract(position()));setPos(next);finishUpdate();return !computer.terminal();
    }
    private void returnAutomatically(ServerLevel level,StationData.Station station){
        if(!computer.returnFromOrbit())return;
        station.undock(getUUID());StationData.get(level.getServer()).setDirty();
        returnAltitude=computer.altitude();docking=0;seatCabin();synchronize();
    }
    private void finishUpdate(){
        if(mission!=null)HvProgramData.get(((ServerLevel)level()).getServer()).update(this);
        if(computer.terminal()){
            releaseTickets();synchronize();
            if(computer.phase()==HvFlightComputer.Phase.FAILED){
                var server=((ServerLevel)level()).getServer();
                StationLogistics.get(server).lost(this);
                if(stationDelivery)StationService.constructionLost(this,server);
                setDeltaMovement(Vec3.ZERO);if(getPassengers().isEmpty())discard();
            }
        }
    }
    private Vec3 orbitBerth(StationData.Station station){
        Vec3 crewBerth=station.berth();
        if(stationDelivery)return crewBerth.add(24,0,0);
        if(missionPurpose.returnsAutomatically())return crewBerth.add(-16,0,0);
        return crewBerth;
    }

    private Vec3 scenePosition(ResourceKey<Level> dimension){
        double h=Math.max(0,computer.altitude()),boundary=Math.max(homeFootY+vehicle().payloadOrigin+100,Config.flightTransitionAltitude);
        double y;
        if(dimension.equals(home)){
            double anchor=computer.payloadReleased()?vehicle().payloadOrigin*Math.min(1,h/5000):vehicle().payloadOrigin;
            y=homeFootY+anchor+h*(boundary-homeFootY-vehicle().payloadOrigin)/100_000;
        }else {var route=flightRoute();y=(route==null?600:route.targetBoundaryY())+(h-100_000)*.005;}
        if(vehicle()==HvVehicle.C20&&!dimension.equals(home)&&level() instanceof ServerLevel server){var s=StationData.get(server.getServer()).station(stationId);if(s!=null){
            // A service craft may be at the outer berth or returning from an aborted approach.
            if(returnAltitude>0)return new Vec3(getX(),s.berth().y+(h-returnAltitude)*.001,getZ());
            return s.approach().add(0,Math.max(0,h-100000)*.0005,0);
        }}
        return new Vec3(homeX,y,homeZ);
    }
    private void prepare(ResourceKey<Level> target){
        if(target.equals(preparing))return;
        ServerLevel destination=((ServerLevel)level()).getServer().getLevel(target);if(destination==null)return;
        preparing=target;preparationStarted=tickCount;Vec3 point=scenePosition(target);ChunkPos center=new ChunkPos(BlockPos.containing(point.x,0,point.z));
        destination.getChunkSource().addRegionTicket(FLIGHT_TICKET,center,2,getUUID());
        HvFlightLeases.prepare(this,target,center);
        var list=new ArrayList<CompletableFuture<?>>();for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)list.add(destination.getChunkSource().getChunkFuture(center.x+x,center.z+z,ChunkStatus.FULL,true));preparation=List.copyOf(list);
    }
    private cn.minerealms.ImmersiveAstra.dimension.FlightRoute flightRoute(){return vehicle()==HvVehicle.C20&&level() instanceof ServerLevel level?PlanetRegistry.route(home,StationService.host(level.getServer())):PlanetRegistry.route(home);}
    private boolean prepared(ResourceKey<Level> target){return target.equals(preparing)&&!preparation.isEmpty()&&preparation.stream().allMatch(f->f.isDone()&&!f.isCompletedExceptionally());}
    private boolean waitForPreparation(){if(tickCount-preparationStarted>600){computer.fail("world_preparation_timeout");finishUpdate();}setDeltaMovement(Vec3.ZERO);synchronize();return false;}
    public void keepTickets(){HvFlightLeases.keep(this);}
    private void releaseTickets(){if(level() instanceof ServerLevel server)HvFlightLeases.release(server.getServer(),mission);}
    private void release(int removed){
        for(int bit=1;bit<=128;bit<<=1)if((removed&bit)!=0){
            HvRocketEntity part=HvEntities.ROCKET.get().create(level());if(part==null)continue;
            part.computer=new HvFlightComputer(vehicle());part.debris=true;part.debrisMask=bit;part.debrisPitch=pitch();part.launchYaw=launchYaw;part.setPos(position());
            part.setDeltaMovement((bit%3-1)*.08,-.05,.04);part.synchronize();level().addFreshEntity(part);
        }
        level().playSound(null,blockPosition(),RocketSounds.SEPARATION.get(),SoundSource.NEUTRAL,1,1);
    }
    private void synchronize(){
        CompoundTag t=new CompoundTag();t.putString("Vehicle",computer.vehicle().name());t.putString("Phase",computer.phase().name());t.putInt("Parts",mask());t.putFloat("Pitch",pitch());t.putFloat("LaunchYaw",visualYaw());t.putDouble("Throttle",debris?0:throttle());t.putDouble("Altitude",computer.altitude());t.putBoolean("Debris",debris);
        t.putDouble("Propellant",computer.propellantRemaining());t.putDouble("Energy",Math.max(0,battery-computer.energyUsed()));t.putBoolean("Loaded",loaded());t.putString("Failure",computer.snapshot().failure());if(owner!=null)t.putUUID("Owner",owner);
        t.putBoolean("StationDelivery",stationDelivery);t.putString("Purpose",missionPurpose.name());t.putInt("Docking",docking);t.putBoolean("Free",free);t.putInt("ExitTicks",exitTicks);t.putDouble("CabinX",cabin.x);t.putDouble("CabinY",cabin.y);t.putDouble("CabinZ",cabin.z);t.putDouble("CabinOxygen",cabinOxygen);if(stationId!=null)t.putUUID("Station",stationId);entityData.set(STATE,t.copy());
    }
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int steps,boolean teleport){interpolation=new Vec3(x,y,z);interpolationSteps=teleport?1:Math.max(1,Math.min(5,steps));}
    @Override public boolean isPickable(){return !debris;}
    @Override public boolean shouldBeSaved(){return !debris&&super.shouldBeSaved();}
    @Override public net.minecraft.world.InteractionResult interact(net.minecraft.world.entity.player.Player p,net.minecraft.world.InteractionHand hand){
        if(hand!=net.minecraft.world.InteractionHand.MAIN_HAND)return net.minecraft.world.InteractionResult.PASS;
        if(!level().isClientSide)board(p);
        return net.minecraft.world.InteractionResult.sidedSuccess(level().isClientSide);
    }
    @Override protected boolean canAddPassenger(Entity passenger){return vehicle()==HvVehicle.C20&&!debris&&!missionPurpose().uncrewed()&&passenger.getUUID().equals(owner)&&getPassengers().isEmpty();}
    @Override protected void positionRider(Entity passenger,MoveFunction move){if(hasPassenger(passenger)){var t=state();Vec3 local=level().isClientSide?new Vec3(t.getDouble("CabinX"),t.getDouble("CabinY"),t.getDouble("CabinZ")):cabin;Vec3 p=localToWorld(local);move.accept(passenger,p.x,p.y,p.z);passenger.fallDistance=0;}}
    @Override public boolean shouldRiderSit(){return !isCabinFree();}
    @Override public boolean isInvulnerableTo(net.minecraft.world.damagesource.DamageSource source){return true;}
    @Override public AABB getBoundingBoxForCulling(){return new AABB(getX()-24,getY()-vehicle().height,getZ()-24,getX()+24,getY()+12,getZ()+24);}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(){return NetworkHooks.getEntitySpawningPacket(this);}
    @Override protected void addAdditionalSaveData(CompoundTag tag){
        tag.putFloat("LaunchYaw",launchYaw);
        if(stationId!=null)tag.putUUID("Station",stationId);tag.putBoolean("StationDelivery",stationDelivery);tag.putInt("Docking",docking);tag.putDouble("CabinOxygen",cabinOxygen);tag.putDouble("ReturnAltitude",returnAltitude);tag.putBoolean("CabinFree",free);tag.putDouble("CabinX",cabin.x);tag.putDouble("CabinY",cabin.y);tag.putDouble("CabinZ",cabin.z);
        tag.putString("MissionPurpose",missionPurpose.name());tag.putDouble("ServiceSeconds",serviceSeconds);tag.putDouble("DockingSeconds",dockingSeconds);
        tag.putInt("HvSchema",1);tag.putString("Flight",JSON.toJson(computer.snapshot()));if(owner!=null)tag.putUUID("Owner",owner);if(mission!=null)tag.putUUID("Mission",mission);tag.putLong("Controller",controller.asLong());tag.putString("Home",home.location().toString());tag.putDouble("HomeX",homeX);tag.putDouble("HomeY",homeFootY);tag.putDouble("HomeZ",homeZ);tag.putInt("Fuel",fuel);tag.putInt("Oxygen",oxygen);tag.putLong("Battery",battery);tag.putString("FuelId",fuelId);tag.putBoolean("Debris",debris);tag.putInt("DebrisMask",debrisMask);tag.putInt("DebrisAge",debrisAge);tag.putInt("Unseen",unseenTicks);tag.putFloat("DebrisPitch",debrisPitch);tag.putInt("Transfers",transfers);
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag){
        try{
            launchYaw=tag.contains("LaunchYaw")?tag.getFloat("LaunchYaw"):180;
            stationId=tag.hasUUID("Station")?tag.getUUID("Station"):null;stationDelivery=tag.getBoolean("StationDelivery");docking=tag.getInt("Docking");cabinOxygen=tag.contains("CabinOxygen")?tag.getDouble("CabinOxygen"):3600;returnAltitude=tag.getDouble("ReturnAltitude");free=tag.getBoolean("CabinFree");if(tag.contains("CabinX"))cabin=new Vec3(tag.getDouble("CabinX"),tag.getDouble("CabinY"),tag.getDouble("CabinZ"));
            missionPurpose=tag.contains("MissionPurpose")?HvMissionPurpose.valueOf(tag.getString("MissionPurpose")):(stationDelivery?HvMissionPurpose.CONSTRUCTION:HvMissionPurpose.CREW);
            serviceSeconds=tag.getDouble("ServiceSeconds");dockingSeconds=tag.getDouble("DockingSeconds");if(!Double.isFinite(serviceSeconds+dockingSeconds)||serviceSeconds<0||dockingSeconds<0)throw new IllegalArgumentException("Invalid service timer");
            if(!free)seatCabin();
            if(!Float.isFinite(launchYaw))throw new IllegalArgumentException("Invalid HV launch bearing");
            if(tag.getInt("HvSchema")!=1||tag.getString("Flight").length()>8192)throw new IllegalArgumentException("Invalid HV entity schema");
            computer=HvFlightComputer.restore(JSON.fromJson(tag.getString("Flight"),HvFlightComputer.Snapshot.class));owner=tag.hasUUID("Owner")?tag.getUUID("Owner"):null;mission=tag.hasUUID("Mission")?tag.getUUID("Mission"):null;controller=BlockPos.of(tag.getLong("Controller"));home=ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(tag.getString("Home")));homeX=tag.getDouble("HomeX");homeFootY=tag.getDouble("HomeY");homeZ=tag.getDouble("HomeZ");fuel=tag.getInt("Fuel");oxygen=tag.getInt("Oxygen");battery=tag.getLong("Battery");fuelId=tag.getString("FuelId");debris=tag.getBoolean("Debris");debrisMask=tag.getInt("DebrisMask");debrisAge=tag.getInt("DebrisAge");unseenTicks=tag.getInt("Unseen");debrisPitch=tag.getFloat("DebrisPitch");transfers=tag.getInt("Transfers");
            if(fuel<0||fuel>fuelCapacity()||oxygen<0||oxygen>oxygenCapacity()||battery<0||battery>vehicle().batteryEu
                    ||!Double.isFinite(homeX+homeFootY+homeZ)
                    ||computer.propulsion().arcane()&&!computer.propulsion().fuelId().equals(fuelId))
                throw new IllegalArgumentException("Invalid HV resource save");
        }catch(RuntimeException error){computer=new HvFlightComputer(HvVehicle.P01);computer.fail("invalid_saved_state");LogUtils.getLogger().error("HV vehicle save rejected",error);}
        synchronize();
    }
}
