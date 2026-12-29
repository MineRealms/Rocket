package cn.minerealms.ImmersiveAstra.hv;

import cn.minerealms.ImmersiveAstra.freight.FreightData;
import cn.minerealms.ImmersiveAstra.freight.VehicleCargoHold;

import cn.minerealms.ImmersiveAstra.Config;
import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import cn.minerealms.ImmersiveAstra.station.*;
import cn.minerealms.ImmersiveAstra.lunar.SpaceTransit;
import cn.minerealms.ImmersiveAstra.station.StationBerths;
import cn.minerealms.ImmersiveAstra.station.StationPassengerPorts;
import cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity;
import net.minecraft.network.chat.Component;
import cn.minerealms.ImmersiveAstra.rocket.CapsuleSafety;
import cn.minerealms.ImmersiveAstra.rocket.RocketSounds;
import com.google.gson.Gson;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import cn.minerealms.ImmersiveAstra.lunar.CrewSeats;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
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
    private static final EntityDataAccessor<org.joml.Vector3f> SEPARATION =
            SynchedEntityData.defineId(HvRocketEntity.class, EntityDataSerializers.VECTOR3);
    private Vec3 previousOffset = Vec3.ZERO, currentOffset = Vec3.ZERO;
    private static final EntityDataAccessor<CompoundTag> STATE=SynchedEntityData.defineId(HvRocketEntity.class,EntityDataSerializers.COMPOUND_TAG);
    private static final Gson JSON=new Gson();
    private HvFlightComputer computer=new HvFlightComputer(HvVehicle.P01);
    private UUID owner,mission;
    private BlockPos controller=BlockPos.ZERO;
    private ResourceKey<Level> home=Level.OVERWORLD;
    private double homeX,homeFootY,homeZ;
    private BlockPos freightDock, freightLanding;
    private int fuel,oxygen;
    private long battery;
    private String fuelId="gtceu:light_fuel";
    private boolean debris;
    // The stage and the vehicle must share a flight clock, including accelerated/held takes.
    private long flightStep;
    // The destination level can still tick in the same server frame.
    private int arrivalTick = Integer.MIN_VALUE;
    private HvRocketEntity separationParent;
    private final List<HvRocketEntity> releasedStages = new ArrayList<>();
    private Vec3 separationKick = Vec3.ZERO;
    private double sceneGravity;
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
    private boolean freight;
    private long mooredAt;
    private final net.minecraftforge.items.ItemStackHandler hold = new net.minecraftforge.items.ItemStackHandler(27);
    private int docking,exitTicks,lastExit=-100;
    private int approachLeg;
    private float approachYaw,approachPitch,clientApproachYaw,clientApproachPitch;
    private boolean clientApproachKnown;
    private double approachSpeed;
    private Vec3 approachForce=Vec3.ZERO, approachTorque=Vec3.ZERO;
    private double cabinOxygen=3600,returnAltitude;
    private Vec3 cabin=new Vec3(0,1.08,-.4),cabinInput=Vec3.ZERO;
    private UUID hatchControl;
    private boolean legacyCollarBerth;
    private int lunarCorridor;
    private Vec3 stationExitStart;
    private net.minecraft.server.level.ServerPlayer passengerTransfer;
    private int passengerTicks;

    private Vec3 passengerPosition(int ticks) {
        Vec3 center = new Vec3(.30, 1.8, 0);
        return ticks < 6 ? PASSENGER_SEAT.lerp(center,ticks/6d)
                : center.lerp(new Vec3(.30,noseOffset().y+state().getDouble("VestibuleDistance"),0),Math.min(1,(ticks-6)/14d));
    }
    private void tickPassengerTransfer(ServerLevel server, StationData.Station station) {
        var passenger = passengerTransfer;
        var feet = passenger.getVehicle() == this && station != null && sealsStationCollar(station)
                ? StationTemplate.crewVestibule(server,station,passenger) : null;
        if (feet!=null && !StationTemplate.hatchClosed(server,station) && passenger.isAlive()) {
            if (++passengerTicks < 20) return;
            SpaceTransit.authorized(passenger::stopRiding);
            passenger.teleportTo(feet.x,feet.y,feet.z);
            passenger.setDeltaMovement(Vec3.ZERO);
            passenger.fallDistance=0;
        }
        finishCrossing();
        if (passenger.getVehicle()==this) positionRider(passenger);
        if (station!=null) StationTemplate.openCrewCollar(server,station,false);
        synchronize();
    }
    private net.minecraft.server.level.ServerPlayer crossingPlayer;
    private void finishCrossing() {
        if (crossingPlayer != null && crossingPlayer.getForcedPose() == net.minecraft.world.entity.Pose.SWIMMING)
            crossingPlayer.setForcedPose(null);
        passengerTransfer = null;
        passengerTicks = 0;
        crossingPlayer = null;
        stationExitStart = null;
    }
    private UUID invitedPassenger;

    private StationBerths.Port reservedPort(ServerLevel level) {
        return StationBerths.get(level.getServer()).port(stationId, getUUID());
    }

    private boolean crewLock(ServerLevel level, StationData.Station station) {
        var port = reservedPort(level);
        return station != null && station.docked.contains(getUUID()) && station.canDock(owner)
                && station.travel == StationData.Travel.IDLE && (port == StationBerths.Port.P1 || port == StationBerths.Port.P2)
                && StationBerths.get(level.getServer()).moored(station.id, getUUID(), port)
                && position().distanceToSqr(orbitBerth(station)) < .01
                && StationPassengerPorts.crewReady(level, station, this, port, stationExitStart != null);
    }

    private boolean secondPort(ServerLevel level) { return reservedPort(level) == StationBerths.Port.P2; }

    private void releaseBerth(ServerLevel level) { StationBerths.get(level.getServer()).release(stationId, getUUID()); }

    @Override public void remove(RemovalReason reason) {
        finishCrossing();
        if (reason.shouldDestroy() && tickCount > 0 && level() instanceof ServerLevel level) {
            releaseBerth(level);
            var station = StationData.get(level.getServer()).station(stationId);
            if (station != null && station.docked.contains(getUUID())) {
                station.undock(getUUID());
                StationData.get(level.getServer()).setDirty();
            }
        }
        super.remove(reason);
    }

    private static final Vec3 PASSENGER_SEAT = HvMeshData.hardpoint(HvVehicle.C20, "c20", "passenger_seat")
            .subtract(0, HvVehicle.C20.payloadOrigin, 0);

    private net.minecraft.server.level.ServerPlayer pilot() {
        for (Entity rider : getPassengers()) {
            if (rider instanceof net.minecraft.server.level.ServerPlayer player && player.getUUID().equals(owner)) return player;
        }
        return null;
    }

    public boolean invitePassenger(net.minecraft.server.level.ServerPlayer actor, UUID guest) {
        if (actor.getVehicle() != this || !actor.getUUID().equals(owner) || owner.equals(guest)
                || missionPurpose != HvMissionPurpose.CREW || !boardingOpen()) return false;
        var station = StationData.get(actor.server).station(stationId);
        if (station == null || !station.canDock(owner) || !station.accessible(guest)) return false;
        if (getPassengers().stream().anyMatch(rider -> !CrewSeats.crew(rider,owner) && !rider.getUUID().equals(owner) && !rider.getUUID().equals(guest))) return false;
        invitedPassenger = guest;
        return true;
    }

    private boolean availableSeat(net.minecraft.world.entity.player.Player player, ServerLevel level) {
        if (getPassengers().stream().filter(e -> e instanceof net.minecraft.world.entity.player.Player).count() >= 2) return false;
        if (player.getUUID().equals(owner)) return pilot() == null;
        var station = StationData.get(level.getServer()).station(stationId);
        return invitedPassenger != null && invitedPassenger.equals(player.getUUID()) && pilot() != null
                && station != null && station.canDock(owner) && station.accessible(player.getUUID());
    }

    public boolean leavePassengerSeat(net.minecraft.server.level.ServerPlayer player) {
        if (player.getVehicle() != this || owner.equals(player.getUUID()) || !boardingOpen()) return false;
        var level = player.serverLevel();
        var station = StationData.get(player.server).station(stationId);
        if (docked() && (!crewLock(level, station) || !station.accessible(player.getUUID()))) return false;
        if (docked() && axialBerth()) {
            if (exitTicks != 0 || passengerTransfer != null || station == null || !sealsStationCollar(station)
                    || StationTemplate.crewVestibule(level,station,player)==null
                    || !StationTemplate.openCrewCollar(level,station,true)) return false;
            passengerTransfer = player;
            if (player.getForcedPose()==null) {
                crossingPlayer=player;
                player.setForcedPose(net.minecraft.world.entity.Pose.SWIMMING);
            }
            synchronize();
            return true;
        }
        Vec3 exit = docked() && station.stacked() ? StationPassengerPorts.transfer(level, station, player, secondPort(level)) : egressPosition();
        if (exit == null || !CapsuleSafety.clearExit(level, player, exit, true)) return false;
        SpaceTransit.authorized(player::stopRiding);
        player.teleportTo(exit.x, exit.y, exit.z);
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        return true;
    }

    public HvRocketEntity(EntityType<? extends HvRocketEntity> type,Level level){super(type,level);noPhysics=true;setNoGravity(true);}
    @Override protected void defineSynchedData(){
        entityData.define(STATE,new CompoundTag());
        entityData.define(SEPARATION,new org.joml.Vector3f());
    }

    // A freshly tracked stage has no interpolation history. Draw relative to the same
    // interpolated parent until both network tracks converge, then fade to free flight.
    public Vec3 separationCorrection(float partial) {
        if (!isDebris() || tickCount >= 36 || !state().contains("Source")) return Vec3.ZERO;
        if (!(level().getEntity(state().getInt("Source")) instanceof HvRocketEntity carrier)
                || carrier.isRemoved() || carrier.isDebris()) return Vec3.ZERO;
        Vec3 desired = carrier.getPosition(partial).add(previousOffset.lerp(currentOffset,partial));
        return desired.subtract(getPosition(partial)).scale(Mth.clamp((36-tickCount-partial)/12d,0,1));
    }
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
    public Vec3 hatchPosition(){if(axialBerth())return localToWorld(noseOffset());return localToWorld(HvMeshData.hardpoint(HvVehicle.C20,"c20","hatch_center").add(0,-vehicle().payloadOrigin,0)).add(0,-.35,0);}
    public boolean board(net.minecraft.world.entity.player.Player player){
        if(!(level() instanceof ServerLevel server)||!boardingOpen()||!player.isAlive()||player.isSpectator()||player.level()!=level()||!availableSeat(player,server)||player.isPassenger()||player.distanceToSqr(hatchPosition())>25)return false;
        if(docking==3){
            var station=crewDockingStation(server);
            if(!crewLock(server, station) || !station.accessible(player.getUUID()))return false;
        }
        if(!player.startRiding(this,true))return false;if(player.getUUID().equals(owner))seatCabin();synchronize();return true;
    }

    public boolean boardFromStation(net.minecraft.world.entity.player.Player player, StationData.Station station) {
        if (!(level() instanceof ServerLevel level) || !docked() || !boardingOpen() || !station.id.equals(stationId)
                || !availableSeat(player,level) || !crewLock(level, station) || !player.isAlive() || player.isSpectator() || player.isPassenger()
                || player.distanceToSqr(Vec3.atCenterOf(station.core())) > 16
                || StationPassengerPorts.transfer(level, station, player, secondPort(level)) == null || !player.startRiding(this, true)) return false;
        if (player.getUUID().equals(owner)) seatCabin();
        synchronize();
        return true;
    }
    private void ensureHatch(){
        if(!(level() instanceof ServerLevel server)||!boardingOpen()||tickCount%20!=0||hatchControl!=null&&server.getEntity(hatchControl)!=null)return;
        var control=HvEntities.CONTROL.get().create(server);if(control==null)return;control.configure(this,3);if(server.addFreshEntity(control))hatchControl=control.getUUID();
    }
    public Vec3 localToWorld(Vec3 local){var v=new org.joml.Vector3f((float)local.x,(float)local.y,(float)local.z);visualRotation().transform(v);return position().add(v.x,v.y,v.z);}
    public Vec3 renderLocalToWorld(Vec3 local,float partial){Vec3 point=localToWorld(local);return point.add(net.minecraft.util.Mth.lerp(partial,xo,getX())-getX(),net.minecraft.util.Mth.lerp(partial,yo,getY())-getY(),net.minecraft.util.Mth.lerp(partial,zo,getZ())-getZ());}
    public Vec3 renderEye(float partial, Entity viewer) {
        var t = state();
        var seat = t.hasUUID("Owner") && t.getUUID("Owner").equals(viewer.getUUID())
                ? new Vec3(t.getDouble("CabinX"), t.getDouble("CabinY"), t.getDouble("CabinZ")) : PASSENGER_SEAT;
        if (t.getInt("PassengerCrossing")>0 && !viewer.getUUID().equals(t.hasUUID("Owner") ? t.getUUID("Owner") : null)) {
            int progress=t.getInt("PassengerCrossing");
            double blend=Math.min(1,progress/6d);
            return renderLocalToWorld(passengerPosition(progress).add(-.30*blend,1.50*(1-blend),0),partial);
        }
        if (t.getBoolean("AxialBerth") && t.getInt("ExitTicks") >= 40 && viewer.getUUID().equals(t.hasUUID("Owner") ? t.getUUID("Owner") : null)) {
            double blend = Math.min(1,(t.getInt("ExitTicks")-40)/6d);
            return renderLocalToWorld(seat.add(-.30*blend,1.50*(1-blend),0), partial);
        }
        return renderLocalToWorld(seat.add(0, 1.5, 0), partial);
    }
    public boolean configureStation(UUID actor,UUID id,boolean delivery){
        return configureStation(actor,id,delivery?HvMissionPurpose.CONSTRUCTION:HvMissionPurpose.CREW);
    }
    public boolean configureStation(UUID actor,UUID id,HvMissionPurpose purpose){
        if(!(level() instanceof ServerLevel level)||!vehicle().orbitalDelivery()||computer.phase()!=HvFlightComputer.Phase.PAD||!Objects.equals(owner,actor))return false;
        var s=StationData.get(level.getServer()).station(id);
        if(purpose==null||vehicle()==HvVehicle.H40&&purpose!=HvMissionPurpose.FREIGHT
                ||!StationLogistics.targetAllowed(s,purpose,actor,StationService.launchBody(level.getServer(),home)))return false;
        if (!id.equals(stationId) || purpose != missionPurpose) invitedPassenger = null;
        stationId=id;missionPurpose=purpose;stationDelivery=purpose==HvMissionPurpose.CONSTRUCTION;synchronize();return true;
    }
    public boolean refuel(ServerPlayer actor) {
        var level = actor.serverLevel();
        var station = crewDockingStation(level);
        if (pilot() != actor || !actor.isAlive() || actor.isSpectator() || !docked() || !TankerDepot.FUEL.equals(fuelId) || station == null
                || !station.orbiting("earth") || !station.canAccessCargo(owner) || !station.docked.contains(getUUID())
                || station.energy <= 0 || !crewLock(level, station)
                || !StationBerths.get(actor.server).transferFuel(station.id, getUUID(), computer)) return false;
        station.dock(getUUID(), computer.totalMass());
        StationData.get(actor.server).setDirty();
        synchronize();
        return true;
    }

    public boolean sealsStationCollar(StationData.Station station) {
        if (level() instanceof ServerLevel server
                && (!server.dimension().equals(StationService.host(server.getServer())) || secondPort(server))) return false;
        if (vehicle() != HvVehicle.C20 || missionPurpose() != HvMissionPurpose.CREW || !docked()
                || !station.id.equals(stationId) || !habitableCabin()) return false;
        var localFace = noseOffset();
        return localToWorld(localFace).distanceToSqr(StationTemplate.crewMatingFace(station)) < .012
                && cn.minerealms.ImmersiveAstra.lunar.DockingPose.rotate(visualRotation(), new Vec3(0, 1, 0)).z > .995;
    }

    public boolean pressureHatchOpen() {
        return level().isClientSide ? state().getBoolean("PressureHatch")
                : vehicle() == HvVehicle.C20 && exitTicks >= 40 && tickCount - lastExit <= 10 && safeEgress();
    }

    public boolean lunarTunnelOpen() {
        if (level().isClientSide) return state().getBoolean("LunarTunnelOpen");
        var lander = dockedLander();
        return lander != null && lander.tunnelOpen();
    }

    private LunarCraftEntity dockedLander() {
        if (!(level() instanceof ServerLevel level) || stationId == null || !docked()) return null;
        var room = StationData.get(level.getServer()).station(stationId);
        return room != null && room.lander != null && level.getEntity(room.lander) instanceof LunarCraftEntity lander
                && lander.hardDockedTo(getUUID()) ? lander : null;
    }

    public boolean lunarPortOccupied() {
        if(level().isClientSide)return state().getBoolean("LunarPort");
        return dockedLander() != null;
    }

    public boolean mayUseLunarTunnel(net.minecraft.server.level.ServerPlayer actor) {
        return actor.getVehicle()==this && actor.getUUID().equals(owner) && lunarPortOccupied()
                && free && lunarCorridor == 0 && Math.hypot(cabin.x, cabin.z) < .85;
    }

    public boolean canReceiveLanderPilot(net.minecraft.server.level.ServerPlayer actor) {
        return level()==actor.level() && actor.isAlive() && owner.equals(actor.getUUID())
                && lunarPortOccupied() && availableSeat(actor, actor.serverLevel());
    }

    public boolean receiveLanderPilot(net.minecraft.server.level.ServerPlayer actor) {
        if (!canReceiveLanderPilot(actor) || !actor.startRiding(this,true))return false;
        lunarCorridor = 45;
        setLunarCorridorPosition(1);
        free=true;
        cabinInput=Vec3.ZERO;
        exitTicks=0;
        lastExit=-100;
        synchronize();
        return true;
    }

    public void setLunarCorridorPosition(double progress) {
        var face = cn.minerealms.ImmersiveAstra.lunar.LunarCarrierPort.matingSurface()
                .add(0, -vehicle().payloadOrigin - 1.5, 0);
        cabin = new Vec3(0, .33, 0).lerp(face, progress);
    }

    public boolean crewAction(net.minecraft.world.entity.player.Player actor,int action){
        if(!(level() instanceof ServerLevel level)||vehicle()!=HvVehicle.C20||actor.getVehicle()!=this||!actor.getUUID().equals(owner)||lunarCorridor>0)return false;
        if(action==1&&computer.phase()==HvFlightComputer.Phase.PAD&&!stationDelivery&&!free){
            var machine=com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level,controller);
            return machine instanceof cn.minerealms.ImmersiveAstra.hv.gt.HvGroundMachine pad&&pad.craft()==this&&pad.action("launch",owner);
        }
        if ((action==2 || action==3 || action==4) && (stationExitStart!=null || passengerTransfer!=null))return false;
        if(action==2&&canExitCabin()){free=!free;cabin=free?new Vec3(0,.33,0):new Vec3(0,1.08,-.4);synchronize();return true;}
        if (action == 5 && actor instanceof net.minecraft.server.level.ServerPlayer player)
            return openFreightHold(player, false);
        if(action==4&&actor instanceof net.minecraft.server.level.ServerPlayer player && mayUseLunarTunnel(player)){
            var room=StationData.get(level.getServer()).station(stationId);
            return room!=null&&room.lander!=null&&level.getEntity(room.lander) instanceof LunarCraftEntity lander
                    && lander.transferFromCarrier(player,this);
        }
        if(action==3&&docking==3){var s=StationData.get(level.getServer()).station(stationId);if(s==null||!s.orbiting(StationService.launchBody(level.getServer(),home))||pilot()!=actor)return false;
            if (s.lander != null && level.getEntity(s.lander) instanceof LunarCraftEntity lander
                    && !lander.separateCarrier(this)) {
                actor.displayClientMessage(Component.translatable("immersiveastra.lunar.carrier.separating"),true);
                return false;
            }
            if (s.stacked() && sealsStationCollar(s) && !StationTemplate.openCrewCollar(level,s,false)) return false;
            if (missionPurpose.returnsAutomatically() && !freightBerthReady(level, s, true)) return false;
            double luggage = luggageMass();
            double payload = vehicle().payloadMass + luggage + HvCargo.CREW_MASS * getPassengers().size();
            if (luggage > HvCargo.C20_LUGGAGE || payload > HvCargo.limit(vehicle()) || !computer.hasReturnReserve(payload)) {
                actor.displayClientMessage(Component.translatable("immersiveastra.lunar.cargo.c20_reserve"), true);
                return false;
            }
            computer.setOrbitalCargo(payload);
            if(!computer.returnFromOrbit())return false;s.undock(getUUID());releaseBerth(level);StationData.get(level.getServer()).setDirty();returnAltitude=computer.altitude();docking=0;seatCabin();synchronize();return true;}
        return false;
    }
    public void crewControl(net.minecraft.server.level.ServerPlayer actor,int action,float x,float z,boolean exit){
        if (actor.getVehicle() != this) return;
        if (!actor.getUUID().equals(owner)) {
            if (exit) leavePassengerSeat(actor);
            return;
        }
        crewAction(actor,action);
        cabinInput=new Vec3(Float.isFinite(x)?Math.max(-1,Math.min(1,x)):0,0,Float.isFinite(z)?Math.max(-1,Math.min(1,z)):0);
        if(exit&&safeEgress())lastExit=tickCount;else lastExit=-100;
    }
    private boolean canExitCabin(){return docking==3||computer.phase()==HvFlightComputer.Phase.PAD||computer.phase()==HvFlightComputer.Phase.LANDED||computer.phase()==HvFlightComputer.Phase.FAILED;}
    private Vec3 egressPosition(){
        // Clear the fitted bridge top, which extends slightly above the authored surface.
        return localToWorld(HvMeshData.hardpoint(HvVehicle.C20,"c20","hatch_outside").add(0,.25-vehicle().payloadOrigin,0));
    }

    private Vec3 egressDestination(ServerLevel level, net.minecraft.world.entity.player.Player player) {
        var station = crewDockingStation(level);
        return docking == 3 && station != null && station.stacked()
                ? secondPort(level) ? StationPassengerPorts.transfer(level, station, player, true)
                    : StationTemplate.crewVestibule(level, station, player) : egressPosition();
    }
    private boolean safeEgress(){
        if(passengerTransfer!=null||!free||!canExitCabin()||stationExitStart==null&&cabin.distanceTo(new Vec3(axialBerth()?0:1.7,.33,0))>=1.5
                ||!(level() instanceof ServerLevel server)||pilot()==null)return false;
        var player=pilot();
        Vec3 exit=egressDestination(server, player);
        if (exit == null) return false;
        boolean requireSupport=computer.phase()==HvFlightComputer.Phase.PAD||computer.phase()==HvFlightComputer.Phase.LANDED;
        if(docking==3){
            var station=crewDockingStation(server);
            if(station==null)return false;
            if(!station.isElevator()){
                if(!crewLock(server, station) || !secondPort(server)&&!StationTemplate.supportsDockExit(server,station,exit))return false;
                requireSupport=true;
            }
        }
        return CapsuleSafety.clearExit(server,player,exit,requireSupport);
    }

    private StationData.Station crewDockingStation(ServerLevel level){
        if(docking==0||missionPurpose!=HvMissionPurpose.CREW
                || !level.dimension().equals(StationService.host(level.getServer())))return null;
        var station=StationData.get(level.getServer()).station(stationId);
        return station!=null&&station.canDock(owner)?station:null;
    }

    private static boolean freightBerthReady(ServerLevel level, StationData.Station station, boolean secure) {
        if (station.stacked()) return StationTemplate.matches(level, station);
        var lock = cn.minerealms.ImmersiveAstra.station.airlock.StationPorts.dockingAirlock(level, station);
        return lock != null && (!secure || lock.secureForDeparture());
    }

    private static Vec3 noseOffset() {
        return HvMeshData.hardpoint(HvVehicle.C20, "c20", "dock").subtract(0, HvVehicle.C20.payloadOrigin, 0);
    }
    public static Vec3 crewNoseBerth(StationData.Station station) {
        return StationTemplate.crewMatingFace(station).subtract(0, 0, noseOffset().y);
    }
    public boolean axialBerth() {
        if (level().isClientSide) return state().getBoolean("AxialBerth");
        if (docking == 0 || vehicle() != HvVehicle.C20 || legacyCollarBerth || !(level() instanceof ServerLevel server)) return false;
        var room = crewDockingStation(server);
        return room != null && room.stacked() && !secondPort(server);
    }
    private float berthYaw(){
        if(!(level() instanceof ServerLevel server))return launchYaw;
        if (vehicle() == HvVehicle.H40) return 180;
        var station=crewDockingStation(server);
        // At pitch 90 the local +Y docking axis points into the north collar.
        return station != null && station.stacked() && missionPurpose == HvMissionPurpose.CREW && !legacyCollarBerth ? 270
                : station != null && !station.isElevator() ? 180 : launchYaw;
    }
    private void seatCabin(){finishCrossing();free=false;cabin=new Vec3(0,1.08,-.4);cabinInput=Vec3.ZERO;exitTicks=0;lastExit=-100;}
    public BlockPos controller(){return controller;}
    public BlockPos freightDock() { return freightDock; }

    public void selectFreightDock(BlockPos dock, BlockPos landing) {
        if (missionPurpose == HvMissionPurpose.FREIGHT && vehicle().orbitalDelivery()
                && computer.phase() == HvFlightComputer.Phase.ORBIT) {
            freightDock = dock.immutable();
            freightLanding = landing.immutable();
        }
    }

    public boolean landedAtFreightDock() {
        return freightDock != null && freightLanding != null && returnAltitude > 0
                && missionPurpose == HvMissionPurpose.FREIGHT && computer.phase() == HvFlightComputer.Phase.LANDED
                && level().dimension().equals(home)
                && position().distanceToSqr(Vec3.atBottomCenterOf(freightLanding)) < 1;
    }
    public boolean isDebris(){return level().isClientSide?state().getBoolean("Debris"):debris;}
    public HvVehicle vehicle(){return level().isClientSide?HvVehicle.valueOf(state().getString("Vehicle")):computer.vehicle();}
    public CompoundTag state(){CompoundTag t=entityData.get(STATE);if(!t.contains("Vehicle")){t=t.copy();t.putString("Vehicle","P01");t.putString("Phase","PAD");}return t;}
    public int parts(){return level().isClientSide?state().getInt("Parts"):mask();}
    public float visualPitch(){return level().isClientSide?(clientApproachKnown?clientApproachPitch:state().getFloat("Pitch")):pitch();}
    public org.joml.Quaternionf visualRotation(){
        float yaw=level().isClientSide?(clientApproachKnown?clientApproachYaw:state().getFloat("LaunchYaw")):visualYaw();
        return new org.joml.Quaternionf().rotationY((float)Math.toRadians(180-yaw)).rotateZ((float)Math.toRadians(-visualPitch()));
    }
    public Vec3 dockingForce(){var t=state();return new Vec3(t.getDouble("ApproachForceX"),t.getDouble("ApproachForceY"),t.getDouble("ApproachForceZ"));}
    public Vec3 dockingTorque(){var t=state();return new Vec3(t.getDouble("ApproachTorqueX"),t.getDouble("ApproachTorqueY"),t.getDouble("ApproachTorqueZ"));}
    public double throttle(){return level().isClientSide?state().getDouble("Throttle"):computer.thrust()/Math.max(1,computer.propulsion().firstStageThrust(computer.vehicle()));}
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
        if(!(level() instanceof ServerLevel server)||!Objects.equals(owner,actor)||debris||!loaded()||computer.phase()!=HvFlightComputer.Phase.PAD)return false;
        String body = StationService.launchBody(server.getServer(), home);
        if (body == null || !body.equals("earth") && !vehicle().orbitalDelivery()) return false;
        // Recheck the physical pad at ignition, even for LP-0/LP-1. A block can
        // disappear after the countdown started but before GT invalidates its cached state.
        var ground = com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(server, controller);
        if (!(ground instanceof cn.minerealms.ImmersiveAstra.hv.gt.HvGroundMachine pad)
                || !pad.launchPad() || pad.vehicle() != vehicle() || pad.craft() != this
                || !pad.isFormed() || !pad.checkPatternWithLock() || !pad.isFormed()
                || vehicle().orbitalDelivery() && (pad.pad() == null || !pad.pad().launchReady())) return false;
        var data=HvProgramData.get(server.getServer());if(!data.mayLaunch(actor,vehicle()))return false;
        if(computer.propulsion().arcane()&&(!ArcaneContent.enabled(computer.propulsion())||!data.progress(actor).orbital
                ||!computer.propulsion().fuelId().equals(fuelId)||!getPassengers().isEmpty()))return false;
        if(vehicle().orbitalDelivery()){var s=StationData.get(server.getServer()).station(stationId);
            if(!StationLogistics.targetAllowed(s,missionPurpose,actor,body)||stationDelivery&&!StationService.hasPreparedConstruction(s,getUUID()))return false;
            if(missionPurpose.uncrewed()&&(!getPassengers().isEmpty() || hasLuggage()))return false;
            if(vehicle()!=HvVehicle.H40 && missionPurpose.returnsAutomatically()
                    && StationService.hasStandardServiceFlight(server.getServer(),stationId,getUUID()))return false;
            if(!missionPurpose.uncrewed()&&(!data.mayCrew(actor)||free||pilot()==null||!pilot().isAlive()
                    ||getPassengers().stream().anyMatch(rider -> !CrewSeats.crew(rider,owner) && !owner.equals(rider.getUUID())
                        && (!rider.getUUID().equals(invitedPassenger) || !s.accessible(rider.getUUID())) )))return false;
            if(missionPurpose.logistics()&&!StationLogistics.get(server.getServer()).prepared(this))return false;
            if(missionPurpose==HvMissionPurpose.FREIGHT&&!FreightData.get(server.getServer()).permitsLaunch(server.getServer(),this))return false;
        }
        var route=flightRoute();if(route==null||!route.targetEnv().orbitLike())return false;
        if(vehicle().orbitalDelivery()){
            double payload=vehicle().payloadMass;
            if(stationDelivery)payload=StationService.constructionPayload(StationData.get(server.getServer()).station(stationId));
            else if(missionPurpose.logistics())payload=StationLogistics.get(server.getServer()).payloadMass(this);
            else if(missionPurpose==HvMissionPurpose.FREIGHT)payload=FreightData.get(server.getServer()).launchPayload(this);
            else if (missionPurpose == HvMissionPurpose.CREW) {
                double luggage = luggageMass();
                if (luggage > HvCargo.C20_LUGGAGE) {
                    pilot().displayClientMessage(Component.translatable("immersiveastra.cargo.overweight", (int)HvCargo.C20_LUGGAGE), true);
                    return false;
                }
                payload += luggage + HvCargo.CREW_MASS * getPassengers().size();
            }
            if(payload>HvCargo.limit(vehicle()))return false;
            computer.loadPayload(payload);
        }
        if (vehicle() == HvVehicle.L10 && L10Relays.loaded(this))
            computer.loadPayload(vehicle().payloadMass + HvCargo.L10_RELAY_MASS);
        if (!data.capacity()) return false;
        if (vehicle().orbitalDelivery() && !stationDelivery) {
            var station = StationData.get(server.getServer()).station(stationId);
            var port = missionPurpose == HvMissionPurpose.CREW ? StationPassengerPorts.reserve(server, station, this)
                    : StationBerths.get(server.getServer()).reserve(stationId, getUUID(), vehicle() == HvVehicle.H40 ? StationBerths.Port.H1 : StationBerths.Port.F1);
            if (port == null) {
                if (pilot() != null) pilot().displayClientMessage(Component.translatable("immersiveastra.berth.unavailable"), true);
                return false;
            }
            if (pilot() != null) pilot().displayClientMessage(Component.translatable("immersiveastra.berth.reserved", port.name()), true);
        }
        if(mission==null)mission=data.create(owner,getUUID(),vehicle(),home,controller).id;
        boolean begun=computer.begin();
        if (!begun) releaseBerth(server);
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
            releaseBerth(level);
            StationLogistics.get(level.getServer()).held(this);
            if(missionPurpose==HvMissionPurpose.FREIGHT)FreightData.get(level.getServer()).held(this);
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
    private float visualYaw(){return docking==1?approachYaw:docking>1?berthYaw():launchYaw;}
    private float pitch(){
        if(debris)return debrisPitch;
        if(docking==1)return approachPitch;
        if(docking>1 && axialBerth())return 90;
        if(docking>1||computer.payloadReleased())return 0;
        return (float)(computer.phase()==HvFlightComputer.Phase.DEORBIT?-90:computer.pitchDegrees());
    }

    private void advanceDebrisTo(long until) {
        while (flightStep < until && debrisAge < 3600) {
            flightStep++;
            // Brief separation motor burn, then ballistic coast. Scene Y is compressed.
            Vec3 v = getDeltaMovement().add(0, -sceneGravity, 0);
            if (debrisAge < 16) v = v.add(separationKick.scale((16 - debrisAge) / 136d));
            setDeltaMovement(v);
            setPos(position().add(v));
            debrisAge++;
        }
        if (separationParent != null && tickCount <= 36)
            entityData.set(SEPARATION, position().subtract(separationParent.position()).toVector3f());
    }

    @Override public void tick(){
        super.tick();
        if(level().isClientSide){
            if(interpolationSteps>0)setPos(position().add(interpolation.subtract(position()).scale(1d/interpolationSteps--)));
            var data=state();
            if (data.getBoolean("Debris") && tickCount <= 36) {
                previousOffset = currentOffset;
                var shift = entityData.get(SEPARATION);
                currentOffset = new Vec3(shift.x,shift.y,shift.z);
                if (tickCount==1) previousOffset=currentOffset;
            }
            float yaw=data.getFloat("VisualYaw"), pitch=data.getFloat("Pitch");
            if(clientApproachKnown&&data.getInt("Docking")>0){
                clientApproachYaw=Mth.rotLerp(.32f,clientApproachYaw,yaw);
                clientApproachPitch=Mth.lerp(.32f,clientApproachPitch,pitch);
            }else if(clientApproachKnown && !isDebris() && vehicle()==HvVehicle.C20
                    && data.getString("Phase").equals("ASCENT2")) {
                clientApproachYaw=yaw;
                clientApproachPitch=Mth.approach(clientApproachPitch,pitch,1.35f);
            }else{clientApproachYaw=yaw;clientApproachPitch=pitch;}
            clientApproachKnown=data.contains("VisualYaw");
            HvMeshData.rocket(this);return;
        }
        ensureHatch();
        if(debris){
            if (separationParent != null && (separationParent.isRemoved() || separationParent.level() != level()
                    || separationParent.computer.terminal() || separationParent.docking != 0 || debrisAge > 300))
                separationParent = null;
            advanceDebrisTo(separationParent == null ? flightStep + 1 : separationParent.flightStep);
            if(tickCount%20==0){boolean seen=level().getNearestPlayer(this,256)!=null;unseenTicks=seen?0:unseenTicks+20;}
            if(unseenTicks>=600||debrisAge>=3600||getY()<level().getMinBuildHeight()-32)discard();HvMeshData.rocket(this);return;
        }
        if(vehicle()==HvVehicle.C20){
            if (lunarCorridor > 0) setLunarCorridorPosition(--lunarCorridor / 45d);
            else if(free && stationExitStart==null && (dockedLander() == null || !dockedLander().carrierCrossing())){cabin=cabin.add(cabinInput.scale(.08));cabin=new Vec3(Math.max(-1.4,Math.min(1.8,cabin.x)),.33,Math.max(-1.1,Math.min(1.1,cabin.z)));}
            if(!getPassengers().isEmpty())cabinOxygen=Math.max(0,cabinOxygen-.001*getPassengers().size());
            var server = (ServerLevel) level();
            var station = crewDockingStation(server);
            boolean collar = station != null && station.stacked() && docking == 3 && !secondPort(server);
            if(passengerTransfer!=null)tickPassengerTransfer(server,station);
            else if(tickCount-lastExit<=10&&safeEgress()){
                exitTicks++;
                if (collar && exitTicks == 40) {
                    if (!sealsStationCollar(station) || !StationTemplate.openCrewCollar(server, station, true)) exitTicks=39;
                    else stationExitStart=cabin;
                }
                if (stationExitStart!=null && pilot()!=null) {
                    var feet=egressDestination(server,pilot());
                    if (feet!=null) {
                        var end=cn.minerealms.ImmersiveAstra.lunar.DockingPose.rotate(visualRotation().conjugate(),feet.subtract(position()));
                        // Local +X points down once pitched. Centre a swimming player's 0.6 m box
                        // inside the collar, and stand up only after clearing the far lip.
                        var axis = new Vec3(.30, 1.8, 0);
                        cabin = exitTicks < 46 ? stationExitStart.lerp(axis,(exitTicks-40)/6d)
                                : axis.lerp(new Vec3(.30,end.y,0), Math.min(1,(exitTicks-46)/14d));
                        if (pilot().getForcedPose()==null) {
                            crossingPlayer = pilot();
                            crossingPlayer.setForcedPose(net.minecraft.world.entity.Pose.SWIMMING);
                        }
                    }
                }
                if(exitTicks>=60&&pilot()!=null){
                    var p=pilot();Vec3 exit=egressDestination(server,p);
                    if(exit!=null){
                        if (stationExitStart != null) positionRider(p);
                        SpaceTransit.authorized(p::stopRiding);
                        if (stationExitStart != null) p.setPos(exit);
                        p.teleportTo(exit.x,exit.y,exit.z);
                        p.setDeltaMovement(Vec3.ZERO);p.fallDistance=0;free=false;
                    }
                    if (collar) StationTemplate.openCrewCollar(server, station, false);
                    finishCrossing();
                    exitTicks=0;lastExit=-100;
                }
            } else if (exitTicks > 0) {
                if (stationExitStart!=null) cabin=stationExitStart;
                finishCrossing();
                if (collar && exitTicks >= 40) StationTemplate.openCrewCollar(server, station, false);
                exitTicks=0;
            }
        }
        // Prime the inactive client level only in the last stretch of a ticketed crossing.
        if (vehicle().orbitalDelivery() && preparing!=null && prepared(preparing)
                && !preparing.equals(level().dimension()) && tickCount%5==0 && !getPassengers().isEmpty()
                && Math.abs(computer.altitude()-100000)<9000 && level() instanceof ServerLevel host) {
            var destination=host.getServer().getLevel(preparing);
            if(destination!=null) {
                var arrival=scenePosition(preparing);
                for (var rider:getPassengers()) if(rider instanceof net.minecraft.server.level.ServerPlayer player)
                    cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.prepareCarrierView(player,destination,arrival);
            }
        }
        int steps=arrivalTick==((ServerLevel)level()).getServer().getTickCount()?0:HvEntities.flightSteps.applyAsInt(this);
        for(int i=0;i<steps&&!isRemoved();i++)if(!advance(.05))break;
        // New entities do not tick until the next world tick. Finish the remaining
        // substeps now so the spawn packet and the carrier describe the same instant.
        for (HvRocketEntity part : releasedStages) {
            part.advanceDebrisTo(flightStep);
            part.level().addFreshEntity(part);
        }
        releasedStages.clear();
        if(isRemoved())return;
        if(tickCount%4==0)freightLandingEffects((ServerLevel)level());
        if(tickCount%5==0 || passengerTransfer!=null || stationExitStart!=null || lunarCorridor>0 || dockedLander()!=null&&dockedLander().carrierCrossing())synchronize();
        if(tickCount%20==0&&mission!=null){keepTickets();HvProgramData.get(((ServerLevel)level()).getServer()).update(this);}
        if(!isRemoved())HvMeshData.rocket(this);
    }
    private boolean advance(double dt){
        if(computer.phase()==HvFlightComputer.Phase.PAD||computer.terminal())return false;
        ServerLevel server=(ServerLevel)level();
        if (missionPurpose == HvMissionPurpose.FREIGHT
                && (computer.phase() == HvFlightComputer.Phase.COUNTDOWN || computer.phase() == HvFlightComputer.Phase.IGNITION)
                && !FreightData.get(server.getServer()).permitsDeparture(server.getServer(), this)) {
            hold();
            return false;
        }
        boolean preflight = computer.phase() == HvFlightComputer.Phase.COUNTDOWN
                || computer.phase() == HvFlightComputer.Phase.IGNITION;
        if (preflight) {
            var machine = com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(server, controller);
            if (!(machine instanceof cn.minerealms.ImmersiveAstra.hv.gt.HvGroundMachine pad)
                    || !pad.isFormed() || pad.craft() != this || !pad.launchPad() || pad.vehicle() != vehicle()
                    || !pad.clearAirspace()) {
                hold();
                return false;
            }
        }
        if (preflight && missionPurpose == HvMissionPurpose.TANKER
                && !StationLogistics.targetAllowed(StationData.get(server.getServer()).station(stationId), missionPurpose, owner)) {
            hold();
            return false;
        }
        // P-01 and L-10 have no station or pilot, even though legacy saves default Purpose to CREW.
        if (vehicle() == HvVehicle.C20 && missionPurpose == HvMissionPurpose.CREW && preflight) {
            var station = StationData.get(server.getServer()).station(stationId);
            if (pilot() == null || station == null || !station.canDock(owner)
                    || getPassengers().stream().anyMatch(rider -> !station.accessible(CrewSeats.crew(rider,owner) ? owner : rider.getUUID()))) {
                hold();
                return false;
            }
        }
        var route=flightRoute();
        if(route==null){computer.fail("route_missing");finishUpdate();return false;}
        if (vehicle() == HvVehicle.L10 && computer.phase() == HvFlightComputer.Phase.ORBIT
                && computer.verifiedOrbit() && transfers > 0 && L10Relays.deploy(this, owner, controller))
            computer.unloadPayload(vehicle().payloadMass);
        if(vehicle().orbitalDelivery()&&computer.phase()==HvFlightComputer.Phase.ORBIT){
            if (vehicle() == HvVehicle.C20 && missionPurpose == HvMissionPurpose.CREW)
                StationBerths.get(server.getServer()).replayRefill(stationId, getUUID(), computer);
            var s=StationData.get(server.getServer()).station(stationId);if(s==null){computer.fail("station_missing");finishUpdate();return false;}
            // A saved approach may have started in a different orbit. Acquire the actual berth only after the handoff.
            var stationHost = StationService.host(server.getServer());
            if (!server.dimension().equals(stationHost)) {
                var destination = server.getServer().getLevel(stationHost);
                if (destination == null) {computer.fail("destination_missing");finishUpdate();return false;}
                Vec3 arrival = orbitApproach(server, s, computer.altitude());
                prepare(stationHost, arrival);
                if (!prepared(stationHost)) return waitForPreparation();
                if (SpaceTransit.move(this, destination, arrival) instanceof HvRocketEntity next) {
                    s.undock(getUUID());
                    StationData.get(server.getServer()).setDirty();
                    next.docking = 0;
                    next.dockingSeconds = 0;
                    next.returnAltitude = 0;
                    next.arrivalTick=server.getServer().getTickCount();next.transfers++;
                    next.keepTickets();
                    next.synchronize();
                    HvProgramData.get(server.getServer()).update(next);
                } else {
                    computer.fail("dimension_handoff_failed");finishUpdate();
                }
                return false;
            }
            // Grants may change during ascent or while a ship is moored. Preserve the
            // mission and its unused cargo; return the pilot's craft to its own pad.
            if (s.orbiting(StationService.launchBody(server.getServer(),home)) && (!StationLogistics.authorized(s, missionPurpose, owner)
                    || missionPurpose == HvMissionPurpose.CREW
                        && getPassengers().stream().anyMatch(rider -> !s.accessible(CrewSeats.crew(rider,owner) ? owner : rider.getUUID())))) {
                if (missionPurpose.logistics()) StationLogistics.get(server.getServer()).abort(this, "Station access revoked");
                returnAutomatically(server, s);
                return false;
            }
            if (legacyCollarBerth && docking > 1 && s.stacked() && missionPurpose == HvMissionPurpose.CREW
                    && s.travel == StationData.Travel.IDLE) {
                s.undock(getUUID());
                StationData.get(server.getServer()).setDirty();
                approachYaw=180;approachPitch=0;approachLeg=0;approachSpeed=0;docking=1;
                legacyCollarBerth=false;
            }
            if (!stationDelivery && reservedPort(server) == null) {
                var historicalPort = vehicle() == HvVehicle.H40 ? StationBerths.Port.H1
                        : missionPurpose == HvMissionPurpose.CREW ? StationBerths.Port.P1 : StationBerths.Port.F1;
                if (StationBerths.get(server.getServer()).reserve(s.id, getUUID(), historicalPort) == null) {
                    if (docking < 3 && (dockingSeconds += dt) >= 120) returnAutomatically(server, s);
                    return false;
                }
                if (docking == 3) StationBerths.get(server.getServer()).moor(s.id, getUUID());
            }
            if(docking==0){
                legacyCollarBerth=false;
                approachYaw=launchYaw;approachPitch=pitch();
                approachLeg=0;approachSpeed=0;docking=1;
            }
            Vec3 target=orbitBerth(s),delta=target.subtract(position());
            if (vehicle() == HvVehicle.H40 && docking < 3
                    && !cn.minerealms.ImmersiveAstra.station.HeavyCargoBerth.ready(server, s)) {
                setDeltaMovement(Vec3.ZERO);
                if ((dockingSeconds += dt) >= 120) returnAutomatically(server, s);
                return false;
            }
            if (docking < 3 && missionPurpose == HvMissionPurpose.CREW && !s.isElevator()
                    && !(secondPort(server) ? StationPassengerPorts.secondClear(server, s, this)
                                           : StationPassengerPorts.firstClear(server, target, this))) {
                approachSpeed = 0;
                approachForce = approachTorque = Vec3.ZERO;
                setDeltaMovement(Vec3.ZERO);
                if ((dockingSeconds += dt) >= 120) returnAutomatically(server, s);
                return false;
            }
            if(freight&&docking<3&&!missionPurpose.returnsAutomatically() && missionPurpose != HvMissionPurpose.CREW){
                boolean occupied=s.docked.stream().filter(id->!id.equals(getUUID())).map(server::getEntity)
                        .anyMatch(entity->entity instanceof HvRocketEntity other&&!other.stationDelivery&&other.docked());
                if (occupied || !freightBerthReady(server, s, delta.lengthSqr() < .25)) {
                    setDeltaMovement(Vec3.ZERO);
                    approachSpeed=0;
                    approachForce=approachTorque=Vec3.ZERO;
                    return false;
                }
            }
            if(docking==1&&approachBerth(target,dt,s.berthGuide&&s.status==StationData.Status.READY)){
                docking=2;
                approachForce=approachTorque=Vec3.ZERO;
                if(stationDelivery){
                    var receipt=StationService.arrived(s,getUUID(),server.getServer());
                    if(receipt==StationService.DeliveryReceipt.REJECTED){
                        computer.fail("construction_shipment_invalid");finishUpdate();return false;
                    }
                    HvProgramData.get(server.getServer()).completeOperation(mission);
                    if(receipt==StationService.DeliveryReceipt.PARTIAL){
                        computer.unloadPayload(HvCargo.BUS_MASS);
                        returnAutomatically(server,s);return false;
                    }
                }
            }
            boolean readyBerth=stationDelivery?s.status==StationData.Status.READY
                    :s.canVisit()||missionPurpose.returnsAutomatically()&&s.status==StationData.Status.DAMAGED;
            // Status is sampled periodically. Check the actual pressure boundary on
            // capture, without blocking a repair delivery to a damaged hull.
            if (docking == 2 && readyBerth && !stationDelivery && !s.isElevator()
                    && missionPurpose != HvMissionPurpose.REPAIR) {
                readyBerth = s.status == StationData.Status.READY
                        && StationPassengerPorts.hullReady(server, s, reservedPort(server));
            }
            if(docking==2&&readyBerth){
                if(stationDelivery)computer.unloadPayload(HvCargo.BUS_MASS);
                if (missionPurpose == HvMissionPurpose.CREW || missionPurpose == HvMissionPurpose.UNCREWED_TEST)
                    HvProgramData.get(server.getServer()).completeOperation(mission);
                docking=3;mooredAt=server.getGameTime();setDeltaMovement(Vec3.ZERO);
                StationBerths.get(server.getServer()).moor(s.id, getUUID());
                s.dock(getUUID(),computer.totalMass());StationData.get(server.getServer()).setDirty();
            }
            if(docking<3&&(missionPurpose.returnsAutomatically() || missionPurpose == HvMissionPurpose.CREW)){
                dockingSeconds+=dt;
                if(dockingSeconds>=120){
                    if(missionPurpose.logistics())StationLogistics.get(server.getServer()).abort(this,"Docking timeout; cargo returning");
                    returnAutomatically(server,s);return false;
                }
            }
            if(docking==3&&missionPurpose.returnsAutomatically()){
                if(missionPurpose==HvMissionPurpose.FREIGHT){
                    if (vehicle() == HvVehicle.H40
                            && !cn.minerealms.ImmersiveAstra.station.HeavyCargoBerth.ready(server, s)) {
                        if ((dockingSeconds += dt) >= 120) returnAutomatically(server, s);
                        return false;
                    }
                    if(tickCount%20!=0)return false;
                    if(!FreightData.get(server.getServer()).docked(server.getServer(),this))return false;
                    s.dock(getUUID(),computer.totalMass());StationData.get(server.getServer()).setDirty();
                    serviceSeconds+=1;
                }else if(missionPurpose.logistics()){
                    if(tickCount%20!=0)return false;
                    var logistics=StationLogistics.get(server.getServer());
                    if (!logistics.deliver(this)) {
                        if (server.getGameTime() >= mooredAt + 2400) {
                            logistics.abort(this, "Orbital unload timed out; cargo returning");
                            returnAutomatically(server, s);
                        }
                        return false;
                    }
                    HvProgramData.get(server.getServer()).completeOperation(mission);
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
        flightStep++;
        int detached = oldMask & ~mask();
        if (detached != 0) {
            var here = scenePosition(level().dimension());
            release(detached, here, here.subtract(position()), dt);
            synchronize();
        }
        if(oldPhase!=computer.phase()){
            if (missionPurpose == HvMissionPurpose.FREIGHT && computer.phase() == HvFlightComputer.Phase.ASCENT1) {
                FreightData.get(server.getServer()).launched(this);
            }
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
            Entity moved=vehicle().orbitalDelivery()?SpaceTransit.move(this,destination,position):changeDimension(destination,new ITeleporter(){
                @Override public PortalInfo getPortalInfo(Entity entity,ServerLevel level,Function<ServerLevel,PortalInfo> fallback){return new PortalInfo(position,velocity,getYRot(),0);}
                @Override public boolean isVanilla(){return false;}
                @Override public boolean playTeleportSound(net.minecraft.server.level.ServerPlayer player,ServerLevel a,ServerLevel b){return false;}
            });
            if(moved instanceof HvRocketEntity next){next.arrivalTick=server.getServer().getTickCount();next.transfers++;next.setPos(position);next.keepTickets();next.synchronize();HvProgramData.get(server.getServer()).update(next);}
            else {computer.fail("dimension_handoff_failed");finishUpdate();}
            return false;
        }
        Vec3 next=scenePosition(level().dimension());setDeltaMovement(next.subtract(position()));setPos(next);finishUpdate();return !computer.terminal();
    }

    private boolean approachBerth(Vec3 berth, double dt, boolean guided) {
        if(approachLeg<0)approachLeg=position().distanceTo(berth)<24?1:0;
        Vec3 checkpoint = approachLeg == 0 ? berth.add(0, 0, -24) : berth;
        Vec3 delta = checkpoint.subtract(position());
        double distance = delta.length();
        float targetYaw = berthYaw(), targetPitch = axialBerth() ? 90 : 0;
        if (approachLeg == 0 && distance > .04 && (distance > .3 || approachSpeed > .005)) {
            targetYaw = 180 + (float)Math.toDegrees(Math.atan2(delta.z, delta.x));
            targetPitch = (float)Math.toDegrees(Math.atan2(delta.horizontalDistance(), delta.y));
        }

        var priorAttitude = visualRotation();
        float maxTurn = (float)(24 * dt);
        approachYaw += Mth.clamp(Mth.wrapDegrees(targetYaw - approachYaw), -maxTurn, maxTurn);
        approachPitch = Mth.approach(approachPitch, targetPitch, maxTurn);
        var attitude = visualRotation();
        var turn = priorAttitude.conjugate().mul(attitude);
        approachTorque = new Vec3(turn.x, turn.y, turn.z).scale(70);
        boolean aligned = Math.abs(Mth.wrapDegrees(targetYaw - approachYaw)) < 1 && Math.abs(targetPitch - approachPitch) < 1;

        if (approachLeg == 1) {
            if (aligned) approachLeg = 2;
            setDeltaMovement(Vec3.ZERO);
            approachForce = Vec3.ZERO;
            return false;
        }
        if (distance <= .04 && approachSpeed < .10) {
            setPos(checkpoint);
            setDeltaMovement(Vec3.ZERO);
            approachSpeed = 0;
            if (approachLeg == 2) return true;
            approachLeg = 1;
            return false;
        }

        double acceleration = approachLeg == 0 ? (guided ? 1.2 : .85) : .38;
        double wanted = aligned ? Math.min(approachLeg == 0 ? 8 : 1.5, Math.sqrt(2 * acceleration * distance)) : 0;
        approachSpeed += Mth.clamp(wanted - approachSpeed, -acceleration * dt, acceleration * dt);
        var motion = delta.normalize().scale(Math.min(distance, approachSpeed * dt));
        var change = motion.subtract(getDeltaMovement()).scale(1 / (acceleration * dt * dt));
        var local = attitude.conjugate().transform(new org.joml.Vector3f((float)change.x, (float)change.y, (float)change.z));
        approachForce = new Vec3(Mth.clamp(local.x, -1, 1), Mth.clamp(local.y, -1, 1), Mth.clamp(local.z, -1, 1));
        setDeltaMovement(motion);
        setPos(position().add(motion));
        return false;
    }

    private void returnAutomatically(ServerLevel level,StationData.Station station){
        if (docking == 3 && station.stacked() && sealsStationCollar(station)
                && !StationTemplate.hatchClosed(level, station) && !StationTemplate.openCrewCollar(level, station, false)) return;
        if(!computer.returnFromOrbit())return;
        station.undock(getUUID());releaseBerth(level);StationData.get(level.getServer()).setDirty();
        returnAltitude=computer.altitude();docking=0;seatCabin();synchronize();
    }
    private void finishUpdate(){
        if(mission!=null)HvProgramData.get(((ServerLevel)level()).getServer()).update(this);
        if(computer.terminal()){
            releaseTickets();synchronize();
            if(computer.phase()==HvFlightComputer.Phase.FAILED){
                var server=((ServerLevel)level()).getServer();
                releaseBerth((ServerLevel)level());
                StationLogistics.get(server).lost(this);
                if(missionPurpose==HvMissionPurpose.FREIGHT)FreightData.get(server).lost(this);
                if(stationDelivery)StationService.constructionLost(this,server);
                setDeltaMovement(Vec3.ZERO);if(getPassengers().isEmpty() && !hasLuggage())discard();
            }
        }
    }
    private Vec3 orbitBerth(StationData.Station station){
        if (level() instanceof ServerLevel level && secondPort(level)) return StationPassengerPorts.secondPosition(station);
        Vec3 crewBerth=station.berth();
        if(stationDelivery)return crewBerth.add(24,0,0);
        if (vehicle() == HvVehicle.H40) return cn.minerealms.ImmersiveAstra.station.HeavyCargoBerth.shipPosition(station);
        if(missionPurpose.returnsAutomatically())return crewBerth.add(-16,0,0);
        if (station.stacked() && missionPurpose == HvMissionPurpose.CREW) {
            return crewNoseBerth(station);
        }
        return crewBerth;
    }

    private Vec3 scenePosition(ResourceKey<Level> dimension){
        double h=Math.max(0,computer.altitude()),boundary=Math.max(homeFootY+vehicle().payloadOrigin+100,Config.flightTransitionAltitude);
        double y;
        if(dimension.equals(home)){
            if (freightLanding != null && returnAltitude > 0) {
                Vec3 touchdown = Vec3.atBottomCenterOf(freightLanding);
                double deckBoundary = Math.max(touchdown.y + vehicle().payloadOrigin + 100, Config.flightTransitionAltitude);
                double anchor = vehicle().payloadOrigin * Math.min(1, h / 5000);
                return touchdown.add(0, anchor + h * (deckBoundary - touchdown.y - vehicle().payloadOrigin) / 100_000, 0);
            }
            double anchor=computer.payloadReleased()?vehicle().payloadOrigin*Math.min(1,h/5000):vehicle().payloadOrigin;
            y=homeFootY+anchor+h*(boundary-homeFootY-vehicle().payloadOrigin)/100_000;
        }else {var route=flightRoute();y=(route==null?600:route.targetBoundaryY())+(h-100_000)*.005;}
        if(vehicle().orbitalDelivery()&&!dimension.equals(home)&&level() instanceof ServerLevel server){var s=StationData.get(server.getServer()).station(stationId);if(s!=null){
            // A service craft may be at the outer berth or returning from an aborted approach.
            if(returnAltitude>0)return new Vec3(getX(),s.berth().y+(h-returnAltitude)*.001,getZ());
            return orbitApproach(server, s, h);
        }}
        return new Vec3(homeX,y,homeZ);
    }

    private Vec3 orbitApproach(ServerLevel level, StationData.Station station, double altitude) {
        Vec3 arrival = secondPort(level) ? orbitBerth(station).add(0, 12, -180) : station.approach();
        return arrival.add(0, Math.max(0, altitude - 100_000) * .0005, 0);
    }

    private void freightLandingEffects(ServerLevel level) {
        if (freightLanding == null || returnAltitude <= 0 || !level.dimension().equals(home)
                || computer.phase() != HvFlightComputer.Phase.PARACHUTE) return;
        double height = getY() - freightLanding.getY();
        if (height > 45) return;
        var position = position();
        level.sendParticles(ParticleTypes.FLAME, position.x, position.y + .24, position.z,
                7, .45, .15, .45, .024);
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, position.x, position.y + .18, position.z,
                2, .42, .08, .42, .02);
        if (height < 4) {
            level.sendParticles(ParticleTypes.POOF, position.x, freightLanding.getY() + .06, position.z,
                    9, 1.35, .1, 1.35, .12);
        }
    }
    private void prepare(ResourceKey<Level> target){
        if (!target.equals(preparing)) prepare(target, scenePosition(target));
    }
    private void prepare(ResourceKey<Level> target, Vec3 point){
        if(target.equals(preparing))return;
        ServerLevel destination=((ServerLevel)level()).getServer().getLevel(target);if(destination==null)return;
        preparing=target;preparationStarted=tickCount;ChunkPos center=new ChunkPos(BlockPos.containing(point.x,0,point.z));
        destination.getChunkSource().addRegionTicket(FLIGHT_TICKET,center,2,getUUID());
        HvFlightLeases.prepare(this,target,center);
        var list=new ArrayList<CompletableFuture<?>>();for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)list.add(destination.getChunkSource().getChunkFuture(center.x+x,center.z+z,ChunkStatus.FULL,true));preparation=List.copyOf(list);
    }
    private cn.minerealms.ImmersiveAstra.dimension.FlightRoute flightRoute(){return vehicle().orbitalDelivery()&&level() instanceof ServerLevel level?PlanetRegistry.route(home,StationService.host(level.getServer())):PlanetRegistry.route(home);}
    private boolean prepared(ResourceKey<Level> target){return target.equals(preparing)&&!preparation.isEmpty()&&preparation.stream().allMatch(f->f.isDone()&&!f.isCompletedExceptionally());}
    private boolean waitForPreparation(){if(tickCount-preparationStarted>600){computer.fail("world_preparation_timeout");finishUpdate();}setDeltaMovement(Vec3.ZERO);synchronize();return false;}
    public void keepTickets(){HvFlightLeases.keep(this);}
    private void releaseTickets(){if(level() instanceof ServerLevel server)HvFlightLeases.release(server.getServer(),mission);}
    private void release(int removed, Vec3 at, Vec3 inherited, double dt){
        for(int bit=1;bit<=128;bit<<=1)if((removed&bit)!=0){
            HvRocketEntity part=HvEntities.ROCKET.get().create(level());if(part==null)continue;
            part.computer=new HvFlightComputer(vehicle());part.debris=true;part.debrisMask=bit;part.debrisPitch=pitch();part.launchYaw=visualYaw();
            part.setPos(at);
            part.flightStep = flightStep;
            part.separationParent = this;
            double compression = Math.max(100, Config.flightTransitionAltitude - homeFootY - vehicle().payloadOrigin) / 100_000d;
            part.sceneGravity = 9.81 * dt * dt * compression;
            boolean tower = vehicle() == HvVehicle.C20 && bit == 64;
            boolean shell = vehicle() != HvVehicle.C20 && (bit == 4 || bit == 8);
            Vec3 axis = tower ? new Vec3(.52, 1, 0) : shell ? new Vec3(bit == 4 ? -1 : 1, -.22, 0) : new Vec3(0, -1, 0);
            var direction = cn.minerealms.ImmersiveAstra.lunar.DockingPose.rotate(visualRotation(), axis);
            part.separationKick = direction.scale((tower ? 6 : 3.6) * dt);
            part.setDeltaMovement(inherited.add(direction.scale(.65 * dt)));
            part.synchronize();
            releasedStages.add(part);
        }
        level().playSound(null,blockPosition(),RocketSounds.SEPARATION.get(),SoundSource.NEUTRAL,1,1);
    }
    private void synchronize(){
        CompoundTag t=new CompoundTag();t.putString("Vehicle",computer.vehicle().name());t.putString("Phase",computer.phase().name());t.putInt("Parts",mask());t.putFloat("Pitch",pitch());t.putFloat("LaunchYaw",visualYaw());t.putDouble("Throttle",debris?0:throttle());t.putDouble("Altitude",computer.altitude());t.putBoolean("Debris",debris);
        if (separationParent!=null) t.putInt("Source",separationParent.getId());
        t.putDouble("Propellant",computer.propellantRemaining());t.putDouble("Energy",Math.max(0,battery-computer.energyUsed()));t.putBoolean("Loaded",loaded());t.putString("Failure",computer.snapshot().failure());if(owner!=null)t.putUUID("Owner",owner);
        t.putBoolean("StationDelivery",stationDelivery);t.putString("Purpose",missionPurpose.name());t.putInt("Docking",docking);t.putBoolean("LunarPort",lunarPortOccupied());t.putBoolean("LunarTunnelOpen",lunarTunnelOpen());if (axialBerth() && level() instanceof ServerLevel host) {
            var room=crewDockingStation(host);
            if(room!=null)t.putDouble("VestibuleDistance",room.anchor().getZ()-1.5-StationTemplate.crewMatingFace(room).z);
        }
        t.putBoolean("AxialBerth",axialBerth());t.putInt("PassengerCrossing",passengerTicks);t.putBoolean("PressureHatch",pressureHatchOpen() || passengerTransfer!=null);t.putBoolean("Free",free);t.putInt("ExitTicks",exitTicks);t.putDouble("CabinX",cabin.x);t.putDouble("CabinY",cabin.y);t.putDouble("CabinZ",cabin.z);t.putDouble("CabinOxygen",cabinOxygen);if(stationId!=null)t.putUUID("Station",stationId);
        t.putFloat("VisualYaw",visualYaw());
        if(docking==1){
            t.putDouble("ApproachForceY",approachForce.y);t.putDouble("ApproachForceX",approachForce.x);t.putDouble("ApproachForceZ",approachForce.z);
            t.putDouble("ApproachTorqueX",approachTorque.x);t.putDouble("ApproachTorqueY",approachTorque.y);t.putDouble("ApproachTorqueZ",approachTorque.z);
        }
        entityData.set(STATE,t.copy());
    }
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int steps,boolean teleport){interpolation=new Vec3(x,y,z);interpolationSteps=teleport?1:Math.max(1,Math.min(5,steps));}
    @Override public boolean isPickable(){return !debris;}
    @Override public boolean shouldBeSaved(){return !debris&&super.shouldBeSaved();}
    @Override public net.minecraft.world.InteractionResult interact(net.minecraft.world.entity.player.Player p,net.minecraft.world.InteractionHand hand){
        if(hand!=net.minecraft.world.InteractionHand.MAIN_HAND)return net.minecraft.world.InteractionResult.PASS;
        if(!level().isClientSide){
            if (p instanceof net.minecraft.server.level.ServerPlayer player && p.isShiftKeyDown() && !isDebris()
                    && vehicle() == HvVehicle.L10 && computer.phase() == HvFlightComputer.Phase.PAD
                    && player.getUUID().equals(owner) && (L10Relays.load(this, player, hand)
                    || L10Relays.unload(this, player, hand)))
                return net.minecraft.world.InteractionResult.CONSUME;
            if(p.isShiftKeyDown()&&p instanceof net.minecraft.server.level.ServerPlayer serverPlayer)openFreightHold(serverPlayer,false);
            else board(p);
        }
        return net.minecraft.world.InteractionResult.sidedSuccess(level().isClientSide);
    }
    public boolean hasLuggage() { return luggageMass() > 0; }

    public java.util.List<net.minecraft.world.item.ItemStack> luggageForRecovery() {
        var items = new java.util.ArrayList<net.minecraft.world.item.ItemStack>();
        for (int slot = 0; slot < hold.getSlots(); slot++)
            if (!hold.getStackInSlot(slot).isEmpty()) items.add(hold.getStackInSlot(slot).copy());
        return items;
    }

    private double luggageMass() {
        double mass = 0;
        for (int slot = 0; slot < hold.getSlots(); slot++) {
            var stack = hold.getStackInSlot(slot);
            if (stack.isEmpty()) continue;
            if (!ordinaryLuggage(stack)) return Double.POSITIVE_INFINITY;
            mass += stack.getCount() * HvCargo.ITEM_MASS;
        }
        return mass;
    }

    private static boolean ordinaryLuggage(net.minecraft.world.item.ItemStack stack) {
        return !stack.hasTag() && stack.getItem().canFitInsideContainerItems()
                && !stack.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER).isPresent()
                && !stack.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.FLUID_HANDLER_ITEM).isPresent();
    }

    public boolean openFreightHold(net.minecraft.server.level.ServerPlayer player, boolean atPort) {
        if (!cargoAccessible(player, atPort)) return false;
        freight = true;
        var container = new net.minecraft.world.SimpleContainer(27) {
            @Override public net.minecraft.world.item.ItemStack getItem(int slot) { return hold.getStackInSlot(slot); }
            @Override public net.minecraft.world.item.ItemStack removeItem(int slot, int count) { return hold.extractItem(slot, count, false); }
            @Override public net.minecraft.world.item.ItemStack removeItemNoUpdate(int slot) {
                return hold.extractItem(slot, getMaxStackSize(), false);
            }
            @Override public void setItem(int slot, net.minecraft.world.item.ItemStack stack) { hold.setStackInSlot(slot, stack); }
            @Override public boolean stillValid(net.minecraft.world.entity.player.Player viewer) {
                return viewer instanceof net.minecraft.server.level.ServerPlayer server && cargoAccessible(server, atPort);
            }
        };
        net.minecraft.world.Container luggageInventory = container;
        player.openMenu(new net.minecraft.world.SimpleMenuProvider((id, inv, viewer) ->
                new net.minecraft.world.inventory.ChestMenu(net.minecraft.world.inventory.MenuType.GENERIC_9x3, id, inv, container, 3) {
                    {
                        for (int index = 0; index < 27; index++) {
                            var original = slots.get(index);
                            var limited = new net.minecraft.world.inventory.Slot(luggageInventory, index, original.x, original.y) {
                                @Override public boolean mayPlace(net.minecraft.world.item.ItemStack stack) {
                                    return ordinaryLuggage(stack) && getMaxStackSize(stack) > getItem().getCount();
                                }

                                @Override public int getMaxStackSize(net.minecraft.world.item.ItemStack stack) {
                                    double amount = (HvCargo.C20_LUGGAGE - luggageMass()) / HvCargo.ITEM_MASS;
                                    if (amount > 0) return Math.min(super.getMaxStackSize(stack), getItem().getCount() + (int)amount);
                                    return getItem().getCount();
                                }
                            };
                            limited.index = original.index;
                            slots.set(index, limited);
                        }
                    }
                },
                net.minecraft.network.chat.Component.translatable("immersiveastra.cargo.title")));
        return true;
    }

    public boolean exchangeLunarCargo(LunarCraftEntity lander, VehicleCargoHold bay, boolean returning) {
        if (level().isClientSide || lander.level() != level() || !lander.hardDockedTo(getUUID())
                || !docked() || missionPurpose != HvMissionPurpose.CREW || vehicle() != HvVehicle.C20
                || !Objects.equals(owner, lander.owner()) || !Objects.equals(stationId, lander.stationId())) return false;
        if (returning && (bay.contents().stream().anyMatch(stack -> !ordinaryLuggage(stack))
                || luggageMass() + bay.units() * HvCargo.ITEM_MASS > HvCargo.C20_LUGGAGE)) return false;
        boolean moved = returning ? VehicleCargoHold.move(bay, hold, HvRocketEntity::ordinaryLuggage)
                : VehicleCargoHold.move(hold, bay, stack -> stack.is(cn.minerealms.ImmersiveAstra.lunar.LunarContent.SUPPORT_KIT.get()));
        if (moved) freight = true;
        return moved;
    }

    private boolean cargoAccessible(net.minecraft.server.level.ServerPlayer player, boolean atPort) {
        if (!isAlive() || isDebris() || stationDelivery || missionPurpose.returnsAutomatically()
                || vehicle() != HvVehicle.C20 || player.level() != level()
                || !player.isAlive() || player.isSpectator() || !boardingOpen()) return false;
        if (player.getVehicle() == this && player.getUUID().equals(owner)) return true;
        if (!atPort && player.distanceToSqr(hatchPosition()) > 36) return false;
        if (!docked()) return !atPort && player.getUUID().equals(owner);
        var station = StationData.get(player.server).station(stationId);
        // A station can delegate its own docked hold. A visiting pilot keeps their private inventory.
        if (station == null || !station.docked.contains(getUUID()) || !station.accessible(player.getUUID())
                || !(owner.equals(player.getUUID()) || station.owns(owner) && station.canAccessCargo(player.getUUID()))) return false;
        if (station.stacked()) {
            return atPort && station.docked.contains(getUUID()) && player.distanceToSqr(Vec3.atCenterOf(station.core())) <= 16
                    && player.serverLevel().getGameTime() >= mooredAt + 60
                    && StationPassengerPorts.transfer(player.serverLevel(), station, player, secondPort(player.serverLevel())) != null;
        }
        var lock = cn.minerealms.ImmersiveAstra.station.airlock.StationPorts.dockingAirlock(player.serverLevel(), station);
        return lock != null && player.serverLevel().getGameTime() >= mooredAt + 60
                && (!atPort || player.distanceToSqr(Vec3.atCenterOf(lock.getBlockPos())) <= 64);
    }
    @Override protected boolean canAddPassenger(Entity passenger){return vehicle()==HvVehicle.C20&&!debris&&!missionPurpose().uncrewed()
            && (CrewSeats.free(this,passenger,owner) || passenger instanceof net.minecraft.world.entity.player.Player player
            && level() instanceof ServerLevel level && availableSeat(player, level));}
    @Override protected void positionRider(Entity passenger,MoveFunction move){if(hasPassenger(passenger)){var t=state();Vec3 local=level().isClientSide?new Vec3(t.getDouble("CabinX"),t.getDouble("CabinY"),t.getDouble("CabinZ")):cabin;UUID pilotId = level().isClientSide && t.hasUUID("Owner") ? t.getUUID("Owner") : owner;
        if (!(passenger instanceof net.minecraft.world.entity.player.Player)) local = CrewSeats.seat(this,passenger,false);
        else if (!passenger.getUUID().equals(pilotId)) {
            int progress=level().isClientSide?t.getInt("PassengerCrossing"):passengerTicks;
            local=progress>0?passengerPosition(progress):PASSENGER_SEAT;
        }
        Vec3 p=localToWorld(local);move.accept(passenger,p.x,p.y,p.z);passenger.fallDistance=0;}}
    @Override public boolean shouldRiderSit(){return !isCabinFree();}
    @Override public boolean isInvulnerableTo(net.minecraft.world.damagesource.DamageSource source){return true;}
    @Override public AABB getBoundingBoxForCulling() {
        // The payload is the pivot. A pitched stage can extend well beyond the
        // vertical launch envelope, and both interpolated endpoints can be visible.
        var vehicle = vehicle();
        Vec3 axis = cn.minerealms.ImmersiveAstra.lunar.DockingPose.rotate(visualRotation(), new Vec3(0, 1, 0));
        AABB hull = new AABB(axis.scale(-vehicle.payloadOrigin), axis.scale(vehicle.height - vehicle.payloadOrigin))
                .inflate(8);
        Vec3 from = getPosition(0).add(separationCorrection(0));
        Vec3 to = position().add(separationCorrection(1));
        return hull.move(from).minmax(hull.move(to));
    }
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(){return NetworkHooks.getEntitySpawningPacket(this);}
    @Override protected void addAdditionalSaveData(CompoundTag tag){
        if (freightDock != null && freightLanding != null) {
            tag.putLong("FreightDock", freightDock.asLong());
            tag.putLong("FreightLanding", freightLanding.asLong());
        }
        if(freight){tag.putBoolean("Freight",true);tag.putLong("MooredAt",mooredAt);tag.put("FreightHold",hold.serializeNBT());}
        tag.putFloat("LaunchYaw",launchYaw);
        if(docking==1){
            tag.putInt("ApproachLeg",approachLeg);tag.putFloat("ApproachYaw",approachYaw);
            tag.putFloat("ApproachPitch",approachPitch);tag.putDouble("ApproachSpeed",approachSpeed);
        }
        if(stationId!=null)tag.putUUID("Station",stationId);tag.putBoolean("StationDelivery",stationDelivery);tag.putInt("Docking",docking);tag.putBoolean("AxialBerth",!legacyCollarBerth);tag.putDouble("CabinOxygen",cabinOxygen);tag.putDouble("ReturnAltitude",returnAltitude);tag.putBoolean("CabinFree",free);tag.putDouble("CabinX",cabin.x);tag.putDouble("CabinY",cabin.y);tag.putDouble("CabinZ",cabin.z);
        tag.putString("MissionPurpose",missionPurpose.name());tag.putDouble("ServiceSeconds",serviceSeconds);tag.putDouble("DockingSeconds",dockingSeconds);
        if (invitedPassenger != null) tag.putUUID("InvitedPassenger", invitedPassenger);
        tag.putInt("HvSchema",1);tag.putString("Flight",JSON.toJson(computer.snapshot()));if(owner!=null)tag.putUUID("Owner",owner);if(mission!=null)tag.putUUID("Mission",mission);tag.putLong("Controller",controller.asLong());tag.putString("Home",home.location().toString());tag.putDouble("HomeX",homeX);tag.putDouble("HomeY",homeFootY);tag.putDouble("HomeZ",homeZ);tag.putInt("Fuel",fuel);tag.putInt("Oxygen",oxygen);tag.putLong("Battery",battery);tag.putString("FuelId",fuelId);tag.putBoolean("Debris",debris);tag.putInt("DebrisMask",debrisMask);tag.putInt("DebrisAge",debrisAge);tag.putInt("Unseen",unseenTicks);tag.putFloat("DebrisPitch",debrisPitch);tag.putInt("Transfers",transfers);
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag){
        freightDock = null;
        freightLanding = null;
        if (tag.contains("FreightDock", net.minecraft.nbt.Tag.TAG_LONG)
                && tag.contains("FreightLanding", net.minecraft.nbt.Tag.TAG_LONG)) {
            freightDock = BlockPos.of(tag.getLong("FreightDock"));
            freightLanding = BlockPos.of(tag.getLong("FreightLanding"));
        }
        try{
            freight=tag.getBoolean("Freight");mooredAt=tag.getLong("MooredAt");if(freight)hold.deserializeNBT(tag.getCompound("FreightHold"));
            launchYaw=tag.contains("LaunchYaw")?tag.getFloat("LaunchYaw"):180;
            stationId=tag.hasUUID("Station")?tag.getUUID("Station"):null;stationDelivery=tag.getBoolean("StationDelivery");docking=tag.getInt("Docking");legacyCollarBerth=docking>1&&!tag.getBoolean("AxialBerth");cabinOxygen=tag.contains("CabinOxygen")?tag.getDouble("CabinOxygen"):3600;returnAltitude=tag.getDouble("ReturnAltitude");free=tag.getBoolean("CabinFree");if(tag.contains("CabinX"))cabin=new Vec3(tag.getDouble("CabinX"),tag.getDouble("CabinY"),tag.getDouble("CabinZ"));
            approachLeg=tag.contains("ApproachLeg")?Mth.clamp(tag.getInt("ApproachLeg"),-1,2):-1;
            approachYaw=tag.contains("ApproachYaw")?tag.getFloat("ApproachYaw"):launchYaw;
            approachPitch=tag.getFloat("ApproachPitch");approachSpeed=tag.getDouble("ApproachSpeed");
            if(!Float.isFinite(approachYaw)||!Float.isFinite(approachPitch)||!Double.isFinite(approachSpeed)||approachSpeed<0||approachSpeed>8)throw new IllegalArgumentException("Invalid HV approach state");
            missionPurpose=tag.contains("MissionPurpose")?HvMissionPurpose.valueOf(tag.getString("MissionPurpose")):(stationDelivery?HvMissionPurpose.CONSTRUCTION:HvMissionPurpose.CREW);
            serviceSeconds=tag.getDouble("ServiceSeconds");dockingSeconds=tag.getDouble("DockingSeconds");if(!Double.isFinite(serviceSeconds+dockingSeconds)||serviceSeconds<0||dockingSeconds<0)throw new IllegalArgumentException("Invalid service timer");
            if(!free)seatCabin();
            if(!Float.isFinite(launchYaw))throw new IllegalArgumentException("Invalid HV launch bearing");
            if(tag.getInt("HvSchema")!=1||tag.getString("Flight").length()>8192)throw new IllegalArgumentException("Invalid HV entity schema");
            invitedPassenger=tag.hasUUID("InvitedPassenger")?tag.getUUID("InvitedPassenger"):null;
            computer=HvFlightComputer.restore(JSON.fromJson(tag.getString("Flight"),HvFlightComputer.Snapshot.class));owner=tag.hasUUID("Owner")?tag.getUUID("Owner"):null;mission=tag.hasUUID("Mission")?tag.getUUID("Mission"):null;controller=BlockPos.of(tag.getLong("Controller"));home=ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(tag.getString("Home")));homeX=tag.getDouble("HomeX");homeFootY=tag.getDouble("HomeY");homeZ=tag.getDouble("HomeZ");fuel=tag.getInt("Fuel");oxygen=tag.getInt("Oxygen");battery=tag.getLong("Battery");fuelId=tag.getString("FuelId");debris=tag.getBoolean("Debris");debrisMask=tag.getInt("DebrisMask");debrisAge=tag.getInt("DebrisAge");unseenTicks=tag.getInt("Unseen");debrisPitch=tag.getFloat("DebrisPitch");transfers=tag.getInt("Transfers");
            if(fuel<0||fuel>fuelCapacity()||oxygen<0||oxygen>oxygenCapacity()||battery<0||battery>vehicle().batteryEu
                    ||!Double.isFinite(homeX+homeFootY+homeZ)
                    ||computer.propulsion().arcane()&&!computer.propulsion().fuelId().equals(fuelId))
                throw new IllegalArgumentException("Invalid HV resource save");
        }catch(RuntimeException error){computer=new HvFlightComputer(HvVehicle.P01);computer.fail("invalid_saved_state");LogUtils.getLogger().error("HV vehicle save rejected",error);}
        synchronize();
    }
}
