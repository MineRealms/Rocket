package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.freight.VehicleCargoHold;
import cn.minerealms.ImmersiveAstra.rocket.CapsuleSafety;
import cn.minerealms.ImmersiveAstra.station.*;
import net.minecraft.core.BlockPos;
import cn.minerealms.ImmersiveAstra.freight.LunarHandling;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.*;
import net.minecraftforge.common.world.ForgeChunkManager;
import net.minecraftforge.network.NetworkHooks;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Vacuum lander with separate descent/ascent budgets and a persistent home station. */
public final class LunarCraftEntity extends Entity {
    public enum Phase { DOCKED, DESCENT_BURN, DESCENDING, LANDED, ASCENT_BURN, ASCENDING, APPROACH, PARKING, PARKED, FAILED }
    private static final EntityDataAccessor<CompoundTag> STATE=SynchedEntityData.defineId(LunarCraftEntity.class,EntityDataSerializers.COMPOUND_TAG);
    private static final TicketType<UUID> APPROACH_TICKET =
            TicketType.create("immersiveastra_lander_approach", Comparator.<UUID>naturalOrder(), 40);
    private final LunarHandling handling=new LunarHandling();
    public LunarHandling handling(){return handling;}
    private UUID owner,station,carrierId;
    private final VehicleCargoHold cargo = new VehicleCargoHold(1);
    private final LunarApproach approach = new LunarApproach();
    private org.joml.Quaternionf priorAttitude = new org.joml.Quaternionf();
    private org.joml.Quaternionf drawnAttitude = new org.joml.Quaternionf();
    private int pressureTicks, tunnelIdle, carrierEntry, cabinArrival;
    private boolean tunnelOpen, departureReady;
    private double descentBurnTime;
    private Vec3 parkingOrigin, parkingDirection;
    private static final double PRESSURE_CYCLE = 2;
    private Phase phase=Phase.DOCKED;
    private double altitude=100000,vertical,elapsed,phaseTime,propellant=4563.2,used,energy=200000,oxygen=900;
    private int transfers,exitTicks,lastExit=-100;
    private Vec3 stationExitStart;
    private int preparationWait,transferFailures;
    private boolean descentDetached,sampled,free;
    private double groundY=80,landingX,landingZ;
    private Vec3 cabin=new Vec3(0,.75,-.35),input=Vec3.ZERO,interpolation=Vec3.ZERO;
    private int interpolationSteps;
    private String failure="";
    private List<CompletableFuture<?>> preparation=List.of();
    private boolean touchdownSelected;
    public LunarCraftEntity(EntityType<? extends LunarCraftEntity> type,Level level){super(type,level);noPhysics=true;noCulling=true;setNoGravity(true);}
    @Override protected void defineSynchedData(){entityData.define(STATE,new CompoundTag());}
    public void initialize(UUID station, UUID owner, cn.minerealms.ImmersiveAstra.hv.HvRocketEntity carrier) {
        this.station = station;
        this.owner = owner;
        carrierId = carrier == null ? null : carrier.getUUID();
        var home = StationData.get(((ServerLevel) level()).getServer()).station(station);
        var port = carrier == null ? cn.minerealms.ImmersiveAstra.station.StationLunarPort.pose(home) : LunarCarrierPort.pose(carrier);
        approach.lock(port);
        setPos(port.landerRoot(LunarMeshData.SOCKET, approach.attitude(), LunarApproach.MATE_GAP));
        landingX = (home.slot % 64) * 512;
        landingZ = (home.slot / 64) * 512;
        sync();
    }

    public org.joml.Quaternionf attitude() { return level().isClientSide ? new org.joml.Quaternionf(drawnAttitude) : approach.attitude(); }
    public org.joml.Quaternionf renderAttitude(float partial) { return new org.joml.Quaternionf(priorAttitude).slerp(drawnAttitude, partial); }
    public Vec3 matingSurface() { return position().add(DockingPose.rotate(attitude(), LunarMeshData.SOCKET)); }
    public boolean hardDockedTo(UUID id) { return id.equals(carrierId) && phase == Phase.DOCKED && approach.stage() == LunarApproach.Stage.LOCKED; }
    public boolean secureForStationTravel() {
        return phase == Phase.PARKED || phase == Phase.FAILED && !isVehicle() || phase == Phase.DOCKED && approach.stage() == LunarApproach.Stage.LOCKED
                && pressureTicks == 0 && !tunnelOpen && carrierEntry == 0 && cabinArrival == 0;
    }
    public boolean surfaceDoorOpen() { return phase() == Phase.LANDED && isCabinFree(); }
    public boolean tunnelOpen() { return level().isClientSide ? state().getBoolean("TunnelOpen") : tunnelOpen; }

    public boolean sealsStationPort(StationData.Station home) {
        return carrierId == null && home.id.equals(station) && phase == Phase.DOCKED && approach.stage() == LunarApproach.Stage.LOCKED
                && habitableCabin() && matingSurface().distanceTo(cn.minerealms.ImmersiveAstra.station.StationLunarPort.pose(home).center()) < .07;
    }

    private DockingPose targetPort(ServerLevel level, StationData.Station home) {
        if (!level.dimension().equals(StationService.host(level.getServer()))) return null;
        if (carrierId == null) {
            if (!home.lunarCollar && home.stacked() && home.status==StationData.Status.READY
                    && !cn.minerealms.ImmersiveAstra.station.StationLunarPort.install(level,home)) return null;
            return cn.minerealms.ImmersiveAstra.station.StationLunarPort.ready(level, home)
                    ? cn.minerealms.ImmersiveAstra.station.StationLunarPort.pose(home) : null;
        }
        var target = carrier(level, home);
        return target == null ? null : LunarCarrierPort.pose(target);
    }

    private cn.minerealms.ImmersiveAstra.hv.HvRocketEntity carrier(ServerLevel level, StationData.Station home) {
        if (carrierId != null && level.dimension().equals(StationService.host(level.getServer()))
                && level.getEntity(carrierId) instanceof cn.minerealms.ImmersiveAstra.hv.HvRocketEntity craft
                && LunarCarrierPort.available(craft, home, owner)) return craft;
        return null;
    }
    public static LunarCraftEntity forStation(ServerLevel level,UUID station){
        var data=StationData.get(level.getServer());
        var home=data.station(station);
        if(home==null)return null;
        for(ServerLevel world:level.getServer().getAllLevels()){
            if(home.lander!=null){
                if(world.getEntity(home.lander) instanceof LunarCraftEntity craft&&craft.belongsTo(home))return craft;
                continue;
            }
            for(Entity entity:world.getAllEntities()){
                if(entity instanceof LunarCraftEntity craft&&craft.phase!=Phase.FAILED&&craft.belongsTo(home)){
                    home.lander=craft.getUUID();data.setDirty();return craft;
                }
            }
        }
        return null;
    }
    private boolean belongsTo(StationData.Station home){return home.id.equals(station)&&home.owns(owner);}
    @Override public void remove(RemovalReason reason){
        if(reason.shouldDestroy()&&level() instanceof ServerLevel level){
            releaseMoonTicket(level);
            var data=StationData.get(level.getServer());
            var home=data.station(station);
            if(home!=null&&getUUID().equals(home.lander)){
                home.lander=null;data.setDirty();
            }
        }
        super.remove(reason);
    }
    public UUID stationId(){return station;}
    public UUID owner(){return owner;}
    public Phase phase(){return level().isClientSide?Phase.valueOf(state().getString("Phase")):phase;}
    public CompoundTag state(){CompoundTag t=entityData.get(STATE);if(!t.contains("Phase")){t=t.copy();t.putString("Phase","DOCKED");}return t;}
    public boolean detached(){return level().isClientSide?state().getBoolean("Detached"):descentDetached;}
    public boolean isCabinFree(){return level().isClientSide?state().getBoolean("Free"):free;}
    public boolean habitableCabin(){return oxygen>0&&energy>0&&phase!=Phase.FAILED;}
    public int transfers(){return transfers;}
    public boolean sampled(){return sampled;}
    public boolean hasCargo() { return cargo.units() > 0; }

    boolean openCargo(ServerPlayer player) {
        return cargo.open(player, Component.translatable("immersiveastra.lunar.cargo.title"), this::cargoAccessible);
    }

    private boolean cargoAccessible(ServerPlayer player) {
        if (!isAlive() || !player.isAlive() || player.isSpectator() || player.level() != level()
                || !player.getUUID().equals(owner)) return false;
        if (phase == Phase.FAILED || phase == Phase.PARKED) return player.getVehicle() == this
                || !player.isPassenger() && player.distanceToSqr(position()) <= 81;
        var home = StationData.get(player.server).station(station);
        if (home == null || !getUUID().equals(home.lander)) return false;
        if (phase == Phase.DOCKED) {
            return player.getVehicle() == this && approach.stage() == LunarApproach.Stage.LOCKED
                    && home.travel == StationData.Travel.IDLE;
        }
        return phase == Phase.LANDED && (player.getVehicle() == this
                || !player.isPassenger() && player.distanceToSqr(position()) <= 81);
    }

    boolean exchangeCargo(ServerPlayer player) {
        if (!cargoAccessible(player) || phase != Phase.DOCKED) return false;
        var level = player.serverLevel();
        var home = StationData.get(level.getServer()).station(station);
        var ship = carrier(level, home);
        return ship != null && ship.exchangeLunarCargo(this, cargo, transfers >= 2);
    }
    public double altitude(){return altitude;}
    public double propellantUsed(){return used;}
    public Vec3 renderEye(float partial) {
        var base = new Vec3(net.minecraft.util.Mth.lerp(partial,xo,getX()), net.minecraft.util.Mth.lerp(partial,yo,getY()),
                net.minecraft.util.Mth.lerp(partial,zo,getZ()));
        var t = state();
        var local = level().isClientSide ? new Vec3(t.getDouble("CabinX"), t.getDouble("CabinY") + 1.5,
                t.getDouble("CabinZ")) : cabin.add(0,1.5,0);
        return base.add(DockingPose.rotate(attitude(), local));
    }
    public boolean action(Player actor,int action){
        if(!(level() instanceof ServerLevel level)||actor.level()!=level||!actor.isAlive()||!actor.getUUID().equals(owner)||cabinArrival>0)return false;
        if (phase == Phase.FAILED && actor instanceof ServerPlayer pilot) {
            if (action == 5) return openCargo(pilot);
            if (action == 7 && actor.getVehicle() == this) return emergencyExit(level, pilot);
            return false;
        }
        var s=StationData.get(level.getServer()).station(station);if(s==null||!belongsTo(s)||s.lander!=null&&!getUUID().equals(s.lander))return false;
        if (action == 5 && actor instanceof ServerPlayer player) return openCargo(player);
        if (action == 6 && actor instanceof ServerPlayer player) {
            boolean moved = exchangeCargo(player);
            player.displayClientMessage(Component.translatable(moved ? "immersiveastra.lunar.cargo.exchanged"
                    : "immersiveastra.lunar.cargo.exchange_blocked"), true);
            return moved;
        }
        if(action!=4&&actor.getVehicle()!=this)return false;
        if(action==2&&(phase==Phase.LANDED||phase==Phase.DOCKED&&s.travel==StationData.Travel.IDLE)){free=!free;cabin=free?Vec3.ZERO:new Vec3(0,.75,-.35);sync();return true;}
        if(action==1&&phase==Phase.DOCKED&&s.orbiting("moon")&&s.status==StationData.Status.READY){
            if (descentDetached || !cargoReserve(3780)) {
                actor.displayClientMessage(Component.translatable("immersiveastra.lunar.cargo.lander_reserve"), true);
                return false;
            }
            var target = targetPort(level, s);
            if (target == null || approach.stage()!=LunarApproach.Stage.LOCKED || !prepareMoon(level)) return false;
            sealTunnel();
            parkingOrigin = position();
            parkingDirection = target.outward();
            phase=Phase.DESCENT_BURN;phaseTime=0;departureReady=false;descentBurnTime=0;touchdownSelected=false;preparationWait=0;transferFailures=0;failure="";seatCabin();sync();return true;
        }
        if(action==3&&phase==Phase.LANDED){
            if (!cargoReserve(1930)) {
                actor.displayClientMessage(Component.translatable("immersiveastra.lunar.cargo.lander_reserve"), true);
                return false;
            }
            var stage=LunarEntities.DESCENT_STAGE.get().create(level);if(stage==null)return false;stage.setPos(position());if(!level.addFreshEntity(stage))return false;
            phase=Phase.ASCENT_BURN;phaseTime=0;seatCabin();descentDetached=true;sync();return true;
        }
        if(action==4&&phase==Phase.LANDED&&!sampled&&!actor.isPassenger()){
            Vec3 access=surfaceAccess(level,actor);
            if(access==null||actor.distanceToSqr(access)>16||Math.abs(actor.getY()-access.y)>2
                    ||!CapsuleSafety.clearExit(level,actor,actor.position(),true))return false;
            // Unique provenance needs an empty slot; reserve it before creating the world record.
            if(actor.getInventory().getFreeSlot()<0)return false;
            ItemStack stack=LunarResearchData.get(level.getServer()).issue(this,actor.getUUID());if(stack.isEmpty())return false;
            if(!actor.getInventory().add(stack))spawnAtLocation(stack);
            sampled=true;sync();return true;
        }
        return false;
    }
    public void control(ServerPlayer actor,int action,float x,float y,float z,boolean exit){
        if(actor.getVehicle()!=this||!actor.getUUID().equals(owner))return;action(actor,action);
        input=new Vec3(clamp(x),0,clamp(z));if(exit&&safeEgress())lastExit=tickCount;else {exitTicks=0;lastExit=-100;}
    }
    private boolean safeEgress() {
        return free && (phase == Phase.LANDED && cabin.distanceTo(new Vec3(1.55,0,0)) < 1.15
                || phase == Phase.DOCKED && (stationExitStart != null || Math.hypot(cabin.x, cabin.z) < .85)
                        && approach.stage() == LunarApproach.Stage.LOCKED);
    }

    private void sealTunnel() {
        if (stationExitStart != null) {
            cabin = stationExitStart;
            stationExitStart = null;
        }
        if (tunnelOpen && carrierId == null && level() instanceof ServerLevel server) {
            var home = StationData.get(server.getServer()).station(station);
            if (home != null) cn.minerealms.ImmersiveAstra.station.StationLunarPort.cycle(server, home, false);
        }
        tunnelOpen = false;
        pressureTicks = 0;
        tunnelIdle = 0;
    }

    public boolean transferFromCarrier(ServerPlayer actor, cn.minerealms.ImmersiveAstra.hv.HvRocketEntity source) {
        if (carrierEntry != 0 || !(level() instanceof ServerLevel level) || !hardDockedTo(source.getUUID()) || actor.level() != level
                || actor.getVehicle() != source || !actor.getUUID().equals(owner) || !getPassengers().isEmpty()
                || !habitableCabin() || !source.habitableCabin() || !source.mayUseLunarTunnel(actor)) return false;
        var home = StationData.get(level.getServer()).station(station);
        if (home == null || !home.orbiting("moon") || home.status != StationData.Status.READY) return false;
        if (!equalize(actor)) return false;
        carrierEntry = 1;
        tunnelIdle = 240;
        return true;
    }

    public boolean carrierCrossing() { return carrierEntry > 0; }

    private void tickCarrierCrossing(ServerLevel level) {
        if (carrierEntry == 0) return;
        var home = StationData.get(level.getServer()).station(station);
        var source = home == null ? null : carrier(level, home);
        if (source == null || !hardDockedTo(source.getUUID()) || !source.habitableCabin() || !tunnelOpen
                || !(source.getFirstPassenger() instanceof ServerPlayer actor) || !owner.equals(actor.getUUID())) {
            carrierEntry = 0;
            if (source != null) source.setLunarCorridorPosition(0);
            sealTunnel();
            return;
        }
        source.setLunarCorridorPosition(Math.min(1, carrierEntry / 45d));
        if (++carrierEntry <= 45) return;
        carrierEntry = 0;
        SpaceTransit.authorized(actor::stopRiding);
        if (!actor.startRiding(this, true)) {
            actor.startRiding(source, true);
            source.setLunarCorridorPosition(0);
            sealTunnel();
            return;
        }
        CrewSeats.follow(source,this,owner);
        source.setLunarCorridorPosition(0);
        free = true;
        cabinArrival = 28;
        cabin = new Vec3(0, LunarMeshData.SOCKET.y - 1.5, 0);
        sync();
    }

    private boolean equalize(ServerPlayer actor) {
        if (tunnelOpen) return true;
        if (pressureTicks == 0) {
            pressureTicks = (int) (PRESSURE_CYCLE * 20);
            actor.displayClientMessage(Component.translatable("immersiveastra.lunar.egress.equalizing"), true);
        }
        return false;
    }

    private boolean transferToCarrier(ServerPlayer actor) {
        var level = actor.serverLevel();
        if (level != level() || !level.dimension().equals(StationService.host(level.getServer()))) return false;
        var home = StationData.get(level.getServer()).station(station);
        if (carrierId == null) {
            if (home == null || !sealsStationPort(home)) return false;
            var feet = cn.minerealms.ImmersiveAstra.station.StationLunarPort.transfer(level, home, actor);
            if (feet == null || !equalize(actor)) return false;
            if (stationExitStart == null) stationExitStart = cabin;
            var destination = DockingPose.rotate(attitude().conjugate(), feet.subtract(position()));
            var movement = destination.subtract(cabin);
            if (movement.lengthSqr() > .14 * .14) {
                cabin = cabin.add(movement.normalize().scale(.14));
                return false;
            }
            cabin = destination;
            stationExitStart = null;
            positionRider(actor);
            SpaceTransit.authorized(actor::stopRiding);
            // Vanilla can pick its own dismount position. Finish at the validated vestibule feet.
            actor.setPos(feet);
            actor.teleportTo(feet.x,feet.y,feet.z);
            actor.setDeltaMovement(Vec3.ZERO);
            actor.fallDistance=0;
            seatCabin();
            sealTunnel();
            sync();
            return true;
        }
        var target = home == null ? null : carrier(level, home);
        if (target == null || !hardDockedTo(target.getUUID()) || !target.habitableCabin() || !habitableCabin()
                || home.travel != StationData.Travel.IDLE || !target.canReceiveLanderPilot(actor)) return false;
        if (!equalize(actor)) return false;
        if (!advanceToHatch()) return false;
        SpaceTransit.authorized(actor::stopRiding);
        if (!target.receiveLanderPilot(actor)) {
            actor.startRiding(this, true);
            return false;
        }
        CrewSeats.follow(this,target,owner);
        seatCabin();
        sealTunnel();
        sync();
        return true;
    }

    private boolean advanceToHatch() {
        cabin = new Vec3(cabin.x * .8, cabin.y + .11, cabin.z * .8);
        return cabin.y >= LunarMeshData.SOCKET.y - 1.5;
    }

    public boolean separateCarrier(cn.minerealms.ImmersiveAstra.hv.HvRocketEntity carrier) {
        if (!hardDockedTo(carrier.getUUID())) return phase != Phase.PARKING;
        if (!getPassengers().isEmpty() || carrierCrossing() || hasCargo()) return false;
        sealTunnel();
        parkingOrigin = position();
        parkingDirection = LunarCarrierPort.pose(carrier).outward();
        phase = Phase.PARKING;
        phaseTime = 0;
        departureReady = false;
        sync();
        return false;
    }
    Vec3 surfaceAccess(ServerLevel level,Player player){
        if((phase!=Phase.LANDED && phase!=Phase.FAILED)||player.level()!=level
                ||!level.dimension().equals(StationService.moon(level.getServer())))return null;
        // The outer leg envelope is 4.425 blocks from the lander center. Start outside it.
        for (int reach : new int[]{5,6,7}) for(int offset:new int[]{0,-1,1,-2,2,-3,3}){
            BlockPos column=BlockPos.containing(getX()+reach+.5,groundY,getZ()+offset);
            if(!level.hasChunkAt(column))continue;
            int height=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,column.getX(),column.getZ());
            if(Math.abs(height-groundY)>3)continue;
            Vec3 feet=new Vec3(column.getX()+.5,height,column.getZ()+.5);
            if(CapsuleSafety.clearExit(level,player,feet,true))return feet;
        }
        return null;
    }

    boolean useSurface(ServerPlayer player,BlockPos clicked){
        if(!(level() instanceof ServerLevel level)||!player.getUUID().equals(owner)||player.isPassenger())return false;
        Vec3 access=surfaceAccess(level,player);
        if(access==null||player.distanceToSqr(access)>16)return false;
        BlockPos step=BlockPos.containing(access).below();
        if(clicked.distSqr(step)>4||level.getBlockState(clicked).isAir())return false;
        return player.isShiftKeyDown()?action(player,4):board(player);
    }

    private boolean board(Player player){
        if(!(level() instanceof ServerLevel level)||player.level()!=level||!player.isAlive()||player.isSpectator()
                ||!player.getUUID().equals(owner)||player.isPassenger())return false;
        var home=StationData.get(level.getServer()).station(station);
        if(home==null||!home.owns(owner)||phase!=Phase.LANDED&&(phase!=Phase.DOCKED||home.travel!=StationData.Travel.IDLE))return false;
        if(!player.startRiding(this,true))return false;
        seatCabin();sync();return true;
    }

    public boolean boardFromStation(Player player, StationData.Station home) {
        if (!(level() instanceof ServerLevel level) || player.level()!=level || !home.id.equals(station)
                || player.isPassenger() || !owner.equals(player.getUUID())
                || getPassengers().stream().anyMatch(rider -> !CrewSeats.crew(rider,owner))) return false;
        if (carrierId != null) {
            player.displayClientMessage(Component.translatable("immersiveastra.lunar.board_via_carrier"),true);
            return false;
        }
        var feet = cn.minerealms.ImmersiveAstra.station.StationLunarPort.transfer(level, home, player);
        if (!sealsStationPort(home) || feet==null || player.distanceToSqr(feet)>3) {
            player.displayClientMessage(Component.translatable("immersiveastra.lunar.board_via_station"),true);
            return false;
        }
        if (!(player instanceof ServerPlayer actor) || !equalize(actor) || !player.startRiding(this,true)) return false;
        cabinArrival=28;
        free=true;
        cabin=new Vec3(0,LunarMeshData.SOCKET.y-1.5,0);
        sync();
        return true;
    }

    private void seatCabin(){free=false;cabin=new Vec3(0,.75,-.35);input=Vec3.ZERO;exitTicks=0;lastExit=-100;}
    private static float clamp(float n){return Float.isFinite(n)?Math.max(-1,Math.min(1,n)):0;}
    private boolean prepareMoon(ServerLevel level){
        var key=StationService.moon(level.getServer());
        ServerLevel moon=key==null?null:level.getServer().getLevel(key);
        if(moon==null){failure="Moon surface unavailable";sync();return false;}
        var c=new ChunkPos(BlockPos.containing(landingX,0,landingZ));
        ForgeChunkManager.forceChunk(moon,IA.MODID,getUUID(),c.x,c.z,true,true);
        List<CompletableFuture<?>> futures=new ArrayList<>();
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)
            futures.add(moon.getChunkSource().getChunkFuture(c.x+x,c.z+z,ChunkStatus.FULL,true)
                    .thenAccept(result->result.left().orElseThrow(()->new IllegalStateException("Lunar chunk unavailable"))));
        preparation=futures;return true;
    }
    private boolean selectTouchdown(ServerLevel moon) {
        if (touchdownSelected) return true;
        var chunk = new ChunkPos(BlockPos.containing(landingX, 0, landingZ));
        var nominal = new Vec3(landingX,0,landingZ);
        double bestScore = Double.POSITIVE_INFINITY;
        BlockPos best = null;
        for (int dx=0; dx<16; dx++) for (int dz=0; dz<16; dz++) {
            int x=chunk.getMinBlockX()+dx, z=chunk.getMinBlockZ()+dz;
            int high=moon.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z), low=high;
            for (int sideX : new int[]{-4,4}) for (int sideZ : new int[]{-4,4}) {
                int foot=moon.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x+sideX,z+sideZ);
                high=Math.max(high,foot);low=Math.min(low,foot);
            }
            if (high-low>2) continue;
            boolean access=false;
            for (int offset : new int[]{0,-2,2,-3,3}) {
                int y=moon.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x+6,z+offset);
                if (Math.abs(y-high)<=2 && moon.getBlockState(new BlockPos(x+6,y-1,z+offset)).isFaceSturdy(
                        moon,new BlockPos(x+6,y-1,z+offset), net.minecraft.core.Direction.UP)) {
                    access=true;break;
                }
            }
            if (!access) continue;
            double score=(high-low)*40 + nominal.distanceToSqr(new Vec3(x,0,z));
            if (score<bestScore) { bestScore=score;best=new BlockPos(x,high,z); }
        }
        if (best==null) return false;
        landingX=best.getX()+.5;landingZ=best.getZ()+.5;groundY=best.getY();
        touchdownSelected=true;
        return true;
    }

    private void releaseMoonTicket(ServerLevel level) {
        var key = StationService.moon(level.getServer());
        var moon = key == null ? null : level.getServer().getLevel(key);
        if (moon != null) releaseMoon(moon);
    }

    private void retireFailedFlight(ServerLevel level) {
        releaseMoonTicket(level);
        sealTunnel();
        if (isVehicle()) return;
        var ledger = StationData.get(level.getServer());
        var home = ledger.station(station);
        if (home != null && getUUID().equals(home.lander)) {
            home.lander = null;
            ledger.setDirty();
        }
    }

    private boolean emergencyExit(ServerLevel level, ServerPlayer pilot) {
        Vec3 feet = null;
        if (level.dimension().equals(StationService.moon(level.getServer()))) {
            if (altitude <= 0) feet = surfaceAccess(level, pilot);
        } else {
            var home = StationData.get(level.getServer()).station(station);
            if (home != null && level.dimension().equals(StationService.host(level.getServer()))) {
                Vec3 vestibule = StationLunarPort.transfer(level, home, pilot);
                if (vestibule != null && vestibule.distanceToSqr(position()) < 48 * 48) feet = vestibule;
            }
        }
        if (feet == null) return false;
        SpaceTransit.authorized(pilot::stopRiding);
        pilot.teleportTo(feet.x, feet.y, feet.z);
        pilot.setDeltaMovement(Vec3.ZERO);
        pilot.fallDistance = 0;
        retireFailedFlight(level);
        return true;
    }

    private void releaseMoon(ServerLevel moon){
        var c=new ChunkPos(BlockPos.containing(landingX,0,landingZ));
        ForgeChunkManager.forceChunk(moon,IA.MODID,getUUID(),c.x,c.z,false,true);
    }
    private double burnMass(double dv) {
        double cargoMass = cargo.units() * cn.minerealms.ImmersiveAstra.hv.HvCargo.ITEM_MASS;
        return (1400 + cargoMass + propellant) * -Math.expm1(-dv / (345 * 9.80665));
    }
    private boolean cargoReserve(double dv) { return burnMass(dv) <= propellant; }
    private boolean burn(double dv) {
        double needed = burnMass(dv);
        if (needed > propellant) return false;
        propellant -= needed;
        used += needed;
        return true;
    }
    @Override public void tick(){
        if(isRemoved())return;
        super.tick();
        if(level().isClientSide){
            if(interpolationSteps>0)setPos(position().add(interpolation.subtract(position()).scale(1d/interpolationSteps--)));
            priorAttitude.set(drawnAttitude);
            drawnAttitude.slerp(LunarApproach.readAttitude(state()), .5f);
            LunarMeshData.collision(this,detached(),false,surfaceDoorOpen());
            return;
        }
        if (phase == Phase.FAILED) {
            if (level() instanceof ServerLevel world) {
                if (world.dimension().equals(StationService.moon(world.getServer())) && altitude > 0) {
                    if (isVehicle()) keepApproach(world, chunkPosition());
                    altitude = Math.max(0, altitude - 140);
                    setPos(landingX, groundY + 5 + altitude * (8000 - groundY - 5) / 100000, landingZ);
                }
                if (tickCount % 20 == 1) retireFailedFlight(world);
            }
            if (tickCount % 5 == 0) sync();
            return;
        }
        if(phase==Phase.LANDED)handling.tick(this,cargo::getStackInSlot,cargo::setStackInSlot,()->cargoReserve(1930));
        if (pressureTicks > 0 && --pressureTicks == 0 && phase == Phase.DOCKED) {
            var server = (ServerLevel) level();
            var home = StationData.get(server.getServer()).station(station);
            tunnelOpen = carrierId != null || home != null && cn.minerealms.ImmersiveAstra.station.StationLunarPort.cycle(server,home,true);
            tunnelIdle = tunnelOpen ? 240 : 0;
            sync();
        }
        if (tunnelOpen && --tunnelIdle <= 0) sealTunnel();
        tickCarrierCrossing((ServerLevel) level());
        if (cabinArrival > 0) {
            cabin = new Vec3(0, (LunarMeshData.SOCKET.y - 1.5) * (--cabinArrival / 28d), 0);
            if (cabinArrival == 0) { sealTunnel();seatCabin();sync(); }
        } else if(free && stationExitStart==null){cabin=cabin.add(input.scale(.08));cabin=new Vec3(Math.max(-1.4,Math.min(1.75,cabin.x)),
                phase == Phase.DOCKED && tickCount - lastExit <= 10 ? cabin.y : 0,Math.max(-1.1,Math.min(1.1,cabin.z)));}
        // Controls arrive at 20 Hz; brief network/render stalls must not restart a deliberate hold.
        if(cabinArrival==0&&tickCount-lastExit<=10&&safeEgress()&&getFirstPassenger() instanceof ServerPlayer p){
            if(++exitTicks>=60){
                if (phase == Phase.DOCKED) {
                    if (!transferToCarrier(p)) exitTicks = 60;
                } else {
                Vec3 exit=surfaceAccess((ServerLevel)level(),p);
                if(exit==null){exitTicks=0;p.displayClientMessage(Component.translatable("immersiveastra.lunar.egress.blocked"),true);}
                else{
                    SpaceTransit.authorized(p::stopRiding);p.teleportTo(exit.x,exit.y,exit.z);
                    p.setDeltaMovement(Vec3.ZERO);p.fallDistance=0;seatCabin();sync();
                    p.displayClientMessage(Component.translatable("immersiveastra.lunar.surface.access"),true);
                }
                }
            }
        }else {
            if (stationExitStart != null) sealTunnel();
            exitTicks=0;
        }
        if (phase == Phase.APPROACH || phase == Phase.PARKING || phase == Phase.DESCENT_BURN)
            keepApproach((ServerLevel) level(), chunkPosition());
        int steps=Boolean.getBoolean("astra.lunar.fixture")?StationService.verificationSteps:1;
        for(int i=0;i<steps&&!isRemoved();i++)if(!advance(.05))break;
        if(isRemoved())return;
        if(tickCount%5==0 || carrierEntry>0 || cabinArrival>0 || stationExitStart!=null
                || phase == Phase.APPROACH || phase == Phase.PARKING || phase == Phase.DESCENT_BURN)sync();
        LunarMeshData.collision(this,descentDetached,false,surfaceDoorOpen());
    }
    private boolean advance(double dt){
        ServerLevel level=(ServerLevel)level();var s=StationData.get(level.getServer()).station(station);if(s==null)return false;
        energy=Math.max(0,energy-dt*25);if(!getPassengers().isEmpty())oxygen=Math.max(0,oxygen-dt*.02*getPassengers().size());
        if ((phase == Phase.APPROACH || phase == Phase.DOCKED) && !level.dimension().equals(StationService.host(level.getServer()))) {
            enterStationOrbit(level, s);
            return false;
        }
        if (phase == Phase.DOCKED) {
            var frame = targetPort(level, s);
            if (frame == null) { sealTunnel(); return false; }
            if (approach.stage() != LunarApproach.Stage.LOCKED) {
                // Reacquire the real collar for a legacy lander saved at the old station offset.
                phase = Phase.APPROACH;
                approach.reset();
                return true;
            }
            approach.lock(frame);
            setPos(frame.landerRoot(LunarMeshData.SOCKET, approach.attitude(), LunarApproach.MATE_GAP));
            if (!habitableCabin() || carrierId != null && !carrier(level,s).habitableCabin()) sealTunnel();
            return false;
        }
        if(phase==Phase.LANDED||phase==Phase.FAILED||phase==Phase.PARKED)return false;
        if(energy<=0||oxygen<=0){failure="Life support depleted";phase=Phase.FAILED;return false;}
        elapsed+=dt;phaseTime+=dt;
        if(phase==Phase.DESCENT_BURN){
            var moonKey=StationService.moon(level.getServer());
            ServerLevel moon=moonKey==null?null:level.getServer().getLevel(moonKey);
            if(moon==null||preparation.isEmpty()&&!prepareMoon(level)
                    ||preparation.stream().anyMatch(CompletableFuture::isCompletedExceptionally)){
                if(moon!=null)releaseMoon(moon);
                return abortLunarPreparation("Moon landing chunks unavailable",dt);
            }
            if(preparation.stream().anyMatch(f->!f.isDone())){
                if(++preparationWait>600){releaseMoon(moon);return abortLunarPreparation("Moon landing preparation timed out",dt);}
                phaseTime=Math.max(0,phaseTime-dt);return false;
            }
            if (!selectTouchdown(moon)) {
                phase=phaseTime<=dt ? Phase.DOCKED : Phase.FAILED;
                failure="No landing site with a clear passenger exit";
                releaseMoon(moon);preparation=List.of();sync();return false;
            }
            if (!departureReady && !retreat(14, dt)) return phase != Phase.FAILED;
            departureReady = true;
            double burnTime = Math.min(dt, Math.max(0, 30 - descentBurnTime));
            if(burnTime>0&&!burn(1850*burnTime/30)){phase=Phase.FAILED;failure="Descent fuel exhausted";releaseMoon(moon);return false;}
            descentBurnTime += burnTime;
            if(descentBurnTime>=30){
                approach.reset();
                phase=Phase.DESCENDING;phaseTime=0;
                Entity next=SpaceTransit.move(this,moon,new Vec3(landingX,8000,landingZ));
                if(next instanceof LunarCraftEntity r){r.transfers++;r.sync();}
                else if(++transferFailures>=5){phase=Phase.FAILED;failure="Moon handoff rejected";releaseMoon(moon);}
                else {phase=Phase.DESCENT_BURN;phaseTime=30;}
                return false;
            }
        }else if(phase==Phase.DESCENDING){
            double gravity=4.9048695e12/Math.pow(1737400+altitude,2);double target=-Math.max(2,Math.min(1500,altitude*.08));
            vertical+=Math.max(-gravity,Math.min(8,(target-vertical)*.12))*dt;altitude=Math.max(0,altitude+vertical*dt);
            setPos(landingX,groundY+5+altitude*(8000-groundY-5)/100000,landingZ);
            if(altitude<=0){vertical=0;phase=Phase.LANDED;phaseTime=0;setPos(landingX,groundY+5,landingZ);}
        }else if(phase==Phase.ASCENT_BURN){
            if(!burn(1900*dt/25)){phase=Phase.FAILED;failure="Ascent fuel exhausted";return false;}
            vertical = Math.min(180, vertical + 6 * dt);
            altitude += vertical * dt;
            setPos(landingX,groundY+5+altitude*(8000-groundY-5)/100000,landingZ);
            if(phaseTime>=25){phase=Phase.ASCENDING;phaseTime=0;}
        }
        else if(phase==Phase.ASCENDING){
            vertical=Math.min(1300,vertical+10*dt);altitude=Math.min(100000,altitude+vertical*dt);setPos(landingX,groundY+5+altitude*(8000-groundY-5)/100000,landingZ);
            if (altitude >= 100000) {
                enterStationOrbit(level, s);
                return false;
            }
        } else if (phase == Phase.APPROACH) {
            var target = targetPort(level, s);
            if (target == null) { failure = "Waiting for the assigned docking collar"; return false; }
            var step = approach.navigate(position(), target, LunarMeshData.SOCKET, dt, propellant > 0);
            if (step.impulse() > 0 && !burn(step.impulse() * .22)) { failure = "RCS propellant exhausted"; return false; }
            failure = "";
            setPos(step.root());
            if (approach.stage() == LunarApproach.Stage.LOCKED) { phase = Phase.DOCKED; sealTunnel(); sync(); return false; }
        } else if (phase == Phase.PARKING) {
            if (retreat(15, dt)) {
                phase = Phase.PARKED;
                carrierId = null;
                approach.reset();
                sync();
                return false;
            }
            if (phase == Phase.FAILED) return false;
        }
        return true;
    }

    private void enterStationOrbit(ServerLevel source, StationData.Station station) {
        var server = source.getServer();
        var host = server.getLevel(StationService.host(server));
        if (host == null) return;
        StationService.keep(server, station, true);
        keepApproach(host, new ChunkPos(BlockPos.containing(station.berth())));
        var frame = targetPort(host, station);
        if (frame == null) {
            failure = "Waiting for the assigned docking collar in lunar orbit";
            return;
        }
        var arrival = frame.outside(LunarApproach.ENTRY_RANGE).add(0, -LunarMeshData.SOCKET.y, 0);
        keepApproach(host, new ChunkPos(BlockPos.containing(arrival)));
        var previousPhase = phase;
        failure = "";
        approach.reset();
        sealTunnel();
        phase = Phase.APPROACH;
        phaseTime = 0;
        if (source == host) {
            setPos(arrival);
        } else if (SpaceTransit.move(this, host, arrival) instanceof LunarCraftEntity lander) {
            if (source.dimension().equals(StationService.moon(server))) releaseMoon(source);
            lander.transfers++;
            lander.sync();
        } else if (++transferFailures >= 5) {
            phase = Phase.FAILED;
            failure = "Return handoff rejected";
        } else {
            phase = previousPhase;
        }
    }

    private boolean retreat(double distance, double dt) {
        if (parkingOrigin == null || parkingDirection == null) return true;
        var destination = parkingOrigin.add(parkingDirection.scale(distance));
        var target = position().subtract(parkingOrigin).dot(parkingDirection) >= 6
                ? new org.joml.Quaternionf() : approach.attitude();
        var step = approach.retreat(position(), destination, target, dt, propellant > 0);
        if (propellant <= 0 || !burn(step.impulse() * .22)) {
            phase = Phase.FAILED;
            failure = "RCS propellant exhausted";
            return false;
        }
        setPos(step.root());
        if (!approach.settled(position(), destination, target)) return false;
        approach.reset();
        return true;
    }

    private boolean abortLunarPreparation(String reason,double dt){
        phaseTime=Math.max(0,phaseTime-dt);
        phase=phaseTime>0?Phase.FAILED:Phase.DOCKED;
        failure=reason;preparation=List.of();sync();return false;
    }

    private void keepApproach(ServerLevel level, ChunkPos chunk) {
        // Keep the next chunk entity-ticking before the lander crosses into it.
        level.getChunkSource().addRegionTicket(APPROACH_TICKET, chunk, 3, getUUID());
        // Region tickets load chunks without resetting the empty-dimension entity tick timeout.
        level.resetEmptyTime();
    }
    @Override public InteractionResult interact(Player player,InteractionHand hand){
        if(hand!=InteractionHand.MAIN_HAND||!player.getUUID().equals(owner())&&!level().isClientSide)return InteractionResult.PASS;
        if(level().isClientSide)return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer pilot && player.isShiftKeyDown()
                && (phase == Phase.PARKED || phase == Phase.FAILED || phase == Phase.LANDED && sampled) && openCargo(pilot))
            return InteractionResult.CONSUME;
        return phase == Phase.LANDED && (player.isShiftKeyDown()?action(player,4):board(player))
                ? InteractionResult.CONSUME : InteractionResult.PASS;
    }
    @Override protected boolean canAddPassenger(Entity passenger){return CrewSeats.free(this,passenger,owner) || passenger instanceof Player&&passenger.getUUID().equals(owner)&&getPassengers().stream().noneMatch(p->p instanceof Player);}
    @Override protected void positionRider(Entity passenger,MoveFunction move){if(hasPassenger(passenger)){var t=state();Vec3 local=level().isClientSide?new Vec3(t.getDouble("CabinX"),t.getDouble("CabinY"),t.getDouble("CabinZ")):cabin;if (!(passenger instanceof Player)) local=CrewSeats.seat(this,passenger,true);Vec3 p=position().add(DockingPose.rotate(attitude(),local));move.accept(passenger,p.x,p.y,p.z);passenger.fallDistance=0;}}
    @Override public boolean isPickable(){return true;}
    @Override public boolean shouldRiderSit(){return !isCabinFree();}
    @Override public boolean isInvulnerableTo(net.minecraft.world.damagesource.DamageSource source){return true;}
    @Override public AABB getBoundingBoxForCulling(){return getBoundingBox().inflate(14);}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(){return NetworkHooks.getEntitySpawningPacket(this);}
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int steps,boolean teleport){interpolation=new Vec3(x,y,z);interpolationSteps=teleport?1:Math.max(1,Math.min(5,steps));}
    private void sync(){CompoundTag t=new CompoundTag();t.putString("Phase",phase.name());if(station!=null)t.putUUID("Station",station);if(owner!=null)t.putUUID("Owner",owner);t.putDouble("Altitude",altitude);t.putDouble("Propellant",propellant);t.putDouble("Used",used);t.putDouble("Oxygen",oxygen);t.putDouble("Energy",energy);t.putBoolean("Detached",descentDetached);t.putBoolean("Sampled",sampled);t.putBoolean("ReturnedFromSurface",transfers>=2);t.putBoolean("Free",free);t.putDouble("CabinX",cabin.x);t.putDouble("CabinY",cabin.y);t.putDouble("CabinZ",cabin.z);t.putInt("ExitTicks",exitTicks);t.putString("Failure",failure);approach.write(t);t.putBoolean("TunnelOpen",tunnelOpen);
        if(carrierId!=null)t.putUUID("Carrier",carrierId);
        t.putInt("PressureTicks",pressureTicks);
        t.putBoolean("DescentEngine",departureReady && phase==Phase.DESCENT_BURN);
        entityData.set(STATE,t);}
    @Override protected void addAdditionalSaveData(CompoundTag t){
        handling.save(t);
        sync();t.merge(state().copy());t.putInt("Schema",1);t.putDouble("Elapsed",elapsed);t.putDouble("PhaseTime",phaseTime);t.putDouble("Vertical",vertical);t.putDouble("GroundY",groundY);t.putDouble("LandingX",landingX);t.putDouble("LandingZ",landingZ);t.putInt("Transfers",transfers);t.put("Rendezvous",approach.save());t.putBoolean("TouchdownSelected",touchdownSelected);t.putBoolean("DepartureReady",departureReady);t.putDouble("DescentBurnTime",descentBurnTime);
        t.put("Cargo", cargo.serializeNBT());
        if(parkingOrigin!=null&&parkingDirection!=null){
            t.putDouble("ParkingX",parkingOrigin.x);t.putDouble("ParkingY",parkingOrigin.y);t.putDouble("ParkingZ",parkingOrigin.z);
            t.putDouble("OutX",parkingDirection.x);t.putDouble("OutY",parkingDirection.y);t.putDouble("OutZ",parkingDirection.z);
        }
    }
    @Override protected void readAdditionalSaveData(CompoundTag t){
        handling.load(t);
        try{if(t.getInt("Schema")!=1)throw new IllegalArgumentException();phase=Phase.valueOf(t.getString("Phase"));owner=t.getUUID("Owner");station=t.getUUID("Station");if(t.hasUUID("Carrier"))carrierId=t.getUUID("Carrier");approach.load(t.getCompound("Rendezvous"));touchdownSelected=t.getBoolean("TouchdownSelected");departureReady=t.getBoolean("DepartureReady");descentBurnTime=t.getDouble("DescentBurnTime");
        if(t.contains("ParkingX")){parkingOrigin=new Vec3(t.getDouble("ParkingX"),t.getDouble("ParkingY"),t.getDouble("ParkingZ"));
            parkingDirection=new Vec3(t.getDouble("OutX"),t.getDouble("OutY"),t.getDouble("OutZ")).normalize();}
        if(t.contains("Cargo"))cargo.deserializeNBT(t.getCompound("Cargo"));
        sealTunnel();
        altitude=t.getDouble("Altitude");propellant=t.getDouble("Propellant");used=t.getDouble("Used");oxygen=t.getDouble("Oxygen");energy=t.getDouble("Energy");descentDetached=t.getBoolean("Detached");sampled=t.getBoolean("Sampled");free=t.getBoolean("Free");
        cabin=free?Vec3.ZERO:new Vec3(0,.75,-.35);
        if(free&&t.contains("CabinX",99)&&t.contains("CabinY",99)&&t.contains("CabinZ",99)){
            double x=t.getDouble("CabinX"),y=t.getDouble("CabinY"),z=t.getDouble("CabinZ");
            if(Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z))cabin=new Vec3(Math.max(-1.4,Math.min(1.75,x)),Math.max(0,Math.min(.75,y)),Math.max(-1.1,Math.min(1.1,z)));
        }
        elapsed=t.getDouble("Elapsed");phaseTime=t.getDouble("PhaseTime");vertical=t.getDouble("Vertical");groundY=t.getDouble("GroundY");landingX=t.getDouble("LandingX");landingZ=t.getDouble("LandingZ");transfers=t.getInt("Transfers");failure=t.getString("Failure");if(!Double.isFinite(altitude+propellant+used+energy+oxygen+elapsed+groundY)||propellant<0||used<0||Math.abs(propellant+used-4563.2)>.1)throw new IllegalArgumentException();}catch(RuntimeException e){phase=Phase.FAILED;failure="Invalid saved lunar state";}sync();}
}
