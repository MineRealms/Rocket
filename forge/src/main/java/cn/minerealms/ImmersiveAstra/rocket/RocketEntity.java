package cn.minerealms.ImmersiveAstra.rocket;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import cn.minerealms.ImmersiveAstra.Config;
import cn.minerealms.ImmersiveAstra.dimension.FlightEnvironment;
import cn.minerealms.ImmersiveAstra.dimension.FlightRoute;
import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import cn.minerealms.ImmersiveAstra.dimension.SpaceDimension;
import cn.minerealms.ImmersiveAstra.flight.FlightMath;
import cn.minerealms.ImmersiveAstra.core.body.DestinationResolver;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import cn.minerealms.ImmersiveAstra.station.*;
import java.util.UUID;
import java.util.OptionalDouble;

public class RocketEntity extends Entity implements cn.minerealms.ImmersiveAstra.transition.FlightVehicle {
    private static final EntityDataAccessor<CompoundTag> TELEMETRY = SynchedEntityData.defineId(RocketEntity.class, EntityDataSerializers.COMPOUND_TAG);
    public static final Vec3 SEAT = new Vec3(0, -1.17, 0.9);
    private static final Vec3[] GUEST_POSITIONS = {new Vec3(-1.55, SEAT.y, SEAT.z), new Vec3(1.55, SEAT.y, SEAT.z)};
    private final UUID[] guests = new UUID[GUEST_POSITIONS.length];
    public static final Vec3 EYE = new Vec3(0, 0.45, 0.9);
    public static final Vec3 HATCH = new Vec3(4.7, -1.95, 0.85);
    private MissionPhase phase = MissionPhase.PAD;
    private int parts = RocketParts.STACK;
    private int phaseTicks, missionTicks, debrisAge, lastInputTick = -100, exitHeldTicks, lastExitTick = -100;
    private UUID flightId = UUID.randomUUID(), driver;
    private double padY, phaseStartY, fuel = 1, power = 1, pressure = 101.3, oxygen = 1, heat, rcs = 1, deorbitDeltaV;
    private boolean cabinFree, attitudeHold = true, lights = true, transferFrozen;
    private Vec3 cabinPosition = SEAT, cabinVelocity = Vec3.ZERO, input = Vec3.ZERO;
    private Vec3 angularVelocity=Vec3.ZERO,renderOffset=Vec3.ZERO;
    private float roll, pitch, yaw, pitchInput, yawInput, rollInput;
    private static final boolean TRACE_ASCENT = Boolean.getBoolean("immersiveastra.traceAscent");
    private int interpolationSteps;
    private Vec3 interpolationTarget=Vec3.ZERO;
    private final Quaternionf clientAttitude=new Quaternionf(), previousAttitude=new Quaternionf();
    private Vec3 clientCabin=SEAT, previousCabin=SEAT;
    private boolean renderInitialized;
    private MissionPhase clientPhase=MissionPhase.PAD;
    private int clientPhaseAge, lastPhaseSnapshot;
    private final OrbitalNavigation navigation = new OrbitalNavigation();
    private OptionalDouble cachedSurface=OptionalDouble.empty();
    private ServerLevel surfaceLevel;
    private int surfaceTick=-1;
    private double surfaceX,surfaceZ;
    private Vec3 surfaceExtent=Vec3.ZERO;
    private ResourceKey<Level> destinationOverride;
    public static final int GROUND_FUEL=10_000,GROUND_OXIDIZER=16_000;
    public static final long GROUND_ENERGY=2_000_000;
    private BlockPos groundController;
    private UUID groundSite;
    private UUID crewStation;
    private UUID freightOwner,freightStation;
    private BlockPos freightBerth;
    private ResourceKey<Level> freightHome;
    private boolean freightServiced, stationSupply;
    public boolean launchCrewReady(){
        return freightOwner == null ? driver != null && getPassengers().stream().anyMatch(rider -> driver.equals(rider.getUUID()))
                : getPassengers().isEmpty();
    }
    public UUID freightTarget() { return freightStation; }

    public boolean freightFor(UUID owner, UUID station) {
        return owner != null && owner.equals(freightOwner) && station != null && station.equals(freightStation)
                && phase == MissionPhase.ORBIT && isPrimaryCraft() && getPassengers().isEmpty();
    }
    public boolean armFreight(cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexMachine controller, UUID owner, UUID station) {
        return armFreight(controller, owner, station, false);
    }

    public boolean armFreight(cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexMachine controller,UUID owner,UUID station, boolean supply){
        if(!(level() instanceof ServerLevel server) || phase!=MissionPhase.PAD || owner==null || controller==null
                || !getPassengers().isEmpty() || controller.getLevel()!=level() || !controller.commissioned()
                || !controller.siteId().equals(groundSite) || !controller.getPos().equals(groundController)
                || controller.rocket()!=this || !groundLoaded())return false;
        var registered=cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets.get(server.getServer()).registered(server,groundController);
        if(registered==null || !owner.equals(registered.owner()))return false;
        var route=cn.minerealms.ImmersiveAstra.station.StationData.get(server.getServer()).station(station);
        BlockPos berth;
        if (supply) {
            berth = S50Supply.destination(server, station, owner);
            if (berth == null) return false;
        } else {
            if (!cn.minerealms.ImmersiveAstra.elevator.HeavyElevatorConstruction.accepts(server, route, owner)) return false;
            berth = BlockPos.containing(route.berth());
        }
        freightOwner = owner;
        freightStation = station;
        freightHome = server.dimension();
        freightBerth = berth;
        freightServiced = false;
        stationSupply = supply;
        return true;
    }
    public void cancelFreight(){
        if(phase==MissionPhase.PAD && freightOwner!=null){
            if(level() instanceof ServerLevel server)S50FreightLeases.end(server,getUUID());
            freightOwner=null;freightStation=null;freightHome=null;freightBerth=null;freightServiced=false;stationSupply=false;
        }
    }
    private boolean tickFreight(ServerLevel server){
        var host=cn.minerealms.ImmersiveAstra.station.StationService.host(server.getServer());
        if(phase==MissionPhase.COAST && server.dimension().equals(freightHome) && getY()>=Config.flightTransitionAltitude){
            var target=server.getServer().getLevel(host);
            if(target!=null && target.hasChunkAt(freightBerth)){
                Vec3 arrival=Vec3.atCenterOf(freightBerth).add(0,42,0);
                var moved=cn.minerealms.ImmersiveAstra.lunar.SpaceTransit.move(this,target,arrival);
                if(moved instanceof RocketEntity next){next.phase(next.navigation.safeOrbit()?MissionPhase.ORBIT:MissionPhase.SPS_SETTLE);next.setDeltaMovement(Vec3.ZERO);}
            }
            return true;
        }
        if(phase==MissionPhase.ORBIT && server.dimension().equals(host)){
            var berth=Vec3.atCenterOf(freightBerth);var delta=berth.subtract(position());
            if(delta.length()>1){var step=delta.normalize().scale(Math.min(.3,delta.length()));setPos(position().add(step));setDeltaMovement(step);}
            else{
                setDeltaMovement(Vec3.ZERO);
                if (!freightServiced) {
                    if (stationSupply) S50Supply.receive(server, this, freightStation, freightOwner);
                    else {
                        var route = cn.minerealms.ImmersiveAstra.station.StationData.get(server.getServer()).station(freightStation);
                        cn.minerealms.ImmersiveAstra.elevator.HeavyElevatorConstruction.receive(server, this, route, freightOwner);
                    }
                    freightServiced = true;
                }
                seat();deorbitDeltaV=0;phase(MissionPhase.SPS_SETTLE);
            }
            sync();return true;
        }
        if(phase==MissionPhase.REENTRY && !server.dimension().equals(freightHome)){
            var home=server.getServer().getLevel(freightHome);BlockPos landing=groundController.offset(32,0,0);
            if(home!=null && home.hasChunkAt(landing))
                cn.minerealms.ImmersiveAstra.lunar.SpaceTransit.move(this,home,new Vec3(landing.getX()+.5,padY+1050,landing.getZ()+.5));
            return true;
        }
        if(phase==MissionPhase.LANDED){
            S50FreightLeases.end(server,getUUID());freightOwner=null;freightStation=null;freightHome=null;freightBerth=null;
            stationSupply=false;
        }
        return false;
    }
    private int loadedFuel,loadedOxidizer;
    private long loadedEnergy;
    private final net.minecraftforge.items.ItemStackHandler cargo=new net.minecraftforge.items.ItemStackHandler(27);
    private ResourceKey<Level> missionDestination;
    private RocketHatchEntity hatchInteraction;

    public RocketEntity(EntityType<? extends RocketEntity> type, Level level) { super(type, level); noCulling = true; }
    @Override public void remove(RemovalReason reason) {
        // A transaction's provisional transfer copy has never ticked; its rollback
        // must not retire the original vessel with the same UUID.
        if(reason.shouldDestroy()&&tickCount>0&&isPrimaryCraft()&&groundSite!=null&&level() instanceof ServerLevel server)
            cn.minerealms.ImmersiveAstra.launch.RetiredVehicles.get(server).retire(getUUID());
        if (reason.shouldDestroy() && tickCount > 0 && level() instanceof ServerLevel server) freeCrewBerth(server);
        if(reason.shouldDestroy() && freightOwner!=null && tickCount>0 && level() instanceof ServerLevel server)S50FreightLeases.end(server,getUUID());
        if(hatchInteraction!=null){hatchInteraction.discard();hatchInteraction=null;}
        super.remove(reason);
    }
    @Override protected void defineSynchedData() { entityData.define(TELEMETRY, new CompoundTag()); }
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }
    @Override public boolean isPickable() { return true; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean isNoGravity() { return true; }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 8192.0*8192.0; }
    @Override protected boolean canAddPassenger(Entity passenger) {
        if (!isPrimaryCraft() || !(passenger instanceof Player) || freightOwner != null || getPassengers().size() >= 3) return false;
        return getPassengers().isEmpty() || passenger.getUUID().equals(driver) || guestSeat(passenger.getUUID()) >= 0;
    }

    public boolean invitePassenger(ServerPlayer pilot, UUID guest) {
        if (pilot.getVehicle() != this || !pilot.getUUID().equals(driver) || guest.equals(driver)
                || freightOwner != null || !(phase == MissionPhase.PAD || phase == MissionPhase.LANDED)) return false;
        if (guestSeat(guest) >= 0) return true;
        for (int i = 0; i < guests.length; i++) {
            UUID prior = guests[i];
            if (prior != null && getPassengers().stream().anyMatch(rider -> prior.equals(rider.getUUID()))) continue;
            guests[i] = guest;
            sync();
            return true;
        }
        return false;
    }

    private int guestSeat(UUID id) {
        for (int i = 0; i < guests.length; i++) {
            UUID guest = level().isClientSide ? telemetry().hasUUID("Guest" + i) ? telemetry().getUUID("Guest" + i) : null : guests[i];
            if (id.equals(guest)) return i;
        }
        return -1;
    }

    public boolean leavePassengerSeat(ServerPlayer passenger) {
        if (passenger.getVehicle() != this || passenger.getUUID().equals(driver)
                || !(phase == MissionPhase.PAD || phase == MissionPhase.LANDED)
                || transferFrozen || !(level() instanceof ServerLevel server)
                || !CapsuleSafety.safeExit(server, passenger, egressPosition())) return false;
        RocketEvents.withAuthorizedDismount(this, passenger::stopRiding);
        Vec3 exit = egressPosition();
        passenger.teleportTo(exit.x, exit.y, exit.z);
        passenger.setDeltaMovement(Vec3.ZERO);
        passenger.fallDistance = 0;
        return true;
    }
    @Override public boolean shouldRiderSit() { return !isCabinFree(); }
    @Override public double getPassengersRidingOffset() { return SEAT.y; }
    @Override public AABB getBoundingBoxForCulling() { return new AABB(getX()-24, getY()-120, getZ()-24, getX()+24, getY()+42, getZ()+24); }

    public boolean isPrimaryCraft() { return phase() != MissionPhase.DEBRIS; }
    public boolean habitableCabin() {
        return isPrimaryCraft()&&!isRemoved()&&Double.isFinite(pressure)&&pressure>=70
                &&Double.isFinite(oxygen)&&oxygen>0&&Double.isFinite(power)&&power>0
                &&!(cabinFree&&(phase==MissionPhase.PAD||phase==MissionPhase.LANDED))
                &&(parts&RocketParts.CM)!=0;
    }
    public UUID flightId() { return level().isClientSide && telemetry().hasUUID("FlightId") ? telemetry().getUUID("FlightId") : flightId; }
    public UUID driverId() { return level().isClientSide ? telemetry().hasUUID("Driver")?telemetry().getUUID("Driver"):null : driver; }
    public MissionPhase phase() {
        if (!level().isClientSide) return phase;
        int value = entityData.get(TELEMETRY).getInt("Phase");
        return MissionPhase.values()[Math.max(0, Math.min(MissionPhase.values().length - 1, value))];
    }
    public int parts() { return level().isClientSide ? telemetry().getInt("Parts") : parts; }
    public boolean isCabinFree() { return level().isClientSide ? telemetry().getBoolean("CabinFree") : cabinFree; }
    public CompoundTag telemetry() { return entityData.get(TELEMETRY); }
    public float roll() { return level().isClientSide ? telemetry().getFloat("Roll") : roll; }
    public float pitch() { return level().isClientSide ? telemetry().getFloat("Pitch") : pitch; }
    public float yaw() { return level().isClientSide ? telemetry().getFloat("Yaw") : yaw; }
    public Vec3 rcsDemand() {
        if (level().isClientSide) {
            CompoundTag t = telemetry();
            return new Vec3(t.getDouble("RcsDemandX"), t.getDouble("RcsDemandY"), t.getDouble("RcsDemandZ"));
        }
        if (rcs <= 0) return Vec3.ZERO;
        if (phase == MissionPhase.SPS_SETTLE) return new Vec3(Math.signum(net.minecraft.util.Mth.wrapDegrees(-90-pitch)), 0, Math.signum(net.minecraft.util.Mth.wrapDegrees(-roll)));
        if (phase == MissionPhase.SM_SEPARATION) return new Vec3(Math.signum(net.minecraft.util.Mth.wrapDegrees(-pitch)), 0, Math.signum(net.minecraft.util.Mth.wrapDegrees(-roll)));
        if (phase == MissionPhase.COAST) return new Vec3(Math.signum(net.minecraft.util.Mth.wrapDegrees(90-pitch)),0,0);
        return phase == MissionPhase.ORBIT && !cabinFree ? new Vec3(pitchInput, yawInput, rollInput) : Vec3.ZERO;
    }
    public float engineThrottle(float partialTick) {
        MissionPhase current = phase();
        float age = phaseAge(partialTick);
        if (current == MissionPhase.COUNTDOWN) return Math.max(0, Math.min(1, (age - 140) / 60));
        if(current==MissionPhase.ASCENT1)return 1;
        return current.thrusting() ? Math.min(1, (age + 1) / 25) : 0;
    }
    public float adapterOpening(float partialTick) {
        if ((parts() & RocketParts.PANELS) == 0 && phase() != MissionPhase.DEBRIS) return 0;
        if (phase() == MissionPhase.SLA_DEPLOY) return FlightMath.smoothRange(phaseAge(partialTick), 0, 80);
        return phase() == MissionPhase.DEBRIS && (parts() & RocketParts.PANELS) != 0 ? 1 : 0;
    }
    public Quaternionf attitude() { return new Quaternionf().rotationYXZ((float)Math.toRadians(yaw()), (float)Math.toRadians(pitch()), (float)Math.toRadians(roll())); }
    private float phaseAge(float partialTick) { return (level().isClientSide && renderInitialized ? clientPhaseAge : level().isClientSide ? telemetry().getInt("PhaseTicks") : phaseTicks)+partialTick; }
    public Quaternionf renderAttitude(float partialTick) { return level().isClientSide && renderInitialized ? new Quaternionf(previousAttitude).slerp(clientAttitude,partialTick) : attitude(); }
    public Vec3 renderPosition(float partialTick) {
        return new Vec3(net.minecraft.util.Mth.lerp(partialTick,xOld,getX()),net.minecraft.util.Mth.lerp(partialTick,yOld,getY()),net.minecraft.util.Mth.lerp(partialTick,zOld,getZ()));
    }
    public Vec3 renderLocalToWorld(Vec3 local,float partialTick) {
        Vector3f v=renderAttitude(partialTick).transform(new Vector3f((float)local.x,(float)local.y,(float)local.z));
        return renderPosition(partialTick).add(v.x,v.y,v.z);
    }
    public Vec3 renderEye(float partialTick) { return renderEye(partialTick, null); }

    public Vec3 renderEye(float partialTick, Entity rider) {
        int guest = rider == null ? -1 : guestSeat(rider.getUUID());
        if (guest >= 0 && !rider.getUUID().equals(driverId()))
            return renderLocalToWorld(GUEST_POSITIONS[guest].add(0, 1.62, 0), partialTick);
        Vec3 cabin=level().isClientSide && renderInitialized ? previousCabin.lerp(clientCabin,partialTick) : cabinPosition();
        return renderLocalToWorld(cabin.add(0,1.62,0),partialTick);
    }
    public void initializeClientHandoff(CompoundTag mission) {
        if (!level().isClientSide) return;
        // The tracked spawn can replace the provisional craft before metadata or its first tick.
        if (telemetry().isEmpty()) entityData.set(TELEMETRY, mission.copy());
        setOldPosAndRot();
        interpolationSteps = 0;
        clientAttitude.set(attitude()); previousAttitude.set(clientAttitude);
        clientCabin = cabinPosition(); previousCabin = clientCabin;
        clientPhase = phase(); clientPhaseAge = lastPhaseSnapshot = telemetry().getInt("PhaseTicks");
        renderInitialized = true;
    }
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int steps,boolean teleport) {
        if(!level().isClientSide){super.lerpTo(x,y,z,yaw,pitch,steps,teleport);return;}
        Vec3 nextTarget = new Vec3(x, y, z);
        // The tracker periodically sends an absolute packet even in continuous flight.
        // Compare two network samples, not the smoothed position several ticks behind.
        boolean continuous = teleport && renderInitialized && interpolationSteps > 0
                && isAscentSample(phase(), interpolationTarget, nextTarget)
                && position().distanceToSqr(nextTarget) <= 16 * 16;
        if (TRACE_ASCENT && teleport) {
            com.mojang.logging.LogUtils.getLogger().info(
                    "IA ascent sync entity={} phase={} tick={} clientY={} lastY={} targetY={} remaining={} steps={} continuous={}",
                    getId(), phase(), tickCount, getY(), interpolationTarget.y, y, interpolationSteps, steps, continuous);
        }
        interpolationTarget = nextTarget;
        if((teleport && !continuous) || position().distanceToSqr(interpolationTarget)>256*256){
            setPos(x,y,z);setOldPosAndRot();interpolationSteps=0;
        }else interpolationSteps=Math.max(1,steps);
    }
    private static boolean isAscentSample(MissionPhase phase, Vec3 previous, Vec3 next) {
        if (phase != MissionPhase.ASCENT1 && phase != MissionPhase.ASCENT2 && phase != MissionPhase.ASCENT3) return false;
        // Ascent is vertical. Allow for the 1/4096 block coordinate quantization.
        return Math.abs(next.x - previous.x) < 0.001 && Math.abs(next.z - previous.z) < 0.001
                && next.y > previous.y && next.y - previous.y <= 4;
    }
    private void clientTick() {
        if(interpolationSteps>0){setPos(position().lerp(interpolationTarget,1.0/interpolationSteps));interpolationSteps--;}
        Quaternionf target=attitude();
        if(!renderInitialized){clientAttitude.set(target);previousAttitude.set(target);clientCabin=cabinPosition();previousCabin=clientCabin;renderInitialized=true;}
        else{previousAttitude.set(clientAttitude);clientAttitude.slerp(target,.65f);previousCabin=clientCabin;clientCabin=clientCabin.lerp(cabinPosition(),.5);}
        int snapshot=telemetry().getInt("PhaseTicks");
        if(clientPhase!=phase() || snapshot<lastPhaseSnapshot){clientPhase=phase();clientPhaseAge=snapshot;}
        else clientPhaseAge=Math.max(clientPhaseAge+1,snapshot);
        lastPhaseSnapshot=snapshot;
    }
    public Vec3 renderOffset(){if(!level().isClientSide)return renderOffset;var t=telemetry();return new Vec3(t.getDouble("RenderX"),t.getDouble("RenderY"),t.getDouble("RenderZ"));}
    public Vec3 localToWorld(Vec3 local) {
        Vector3f v = attitude().transform(new Vector3f((float)local.x, (float)local.y, (float)local.z));
        return position().add(v.x, v.y, v.z);
    }
    public Vec3 cabinPosition() {
        if (!level().isClientSide) return cabinPosition;
        CompoundTag t = telemetry(); return new Vec3(t.getDouble("CabinX"), t.getDouble("CabinY"), t.getDouble("CabinZ"));
    }
    public Vec3 eyePosition() { return localToWorld(cabinPosition().add(0, 1.62, 0)); }
    private ServerPlayer pilot() {
        for (Entity rider : getPassengers())
            if (rider instanceof ServerPlayer player && player.getUUID().equals(driver)) return player;
        return null;
    }

    public boolean canCrossBoundary() { MissionPhase p=phase(); return isPrimaryCraft() && !isCabinFree() && pilot() != null && (p == MissionPhase.COAST || p == MissionPhase.ORBIT || p == MissionPhase.REENTRY); }
    @Override public boolean canPrepareBoundary() {
        boolean approaching = switch (phase()) {
            case ASCENT3, THIRD_STAGE_COAST, SLA_DEPLOY, CSM_SEPARATION -> true;
            default -> false;
        };
        return canCrossBoundary() || approaching && isPrimaryCraft() && !isCabinFree()
                && pilot() != null;
    }
    public void beforeTransfer() { seat(); transferFrozen = true; }
    public void afterTransfer() { transferFrozen = false; hasImpulse = true; sync(); }
    public void setTransferFrozen(boolean frozen) { transferFrozen = frozen; }
    @Override public void setTransferHeld(boolean held) {
        transferFrozen=held;
        if(held)seat();
    }

    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || !isPrimaryCraft()) return InteractionResult.PASS;
        if (!level().isClientSide) board(player);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    public boolean board(Player player) {
        if (freightOwner!=null && phase!=MissionPhase.LANDED)return false;
        if (!(phase == MissionPhase.PAD || phase == MissionPhase.LANDED)
                || !player.isAlive() || player.isSpectator()) return false;
        boolean guest = guestSeat(player.getUUID()) >= 0 && !player.getUUID().equals(driver);
        if (guest ? driver == null : driver != null && !player.getUUID().equals(driver) && isVehicle()) return false;
        if (guest && getPassengers().stream().noneMatch(rider -> rider.getUUID().equals(driver))) return false;
        if(groundController!=null&&player.position().distanceToSqr(localToWorld(HATCH))>25&&!player.hasPermissions(2))return false;
        if(player.isPassenger()&&!(player.getVehicle() instanceof LaunchPadEntity))return false;
        if (!canAddPassenger(player) || !player.startRiding(this,true))return false;
        if (!guest) {
            if (!player.getUUID().equals(driver)) java.util.Arrays.fill(guests, null);
            driver = player.getUUID();
            seat();
            refreshDestination();
        }
        player.setYRot(yaw + 180);
        player.setXRot(0);
        sync();
        return true;
    }

    public ResourceKey<Level> destinationOverride() { return destinationOverride; }

    private void refreshDestination() {
        if (level().isClientSide) return;
        var player = pilot();
        if (player == null) { destinationOverride = missionDestination; return; }
        ResourceKey<Level> found = null;
        for (ItemStack stack : player.getInventory().items) {
            found = DestinationResolver.fromItem(stack);
            if (found != null) break;
        }
        if (found == null) found = DestinationResolver.fromItem(player.getOffhandItem());
        destinationOverride = found!=null?found:missionDestination;
    }

    @Override protected void positionRider(Entity passenger, MoveFunction move) {
        if (!hasPassenger(passenger)) return;
        int guest = passenger.getUUID().equals(driverId()) ? -1 : guestSeat(passenger.getUUID());
        Vec3 target = localToWorld(guest < 0 ? cabinPosition() : GUEST_POSITIONS[guest]);
        move.accept(passenger, target.x, target.y, target.z);
        passenger.fallDistance = 0;
    }

    // Keep the action results stable for integrations and translate them at the player boundary.
    static Component feedback(String result) {
        if (result.startsWith("Test state: "))
            return Component.translatable("ia.outreach.rocket.test",
                    Component.translatable("immersiveastra.phase." + result.substring("Test state: ".length())));
        String key = switch (result) {
            case "Launch is only available on the pad" -> "pad";
            case "Board the capsule first" -> "board";
            case "Ground launch sequence requested" -> "sequence";
            case "Ground launch interlocks are not satisfied" -> "interlocks";
            case "Countdown started" -> "countdown";
            case "A safe orbit is required" -> "orbit";
            case "Crew transfer unavailable" -> "transfer";
            case "RCS turning to retrograde; SPS ignition is interlocked" -> "retrograde";
            case "Docked" -> "docked";
            case "Restraints secured" -> "secured";
            case "Cabin movement is interlocked during flight operations" -> "locked";
            case "Restraints released" -> "released";
            case "Attitude hold enabled" -> "hold";
            case "Manual RCS enabled" -> "manual";
            case "Ground operations held" -> "ground_hold";
            case "Recovery test requires Overworld" -> "overworld";
            case "Recovery test requires loaded terrain beneath the entire capsule" -> "terrain";
            case "Unknown state" -> "unknown";
            default -> null;
        };
        return key == null ? Component.literal(result) : Component.translatable("ia.outreach.rocket." + key);
    }

    public String launch() {
        if (phase != MissionPhase.PAD) return "Launch is only available on the pad";
        if (!launchCrewReady()) return "Board the capsule first";
        if(groundController!=null) {
            var site=cn.minerealms.ImmersiveAstra.launch.GroundOperations.get(level(),groundController);
            return site!=null&&site.siteId().equals(groundSite)&&site.requestLaunch(this)?"Ground launch sequence requested":"Ground launch interlocks are not satisfied";
        }
        return beginCountdown();
    }
    private String beginCountdown() {
        refreshDestination();
        seat(); missionTicks=0; phase(MissionPhase.COUNTDOWN); return "Countdown started";
    }
    public boolean beginGroundCountdown(UUID siteId) {
        if(!siteId.equals(groundSite)||phase!=MissionPhase.PAD||!launchCrewReady()||!groundLoaded())return false;
        var site=cn.minerealms.ImmersiveAstra.launch.GroundOperations.get(level(),groundController);
        if(site==null||!site.commissioned()||site.pad()==null||!site.pad().parked()||!site.pad().bridgeStowed())return false;
        if(freightOwner!=null && level() instanceof ServerLevel server)
            S50FreightLeases.begin(server,getUUID(),groundController,blockPosition(),freightBerth);
        fuel=1;power=1;rcs=1;beginCountdown();return true;
    }
    public void holdGround() { if(phase==MissionPhase.COUNTDOWN){phase(MissionPhase.PAD);cancelFreight();} }
    public void configureGround(BlockPos pos,UUID site) { groundController=pos.immutable();groundSite=site;fuel=0;power=0; }
    public void setGroundFacing(Quaternionf rotation) {
        var forward=rotation.transform(new Vector3f(0,0,1));yaw=(float)Math.toDegrees(Math.atan2(forward.x,forward.z));pitch=roll=0;sync();
    }
    public UUID groundSite() { return groundSite; }
    public int loadedFuel() { return loadedFuel; }
    public int loadedOxidizer() { return loadedOxidizer; }
    public long loadedEnergy() { return loadedEnergy; }
    public boolean groundLoaded() { return loadedFuel>=GROUND_FUEL&&loadedOxidizer>=GROUND_OXIDIZER&&loadedEnergy>=GROUND_ENERGY; }
    public void addGroundResources(int fuelMb,int oxygenMb,long energy) {
        if(phase!=MissionPhase.PAD)return;
        loadedFuel=Math.max(0,Math.min(GROUND_FUEL,loadedFuel+fuelMb));loadedOxidizer=Math.max(0,Math.min(GROUND_OXIDIZER,loadedOxidizer+oxygenMb));loadedEnergy=Math.max(0,Math.min(GROUND_ENERGY,loadedEnergy+energy));
        fuel=Math.min(loadedFuel/(double)GROUND_FUEL,loadedOxidizer/(double)GROUND_OXIDIZER);power=loadedEnergy/(double)GROUND_ENERGY;
        sync();
    }
    public net.minecraftforge.items.ItemStackHandler cargo() { return cargo; }
    public boolean releaseGroundConnections(){return phase==MissionPhase.COUNTDOWN&&phaseTicks>=190;}
    public void missionDestination(ResourceKey<Level> target) { missionDestination=target;destinationOverride=target; }
    public boolean dockCrew(ServerPlayer actor, UUID target) {
        var level = actor.serverLevel();
        if (pilot() != actor || freightOwner != null || crewStation != null || phase != MissionPhase.ORBIT
                || cabinFree || transferFrozen || !navigation.safeOrbit() || !habitableCabin()
                || !level.dimension().equals(StationService.host(actor.server))) return false;
        var station = StationData.get(actor.server).station(target);
        if (!StationPassengerPorts.heavyReady(level, station, this)
                || getPassengers().stream().anyMatch(rider -> !station.accessible(rider.getUUID()))) return false;
        var berths = StationBerths.get(actor.server);
        if (berths.reserve(target, getUUID(), StationBerths.Port.P3) == null) return false;
        crewStation = target;
        for (var rider : getPassengers()) {
            if (rider instanceof ServerPlayer player) StationService.allowSiteTransition(player);
        }
        setPos(StationPassengerPorts.heavyPosition(station));
        setDeltaMovement(Vec3.ZERO);
        angularVelocity = Vec3.ZERO;
        pitch = roll = yaw = 0;
        berths.moor(target, getUUID());
        station.dock(getUUID(), 20_000);
        StationService.keep(actor.server, station, true);
        StationData.get(actor.server).setDirty();
        sync();
        return true;
    }

    private StationData.Station crewDock(ServerPlayer actor) {
        var level = actor.serverLevel();
        if (crewStation == null || level != level() || phase != MissionPhase.ORBIT || !habitableCabin()
                || !actor.isAlive() || actor.isSpectator() || !level.dimension().equals(StationService.host(actor.server))) return null;
        var station = StationData.get(actor.server).station(crewStation);
        if (!StationBerths.get(actor.server).moored(crewStation, getUUID(), StationBerths.Port.P3) || station == null
                || !station.docked.contains(getUUID()) || !station.accessible(actor.getUUID())
                || !StationPassengerPorts.heavyReady(level, station, this)
                || position().distanceToSqr(StationPassengerPorts.heavyPosition(station)) > .01) return null;
        return station;
    }

    public boolean boardCrew(ServerPlayer actor) {
        var station = crewDock(actor);
        if (station == null || actor.isPassenger() || !actor.blockPosition().closerThan(station.core(), 5)
                || !StationService.habitable(actor)
                || !actor.getUUID().equals(driver) && guestSeat(actor.getUUID()) < 0
                || !canAddPassenger(actor) || !actor.startRiding(this, true)) return false;
        sync();
        return true;
    }

    public boolean leaveCrew(ServerPlayer actor) {
        var station = crewDock(actor);
        if (station == null || actor.getVehicle() != this) return false;
        var level = actor.serverLevel();
        Vec3 feet = null;
        for (int x : new int[]{2, 3, 1}) {
            var candidate = Vec3.atBottomCenterOf(station.anchor().offset(x, 1, 2));
            if (cn.minerealms.ImmersiveAstra.station.airlock.StationPressure.habitable(level, station, candidate.add(0, 1.6, 0))
                    && CapsuleSafety.clearExit(level, actor, candidate, true)
                    && level.getEntitiesOfClass(ServerPlayer.class, actor.getBoundingBox().move(candidate.subtract(actor.position()))).isEmpty()) {
                feet = candidate;
                break;
            }
        }
        if (feet == null) return false;
        RocketEvents.withAuthorizedDismount(this, actor::stopRiding);
        if (actor.getVehicle() == this) return false;
        actor.teleportTo(feet.x, feet.y, feet.z);
        actor.setDeltaMovement(Vec3.ZERO);
        actor.fallDistance = 0;
        return true;
    }

    private void freeCrewBerth(ServerLevel level) {
        if (crewStation == null) return;
        var data = StationData.get(level.getServer());
        var station = data.station(crewStation);
        if (station != null) {
            station.undock(getUUID());
            data.setDirty();
        }
        StationBerths.get(level.getServer()).release(crewStation, getUUID());
        crewStation = null;
    }

    public boolean returnCrew(ServerPlayer actor) {
        if (pilot() != actor || crewStation == null || actor.isSpectator() || !actor.isAlive()) return false;
        deorbit();
        return phase == MissionPhase.SPS_SETTLE;
    }

    public String deorbit() {
        if (phase != MissionPhase.ORBIT || (!navigation.safeOrbit() && !arrivedFromNonLegacyRoute()))
            return "A safe orbit is required";
        if (crewStation != null) {
            var pilot = pilot();
            var target = pilot == null ? null : crewDock(pilot);
            if (target == null || getPassengers().stream().anyMatch(rider -> !target.accessible(rider.getUUID())))
                return "Crew transfer unavailable";
            freeCrewBerth(pilot.serverLevel());
        }
        seat(); deorbitDeltaV = 0; phase(MissionPhase.SPS_SETTLE); return "RCS turning to retrograde; SPS ignition is interlocked";
    }
    public void seat() { cabinFree = false; cabinPosition = SEAT; cabinVelocity = Vec3.ZERO; input = Vec3.ZERO; }
    public String toggleCabin() {
        if (crewStation != null) return "Docked";
        if (cabinFree) { seat(); sync(); return "Restraints secured"; }
        if (!(phase == MissionPhase.PAD || phase == MissionPhase.LANDED || phase == MissionPhase.ORBIT)) return "Cabin movement is interlocked during flight operations";
        cabinFree = true; cabinPosition=new Vec3(0,-1.95,0.1); cabinVelocity=Vec3.ZERO;sync(); return "Restraints released";
    }

    public void control(ServerPlayer sender, int sequence, int action, float x, float y, float z, float rx, float ry, float rz, boolean exitHeld) {
        if (sender.getVehicle() != this || !sender.getUUID().equals(driver) || sequence < 0 || sequence>1_000_000_000) return;
        // Several ordered packets can arrive in one server tick after a stall.
        // Network sequence and rate checks already bound them; dropping one here loses button actions.
        lastInputTick = tickCount;
        input = new Vec3(clamp(x), clamp(y), clamp(z)); pitchInput = clamp(rx); yawInput = clamp(ry); rollInput = clamp(rz);
        if (exitHeld && safeEgress(sender)) { lastExitTick = tickCount; } else { exitHeldTicks = 0; lastExitTick = -100; }
        String result = null;
        switch (action) {
            case 1 -> result = launch();
            case 2 -> result = toggleCabin();
            case 3 -> result = deorbit();
            case 4 -> { attitudeHold = !attitudeHold; result = attitudeHold ? "Attitude hold enabled" : "Manual RCS enabled"; }
            case 5 -> { lights = !lights; }
            case 6 -> { seat(); result = "Restraints secured"; }
            case 7 -> { holdGround();if(groundController!=null){var site=cn.minerealms.ImmersiveAstra.launch.GroundOperations.get(level(),groundController);if(site!=null)site.action(3);}result="Ground operations held"; }
            default -> {}
        }
        if (result != null) sender.displayClientMessage(feedback(result), true);
        if(action!=0)sync();
    }
    private static float clamp(float value) { return Float.isFinite(value) ? Math.max(-1, Math.min(1, value)) : 0; }

    public double pressureHatchRetraction() {
        int cycle = level().isClientSide ? telemetry().getInt("ExitTicks") : exitHeldTicks;
        return net.minecraft.util.Mth.clamp((cycle - 40) / 10d, 0, 1) * 1.8;
    }

    private boolean safeEgress(Player player) {
        return egressStatus(player).equals("ready");
    }
    private String egressStatus(Player player) {
        if(!(level() instanceof ServerLevel server)||transferFrozen)return "locked";
        // Deliberate three-second creative recovery also works away from a landing surface.
        if(player.getAbilities().instabuild)return CapsuleSafety.clearExit(server,player,egressPosition(),false)?"ready":"blocked";
        if(!cabinFree)return "seated";
        if(!(phase==MissionPhase.PAD||phase==MissionPhase.LANDED))return "locked";
        double speed=getDeltaMovement().lengthSqr();
        if(!Double.isFinite(speed)||speed>0.005)return "moving";
        if(!Double.isFinite(pressure)||pressure<70)return "pressure";
        if(!Float.isFinite(pitch)||!Float.isFinite(roll)||Math.abs(net.minecraft.util.Mth.wrapDegrees(pitch))>5||Math.abs(net.minecraft.util.Mth.wrapDegrees(roll))>5)return "moving";
        if(!Double.isFinite(cabinPosition.x)||!Double.isFinite(cabinPosition.y)||!Double.isFinite(cabinPosition.z)
                ||cabinPosition.x<2.75||Math.abs(cabinPosition.z-HATCH.z)>.75||Math.abs(cabinPosition.y-HATCH.y)>.3)return "hatch";
        return CapsuleSafety.safeExit(server,player,egressPosition())?"ready":"blocked";
    }

    private Vec3 egressPosition() {
        return localToWorld(HATCH.add(.45,0,0)).add(0,.15,0);
    }

    private boolean arrivedFromNonLegacyRoute() {
        FlightRoute route = PlanetRegistry.route(level().dimension());
        return route != null && !route.legacy() && !route.ascending();
    }

    private boolean solidSurfaceDimension() {
        FlightEnvironment env = PlanetRegistry.environment(level().dimension());
        return env != null ? env.solidSurface() : level().dimension().equals(Level.OVERWORLD);
    }

    private double visualAltitude() {
        FlightRoute route = PlanetRegistry.route(level().dimension());
        if (route == null) return getY();
        if (route.legacy()) return FlightMath.altitude(getY(),
                level().dimension().equals(SpaceDimension.SPACE_DIMENSION), Config.flightTransitionAltitude);
        return route.altitude(getY(), level().dimension().equals(route.target()));
    }

    private OptionalDouble terrainSurface(){
        if(!(level() instanceof ServerLevel server)||!solidSurfaceDimension()||!isPrimaryCraft())return OptionalDouble.empty();
        Vec3 extent=capsuleExtents();
        if(surfaceLevel!=server||surfaceTick!=tickCount||surfaceX!=getX()||surfaceZ!=getZ()||!surfaceExtent.equals(extent)){
            cachedSurface=CapsuleSafety.landingSurface(server,getX(),getZ(),extent.x,extent.z);
            surfaceLevel=server;surfaceTick=tickCount;surfaceX=getX();surfaceZ=getZ();
            surfaceExtent=extent;
        }
        return cachedSurface;
    }

    private double shieldDepth(){return capsuleExtents().y;}

    private Vec3 capsuleExtents(){
        // The square hull's rotated box includes its corners in the landing footprint.
        Quaternionf rotation=attitude();
        Vector3f x=rotation.transform(new Vector3f(1,0,0)),y=rotation.transform(new Vector3f(0,1,0)),z=rotation.transform(new Vector3f(0,0,1));
        return new Vec3(4*Math.abs(x.x)+3*Math.abs(y.x)+4*Math.abs(z.x),
                4*Math.abs(x.y)+3*Math.abs(y.y)+4*Math.abs(z.y),4*Math.abs(x.z)+3*Math.abs(y.z)+4*Math.abs(z.z));
    }

    @Override public void tick() {
        try {
        super.tick();
        if (level().isClientSide) { clientTick(); return; }
        if (phase == MissionPhase.DEBRIS) { debrisTick(); return; }
        if (crewStation != null && phase == MissionPhase.ORBIT && level() instanceof ServerLevel server) {
            var target = StationData.get(server.getServer()).station(crewStation);
            if (target == null || !target.canDock(driver)
                    || getPassengers().stream().anyMatch(rider -> !target.accessible(rider.getUUID()))) {
                freeCrewBerth(server);
                deorbit();
                sync();
                return;
            }
            setDeltaMovement(Vec3.ZERO);
            if (tickCount % 20 == 0) sync();
            return;
        }
        if(phase==MissionPhase.PAD||phase==MissionPhase.LANDED) {
            if(hatchInteraction==null||hatchInteraction.isRemoved()) {
                hatchInteraction=RocketRegistry.HATCH.get().create(level());
                if(hatchInteraction!=null){hatchInteraction.follow(this);level().addFreshEntity(hatchInteraction);}
            }
            if(hatchInteraction!=null)hatchInteraction.follow(this);
        } else if(hatchInteraction!=null){hatchInteraction.discard();hatchInteraction=null;}
        if (transferFrozen) { sync(); return; }
        if(phase==MissionPhase.COUNTDOWN&&groundController!=null) {
            var site=cn.minerealms.ImmersiveAstra.launch.GroundOperations.get(level(),groundController);
            boolean abort=site==null||!site.siteId().equals(groundSite)||!site.commissioned()||site.pad()==null||!site.pad().bridgeStowed()||!site.pad().parked()||!launchCrewReady()||!groundLoaded();
            // Re-check the shaft during the countdown: a block placed after commissioning
            // would otherwise be flown through, since ascent moves by setPos without block collision.
            if(!abort&&(phaseTicks%10==0||phaseTicks>=190)&&!site.pad().clearAirspace()) {
                abort=true;
                for(var rider:getPassengers())if(rider instanceof ServerPlayer p)
                    p.displayClientMessage(net.minecraft.network.chat.Component.translatable("immersiveastra.ground.airspace"),true);
            }
            if(abort)holdGround();
        }
        if(freightOwner!=null && tickFreight((ServerLevel)level()))return;
        if(phase!=MissionPhase.PAD&&phase!=MissionPhase.LANDED)missionTicks++;
        phaseTicks++;
        if (tickCount - lastInputTick > 5) { input = Vec3.ZERO; pitchInput = yawInput = rollInput = 0; }
        tickCabin();
        power = Math.max(0, power - (lights ? 0.000003 : 0.000001)); oxygen = Math.max(0, oxygen - 0.000001 * Math.max(1, getPassengers().size()));
        if (phase == MissionPhase.ORBIT && !cabinFree && rcs > 0) {
            angularVelocity=angularVelocity.add(pitchInput*.015,yawInput*.015,rollInput*.015).scale(attitudeHold?.92:.999);
            if(angularVelocity.length()>1)angularVelocity=angularVelocity.normalize();
            pitch=net.minecraft.util.Mth.wrapDegrees(pitch+(float)angularVelocity.x);
            yaw=net.minecraft.util.Mth.wrapDegrees(yaw+(float)angularVelocity.y);
            roll=net.minecraft.util.Mth.wrapDegrees(roll+(float)angularVelocity.z);
            if (pitchInput != 0 || yawInput != 0 || rollInput != 0) rcs = Math.max(0, rcs-0.00005);
        }
        if (phase == MissionPhase.COUNTDOWN && phaseTicks >= 200) phase(MissionPhase.ASCENT1);
        switch (phase) {
            case PAD, COUNTDOWN, LANDED -> setDeltaMovement(Vec3.ZERO);
            case ASCENT1 -> ascent(1800, 800, 0.0005625, MissionPhase.SEPARATION12);
            case SEPARATION12 -> {
                if (phaseTicks == 1) detach(RocketParts.S1, new Vec3(0.05, -0.45, 0));
                if (phaseTicks == 35) detach(RocketParts.INTER12, new Vec3(0.25, -0.3, 0));
                coastUntil(60, MissionPhase.ASCENT2);
            }
            case ASCENT2 -> {
                if (phaseTicks == 180) detach(RocketParts.LES, new Vec3(0.3, 0.6, 0));
                ascent(4200, 2000, 0.000175, MissionPhase.SEPARATION23);
            }
            case SEPARATION23 -> {
                if (phaseTicks == 1) detach(RocketParts.S2 | RocketParts.INTER23, new Vec3(-0.05, -0.45, 0));
                coastUntil(60, MissionPhase.ASCENT3);
            }
            case ASCENT3 -> ascent(7900, 2800, 0.000042857, MissionPhase.THIRD_STAGE_COAST);
            case THIRD_STAGE_COAST -> coastUntil(40, MissionPhase.SLA_DEPLOY);
            case SLA_DEPLOY -> {
                setDeltaMovement(new Vec3(0, 0.2, 0));
                if (phaseTicks == 100) {
                    detach(RocketParts.ADAPTER1, new Vec3(0.3, 0.02, 0));
                    detach(RocketParts.ADAPTER2, new Vec3(0, 0.02, -0.3));
                    detach(RocketParts.ADAPTER3, new Vec3(-0.3, 0.02, 0));
                    detach(RocketParts.ADAPTER4, new Vec3(0, 0.02, 0.3));
                }
                if (phaseTicks >= 120) phase(MissionPhase.CSM_SEPARATION);
            }
            case CSM_SEPARATION -> {
                if (phaseTicks == 1) detach(RocketParts.S3 | RocketParts.IU | RocketParts.ADAPTER, new Vec3(0.05, -0.35, 0));
                setDeltaMovement(new Vec3(0, 0.6, 0));
                if (phaseTicks >= 60) phase(MissionPhase.COAST);
            }
            case COAST -> {
                pitch=approach(pitch,90,.5f);
                navigation.coast(0.05);
                setDeltaMovement(new Vec3(0, 0.6, 0));
                FlightEnvironment environment=PlanetRegistry.environment(level().dimension());
                if (environment!=null&&environment.orbitLike() && getY() >= 500
                        && (navigation.safeOrbit() || arrivedFromNonLegacyRoute())) phase(MissionPhase.ORBIT);
            }
            case ORBIT -> { navigation.coast(0.05); setDeltaMovement(cabinFree ? Vec3.ZERO : new Vec3(input.x * 0.015, input.y * 0.015, input.z * 0.015)); }
            case SPS_SETTLE -> {
                roll = approach(roll, 0, 1.5f);
                pitch = approach(pitch, -90, 1.5f);
                angularVelocity = Vec3.ZERO;
                setDeltaMovement(Vec3.ZERO);
                if (phaseTicks >= 120) phase(MissionPhase.DEORBIT);
            }
            case DEORBIT -> {
                navigation.burn(0.05, 2.5, true); deorbitDeltaV += 0.125; fuel = Math.max(0, fuel-0.00005);
                setDeltaMovement(Vec3.ZERO);
                if (deorbitDeltaV >= 120 && navigation.periapsis() < 80_000) phase(MissionPhase.SM_SEPARATION);
            }
            case SM_SEPARATION -> {
                if (phaseTicks == 30) detach(RocketParts.SM, new Vec3(0.05, -0.2, 0));
                roll = approach(roll, 0, 1);
                pitch = approach(pitch, 0, 1);
                setDeltaMovement(Vec3.ZERO);
                if (phaseTicks >= 120) phase(MissionPhase.REENTRY);
            }
            case REENTRY -> reentry();
            case CHUTES -> landing();
            default -> {}
        }
        if (phase != MissionPhase.PAD && phase != MissionPhase.COUNTDOWN && phase != MissionPhase.LANDED) {
            Vec3 motion = getDeltaMovement(); setPos(getX()+motion.x, getY()+motion.y, getZ()+motion.z); hasImpulse = true;
        }
        if (tickCount % 4 == 0) sync();
        } finally { cn.minerealms.ImmersiveAstra.launch.physics.RocketSolids.update(this); }
    }

    private void ascent(double targetRelativeY, int duration, double consumption, MissionPhase next) {
        double start = phase == MissionPhase.ASCENT1 ? 0 : phase == MissionPhase.ASCENT2 ? 1800 : 4200;
        double fraction = Math.min(1, phaseTicks / (double)duration);
        double profileSpan=Math.max(100,Config.flightTransitionAltitude-160-padY);
        double referenceSpan=Math.max(100,Config.flightTransitionAltitude-100);
        double targetY = padY + targetRelativeY / referenceSpan * profileSpan;
        double desired = phaseStartY + (targetY - phaseStartY) * fraction;
        setDeltaMovement(new Vec3(0, Math.max(0, desired-getY()), 0));
        fuel = Math.max(phase == MissionPhase.ASCENT1 ? 0.55 : phase == MissionPhase.ASCENT2 ? 0.2 : 0.08, fuel-consumption);
        double navAltitude = (start+(targetRelativeY-start)*fraction)/referenceSpan * 350_000;
        double horizontal = phase == MissionPhase.ASCENT1 ? fraction * 1500 : phase == MissionPhase.ASCENT2 ? 1500+fraction*3000 : 4500+fraction*3200;
        navigation.ascent(navAltitude, horizontal, phase == MissionPhase.ASCENT3 ? (1-fraction)*500 : 1000);
        if (phaseTicks >= duration) {
            phase(next);
        }
    }
    private void coastUntil(int duration, MissionPhase next) {
        navigation.coast(0.05);
        setDeltaMovement(new Vec3(0, getDeltaMovement().y * 0.985, 0));
        if (phaseTicks >= duration) phase(next);
    }
    private static float approach(float value, float target, float step) {
        float delta = net.minecraft.util.Mth.wrapDegrees(target - value);
        return value + Math.max(-step, Math.min(step, delta));
    }
    private void reentry() {
        pitch=approach(pitch,0,1);roll=approach(roll,0,1);angularVelocity=Vec3.ZERO;
        double speed = navigation.finiteState()?Math.max(100,navigation.speed()):100;
        double visualAltitude = visualAltitude();
        double density = Math.exp(-Math.max(0, visualAltitude-padY)/Math.max(100, Config.flightTransitionAltitude/10));
        heat = Math.min(1, density * Math.pow(speed/7800, 3) * 2);
        if(solidSurfaceDimension()){
            OptionalDouble surface=terrainSurface();
            if(surface.isEmpty()){setDeltaMovement(Vec3.ZERO);return;}
            double clearance=Math.max(0,getY()-shieldDepth()-surface.getAsDouble());
            if(clearance<=900){parts|=RocketParts.DROGUE;phase(MissionPhase.CHUTES);landing();return;}
            setDeltaMovement(new Vec3(0,-Math.min(2,Math.max(.4,clearance/1800)),0));
        }else setDeltaMovement(new Vec3(0,-.65,0));
    }
    private void landing() {
        if(!solidSurfaceDimension()){setDeltaMovement(Vec3.ZERO);return;}
        OptionalDouble surface=terrainSurface();
        if(surface.isEmpty()){setDeltaMovement(Vec3.ZERO);return;}
        pitch=approach(pitch,0,1);roll=approach(roll,0,1);angularVelocity=Vec3.ZERO;
        double ground=surface.getAsDouble(),clearance=Math.max(0,getY()-shieldDepth()-ground);
        heat *= 0.995;
        if (phaseTicks > 80||clearance<250) parts |= RocketParts.PILOT;
        if (phaseTicks > 140||clearance<120) { parts &= ~(RocketParts.DROGUE|RocketParts.PILOT); parts |= RocketParts.MAIN; }
        double descent = (parts & RocketParts.MAIN) != 0 ? 0.18 : 0.65;
        double velocity=getDeltaMovement().y;
        velocity+=Math.max(-.02,Math.min(.04,-descent-velocity));
        setDeltaMovement(new Vec3(0,velocity,0));
        if(getY()+velocity<=ground+shieldDepth()+.1){
            pitch=0;roll=0;setPos(getX(),ground+3.1,getZ());setDeltaMovement(Vec3.ZERO);heat=0;navigation.ascent(0,0,0);
            parts&=~(RocketParts.DROGUE|RocketParts.PILOT|RocketParts.MAIN);parts|=RocketParts.RECOVERY;phase(MissionPhase.LANDED);
        }
    }
    private void tickCabin() {
        if (cabinFree) {
            double damping = phase == MissionPhase.ORBIT ? 0.9 : 0.55;
            cabinVelocity = cabinVelocity.scale(damping).add(input.scale(phase == MissionPhase.ORBIT ? 0.008 : 0.05));
            Vec3 next = cabinPosition.add(cabinVelocity);
            double x = Math.max(-2.35, Math.min(3.45, next.x));
            boolean grounded=phase==MissionPhase.PAD||phase==MissionPhase.LANDED;
            double y = grounded?-1.95:Math.max(-1.95, Math.min(-0.5, next.y));
            // The aisle widens into the real hatch vestibule beyond the right-hand seat.
            double z = Math.max(-0.7, Math.min(x>2?1.45:.4, next.z));
            if(grounded)cabinVelocity=new Vec3(cabinVelocity.x,0,cabinVelocity.z);
            cabinPosition = new Vec3(x, y, z);
        }
        var player = pilot();
        if (tickCount-lastExitTick <= 4 && player != null && safeEgress(player)) {
            if (++exitHeldTicks >= 60) {
                Vec3 exit = egressPosition();
                cn.minerealms.ImmersiveAstra.network.RocketNetwork.confirmEgress(player,flightId);
                RocketEvents.withAuthorizedDismount(this,player::stopRiding); player.teleportTo(exit.x, exit.y, exit.z); player.setDeltaMovement(Vec3.ZERO);
                if(player.getAbilities().instabuild&&phase!=MissionPhase.PAD&&phase!=MissionPhase.LANDED){player.getAbilities().flying=true;player.onUpdateAbilities();}
                if (getPassengers().isEmpty()) driver = null;
                exitHeldTicks = 0; lastExitTick = -100; seat();
            }
        } else exitHeldTicks = 0;
    }
    private void debrisTick() {
        debrisAge++;
        setDeltaMovement(getDeltaMovement().add(0, -0.015, 0).scale(0.999));
        move(MoverType.SELF, getDeltaMovement());
        int ground=level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,blockPosition().getX(),blockPosition().getZ());
        double bottom=((parts&RocketParts.S1)!=0?-113:(parts&RocketParts.INTER12)!=0?-73:(parts&RocketParts.S2)!=0?-67:(parts&RocketParts.INTER23)!=0?-41:(parts&RocketParts.S3)!=0?-36:(parts&RocketParts.SM)!=0?-11:(parts&RocketParts.PANELS)!=0?-17.85:3)-renderOffset.y;
        if(getY()+bottom<=ground){setPos(getX(),ground-bottom,getZ());setDeltaMovement(Vec3.ZERO);}
        roll += 0.12f;
        if (onGround()) setDeltaMovement(Vec3.ZERO);
        if (tickCount % 8 == 0) sync();
    }
    private void detach(int mask, Vec3 impulse) {
        int removed = parts & mask; if (removed == 0) return;
        RocketEntity debris = RocketRegistry.ROCKET.get().create(level());
        if (debris == null) return;
        debris.phase = MissionPhase.DEBRIS; debris.parts = removed; debris.flightId = flightId;
        double[][] spans={{-113,-73},{-73,-67},{-67,-41},{-41,-36},{-36,-19},{-19,-18},{-18,-11},{-11,-3},{-3,3},{-3,3},{3,15},{-3,3},{3,12},{3,12},{3,24},{-3,3},{-17.85,-8.7},{-17.85,-8.7},{-17.85,-8.7},{-17.85,-8.7}};
        double low=Double.POSITIVE_INFINITY,high=Double.NEGATIVE_INFINITY;
        for(int i=0;i<spans.length;i++)if((removed&(1<<i))!=0){low=Math.min(low,spans[i][0]);high=Math.max(high,spans[i][1]);}
        debris.renderOffset=new Vec3(0,(low+high)*.5,0);
        Vec3 worldOffset=localToWorld(debris.renderOffset).subtract(position());
        debris.setPos(position().add(worldOffset)); debris.roll = roll; debris.pitch = pitch; debris.yaw = yaw;
        Vec3 omega=localToWorld(angularVelocity.scale(Math.PI/180)).subtract(position());
        Vec3 worldImpulse=localToWorld(impulse).subtract(position());
        debris.setDeltaMovement(getDeltaMovement().add(omega.cross(worldOffset)).add(worldImpulse)); debris.sync();
        level().addFreshEntity(debris); parts &= ~mask;
    }
    private void phase(MissionPhase value) { phase = value; phaseTicks = 0; phaseStartY = getY(); if (value.thrusting()) seat(); sync(); }
    public void initializePad(double rootY) { padY = rootY; phaseStartY = rootY; navigation.ascent(0,0,0); sync(); }
    public String testState(String target) {
        OptionalDouble ground=OptionalDouble.empty();
        if(target.equals("chutes")||target.equals("landed")){
            if(!level().dimension().equals(Level.OVERWORLD))return "Recovery test requires Overworld";
            ground=terrainSurface();
            if(ground.isEmpty())return "Recovery test requires loaded terrain beneath the entire capsule";
        }
        seat();
        switch (target) {
            case "orbit" -> { parts = RocketParts.CSM; pitch=90;roll=0;navigation.circularOrbit(350_000); phase(MissionPhase.ORBIT); setDeltaMovement(Vec3.ZERO); }
            case "coast" -> { parts = RocketParts.CSM; navigation.circularOrbit(350_000); setPos(getX(), cn.minerealms.ImmersiveAstra.Config.flightTransitionAltitude-10, getZ()); phase(MissionPhase.COAST); setDeltaMovement(new Vec3(0,0.6,0)); }
            case "reentry" -> { parts = RocketParts.CAPSULE; navigation.circularOrbit(200_000); phase(MissionPhase.REENTRY); }
            case "chutes" -> { parts=RocketParts.CAPSULE|RocketParts.DROGUE;pitch=0;roll=0;angularVelocity=Vec3.ZERO;setPos(getX(),ground.getAsDouble()+303.1,getZ());setDeltaMovement(Vec3.ZERO);phase(MissionPhase.CHUTES); }
            case "landed" -> { parts=RocketParts.CAPSULE|RocketParts.RECOVERY;pitch=0;roll=0;angularVelocity=Vec3.ZERO;heat=0;navigation.ascent(0,0,0);setPos(getX(),ground.getAsDouble()+3.1,getZ());setDeltaMovement(Vec3.ZERO);phase(MissionPhase.LANDED); }
            default -> { return "Unknown state"; }
        }
        sync(); return "Test state: " + target;
    }
    private void sync() {
        CompoundTag t = new CompoundTag();
        for (int i = 0; i < guests.length; i++) if (guests[i] != null) t.putUUID("Guest" + i, guests[i]);
        t.putUUID("FlightId",flightId);if(driver!=null)t.putUUID("Driver",driver);t.putInt("Phase",phase.ordinal()); t.putInt("Parts",parts); t.putInt("PhaseTicks",phaseTicks); t.putInt("MissionTicks",missionTicks);
        t.putBoolean("CabinFree",cabinFree); t.putBoolean("Hold",attitudeHold); t.putBoolean("Lights",lights); t.putInt("ExitTicks",exitHeldTicks);
        t.putString("ExitStatus",pilot() != null ? egressStatus(pilot()) : "locked");
        t.putDouble("Fuel",fuel); t.putDouble("Power",power); t.putDouble("Pressure",pressure); t.putDouble("Oxygen",oxygen); t.putDouble("Heat",heat); t.putDouble("Rcs",rcs); t.putDouble("DeltaV",deorbitDeltaV);
        boolean surface=phase==MissionPhase.PAD||phase==MissionPhase.COUNTDOWN||phase==MissionPhase.LANDED;
        boolean returning=phase==MissionPhase.REENTRY||phase==MissionPhase.CHUTES;
        boolean navigationValid=!surface&&!returning&&phase!=MissionPhase.DEBRIS&&navigation.finiteState();
        boolean orbitAvailable=navigationValid&&navigation.hasOrbitElements();
        OptionalDouble terrain=terrainSurface();
        Vec3 motion=surface||transferFrozen?Vec3.ZERO:getDeltaMovement();
        t.putBoolean("NavigationValid",navigationValid);t.putBoolean("OrbitAvailable",orbitAvailable);
        t.putString("TelemetryMode",switch(phase){
            case PAD,COUNTDOWN,LANDED -> "SURFACE";
            case REENTRY,CHUTES -> "RETURN";
            case ORBIT,SPS_SETTLE,DEORBIT,SM_SEPARATION -> "ORBIT";
            case DEBRIS -> "DEBRIS";
            default -> "ASCENT";
        });
        t.putBoolean("RadarValid",terrain.isPresent());t.putDouble("RadarAltitude",terrain.isPresent()?Math.max(0,getY()-shieldDepth()-terrain.getAsDouble()):0);
        t.putDouble("WorldVerticalSpeed",motion.y*20);t.putDouble("WorldSpeed",motion.length()*20);
        t.putDouble("Altitude",navigationValid?navigation.altitude():0);t.putDouble("Speed",navigationValid?navigation.speed():0);t.putDouble("VerticalSpeed",navigationValid?navigation.verticalSpeed():0);
        t.putDouble("Periapsis",orbitAvailable?navigation.periapsis():0);t.putDouble("Apoapsis",orbitAvailable?navigation.apoapsis():0);t.putBoolean("SafeOrbit",orbitAvailable&&navigation.safeOrbit());
        t.putDouble("CabinX",cabinPosition.x); t.putDouble("CabinY",cabinPosition.y); t.putDouble("CabinZ",cabinPosition.z); t.putFloat("Roll",roll); t.putFloat("Pitch",pitch); t.putFloat("Yaw",yaw);
        t.putDouble("RenderX",renderOffset.x);t.putDouble("RenderY",renderOffset.y);t.putDouble("RenderZ",renderOffset.z);t.putDouble("OmegaX",angularVelocity.x);t.putDouble("OmegaY",angularVelocity.y);t.putDouble("OmegaZ",angularVelocity.z);
        Vec3 demand=rcsDemand();t.putDouble("RcsDemandX",demand.x);t.putDouble("RcsDemandY",demand.y);t.putDouble("RcsDemandZ",demand.z);
        entityData.set(TELEMETRY,t);
    }
    @Override protected void addAdditionalSaveData(CompoundTag t) {
        if (crewStation != null) t.putUUID("CrewStation", crewStation);
        if(groundController!=null&&groundSite!=null){t.putLong("GroundController",groundController.asLong());t.putUUID("GroundSite",groundSite);}
        if(freightOwner!=null){t.putUUID("FreightOwner",freightOwner);t.putUUID("FreightStation",freightStation);
            t.putLong("FreightBerth",freightBerth.asLong());t.putString("FreightHome",freightHome.location().toString());t.putBoolean("FreightServiced",freightServiced);t.putBoolean("StationSupply",stationSupply);}
        t.putInt("LoadedFuel",loadedFuel);t.putInt("LoadedOxidizer",loadedOxidizer);t.putLong("LoadedEnergy",loadedEnergy);t.put("MissionCargo",cargo.serializeNBT());
        if(missionDestination!=null)t.putString("MissionDestination",missionDestination.location().toString());
        sync(); t.put("Mission",telemetry().copy()); t.putUUID("FlightId",flightId); if(driver!=null)t.putUUID("Driver",driver); t.putDouble("PadY",padY); t.putDouble("PhaseStartY",phaseStartY); t.put("Navigation",navigation.save()); t.putInt("DebrisAge",debrisAge);
        t.putDouble("CabinVX",cabinVelocity.x); t.putDouble("CabinVY",cabinVelocity.y); t.putDouble("CabinVZ",cabinVelocity.z);
        if (destinationOverride != null) t.putString("Destination", destinationOverride.location().toString());
    }
    @Override protected void readAdditionalSaveData(CompoundTag t) {
        crewStation = t.hasUUID("CrewStation") ? t.getUUID("CrewStation") : null;
        groundController=t.contains("GroundController")?BlockPos.of(t.getLong("GroundController")):null;groundSite=t.hasUUID("GroundSite")?t.getUUID("GroundSite"):null;
        if(t.hasUUID("FreightOwner") && t.hasUUID("FreightStation")){
            freightOwner=t.getUUID("FreightOwner");freightStation=t.getUUID("FreightStation");
            freightBerth=BlockPos.of(t.getLong("FreightBerth"));freightHome=ResourceKey.create(Registries.DIMENSION,new ResourceLocation(t.getString("FreightHome")));
            freightServiced=t.getBoolean("FreightServiced");stationSupply=t.getBoolean("StationSupply");
        }
        loadedFuel=Math.max(0,Math.min(GROUND_FUEL,t.getInt("LoadedFuel")));loadedOxidizer=Math.max(0,Math.min(GROUND_OXIDIZER,t.getInt("LoadedOxidizer")));loadedEnergy=Math.max(0,Math.min(GROUND_ENERGY,t.getLong("LoadedEnergy")));
        if(t.contains("MissionCargo"))cargo.deserializeNBT(t.getCompound("MissionCargo"));
        if (stationSupply && level() instanceof ServerLevel server && phase != MissionPhase.ORBIT)
            S50Supply.reconcile(server, this, freightOwner);
        if (!stationSupply && freightOwner != null && level() instanceof ServerLevel server)
            cn.minerealms.ImmersiveAstra.elevator.HeavyElevatorConstruction.reconcile(server, this, freightStation, freightOwner);
        ResourceLocation mission=ResourceLocation.tryParse(t.getString("MissionDestination"));if(mission!=null)missionDestination=ResourceKey.create(Registries.DIMENSION,mission);
        CompoundTag s=t.getCompound("Mission"); phase=MissionPhase.values()[Math.max(0,Math.min(MissionPhase.values().length-1,s.getInt("Phase")))]; parts=s.contains("Parts")?s.getInt("Parts"):RocketParts.STACK;
        phaseTicks=s.getInt("PhaseTicks"); missionTicks=s.getInt("MissionTicks"); cabinFree=s.getBoolean("CabinFree"); attitudeHold=s.getBoolean("Hold"); lights=s.getBoolean("Lights");
        fuel=s.getDouble("Fuel"); power=s.getDouble("Power"); pressure=s.getDouble("Pressure"); oxygen=s.getDouble("Oxygen"); heat=s.getDouble("Heat"); rcs=s.getDouble("Rcs"); deorbitDeltaV=s.getDouble("DeltaV");
        cabinPosition=new Vec3(s.getDouble("CabinX"),s.getDouble("CabinY"),s.getDouble("CabinZ")); cabinVelocity=new Vec3(t.getDouble("CabinVX"),t.getDouble("CabinVY"),t.getDouble("CabinVZ"));
        renderOffset=new Vec3(s.getDouble("RenderX"),s.getDouble("RenderY"),s.getDouble("RenderZ"));angularVelocity=new Vec3(s.getDouble("OmegaX"),s.getDouble("OmegaY"),s.getDouble("OmegaZ"));
        roll=finiteAngle(s.getFloat("Roll"));pitch=finiteAngle(s.getFloat("Pitch"));yaw=finiteAngle(s.getFloat("Yaw"));if(t.hasUUID("FlightId"))flightId=t.getUUID("FlightId");driver=t.hasUUID("Driver")?t.getUUID("Driver"):null;
        for (int i = 0; i < guests.length; i++) guests[i] = s.hasUUID("Guest" + i) ? s.getUUID("Guest" + i) : null;
        padY=t.getDouble("PadY"); phaseStartY=t.contains("PhaseStartY")?t.getDouble("PhaseStartY"):getY(); debrisAge=t.getInt("DebrisAge"); navigation.load(t.getCompound("Navigation"));
        if (t.contains("Destination")) {
            ResourceLocation location = ResourceLocation.tryParse(t.getString("Destination"));
            if (location != null) destinationOverride = ResourceKey.create(Registries.DIMENSION, location);
        }
        sync();
    }
    private static float finiteAngle(float value){return Float.isFinite(value)?net.minecraft.util.Mth.wrapDegrees(value):0;}
}
