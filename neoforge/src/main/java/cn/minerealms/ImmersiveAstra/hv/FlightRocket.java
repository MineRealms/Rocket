package cn.minerealms.ImmersiveAstra.hv;

import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import cn.minerealms.ImmersiveAstra.crew.CrewSystems;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import cn.minerealms.ImmersiveAstra.station.StationFlight;
import cn.minerealms.ImmersiveAstra.rocket.S50FreightLeases;
import cn.minerealms.ImmersiveAstra.station.StationService;
import cn.minerealms.ImmersiveAstra.station.StationBerths;
import cn.minerealms.ImmersiveAstra.station.StationPassengerPorts;
import com.google.gson.Gson;
import cn.minerealms.ImmersiveAstra.freight.FreightData;
import cn.minerealms.ImmersiveAstra.freight.ReturnDock;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public class FlightRocket extends Entity {
    private static final Gson JSON = new Gson();
    private static final TicketType<UUID> FLIGHT =
            TicketType.create("astra_uncrewed", Comparator.<UUID>naturalOrder(), 80);
    private static final EntityDataAccessor<Integer> MODEL = SynchedEntityData.defineId(FlightRocket.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ENGINE = SynchedEntityData.defineId(FlightRocket.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> LANDED = SynchedEntityData.defineId(FlightRocket.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> MASK = SynchedEntityData.defineId(FlightRocket.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(FlightRocket.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> POWER = SynchedEntityData.defineId(FlightRocket.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> ALTITUDE = SynchedEntityData.defineId(FlightRocket.class, EntityDataSerializers.FLOAT);
    private HvFlightComputer computer;
    private BlockPos home;
    private UUID owner;
    private int crossings;
    private static final EntityDataAccessor<Boolean> CREW = SynchedEntityData.defineId(FlightRocket.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<CompoundTag> SEAT_MAP =
            SynchedEntityData.defineId(FlightRocket.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Boolean> PARKED = SynchedEntityData.defineId(FlightRocket.class, EntityDataSerializers.BOOLEAN);
    private boolean docked;
    private Vec3 orbitPosition;
    private long crewWaitStarted = -1;
    protected UUID crewTarget;
    private final UUID[] guestSeats = new UUID[2];
    private final SimpleContainer luggage = new SimpleContainer(9);
    protected boolean releasingCrew;

    protected int seatCount() { return vehicle() == HvVehicle.C20 ? 2 : 0; }
    protected boolean acceptsCrewBoarding() { return staged() || docked(); }
    public boolean crewBoardingOpen() { return acceptsCrewBoarding() && habitableCabin(); }
    public boolean habitableCabin() {
        return vehicle() == HvVehicle.C20 && !isFreight() && !StationFlight.assigned(this) && tankerTarget == null
                && (staged() || isCrewed()) && phase() != HvFlightComputer.Phase.FAILED;
    }
    public UUID crewTarget() { return crewTarget; }

    protected ServerPlayer pilot() {
        for (Entity rider : getPassengers())
            if (rider instanceof ServerPlayer player && player.getUUID().equals(owner())) return player;
        return null;
    }

    protected List<ServerPlayer> crewManifest() {
        return getPassengers().stream().filter(ServerPlayer.class::isInstance).map(ServerPlayer.class::cast).toList();
    }

    protected int seatOf(Entity rider) {
        if (rider.getUUID().equals(owner()) || rider == pilot()) return 0;
        if (level().isClientSide) return entityData.get(SEAT_MAP).getInt(rider.getUUID().toString());
        int seat = Arrays.asList(guestSeats).indexOf(rider.getUUID()) + 1;
        return Math.max(0, seat);
    }

    private StationService selectedStation(ServerPlayer actor) {
        var space = actor.server.getLevel(SpaceRuntime.host());
        return space == null ? null : StationPassengerPorts.selected(actor, space);
    }

    public boolean invitePassenger(ServerPlayer actor, UUID guest) {
        if (!actor.getUUID().equals(owner()) || guest.equals(owner()) || !acceptsCrewBoarding() || seatCount() < 2) return false;
        StationService target = docked() ? StationSystems.byId(actor.server, crewTarget) : selectedStation(actor);
        if (target == null || !target.dock(owner()) || !target.visit(guest)) return false;
        if (Arrays.asList(guestSeats).contains(guest)) return true;
        for (int i = 0; i < seatCount() - 1; i++) {
            UUID assigned = guestSeats[i];
            if (assigned != null) continue;
            guestSeats[i] = guest;
            publishSeats();
            return true;
        }
        return false;
    }

    private void publishSeats() {
        var tag = new CompoundTag();
        for (int i = 0; i < guestSeats.length; i++)
            if (guestSeats[i] != null) tag.putInt(guestSeats[i].toString(), i + 1);
        entityData.set(SEAT_MAP, tag);
    }

    public boolean cancelInvitation(ServerPlayer captain, UUID guest) {
        if (!captain.getUUID().equals(owner()) || !acceptsCrewBoarding()
                || getPassengers().stream().anyMatch(rider -> rider.getUUID().equals(guest))) return false;
        int index = Arrays.asList(guestSeats).indexOf(guest);
        if (index < 0) return false;
        guestSeats[index] = null;
        publishSeats();
        return true;
    }

    protected boolean hardLocked(ServerLevel space, StationService station) {
        if (station == null || !docked() || !station.id.equals(crewTarget) || !station.orbiting("earth")) return false;
        var berths = StationBerths.get(space.getServer());
        var port = berths.port(station.id, getUUID());
        return (port == StationBerths.Port.P1 || port == StationBerths.Port.P2)
                && berths.moored(station.id, getUUID(), port)
                && StationPassengerPorts.position(station, port).distanceToSqr(position()) < .01
                && StationPassengerPorts.clear(space, station, port, this);
    }

    public boolean boardCrew(ServerPlayer actor) {
        if (seatCount() == 0 || isFreight() || StationFlight.assigned(this) || tankerTarget != null || !acceptsCrewBoarding() || actor.isPassenger() || !actor.isAlive() || actor.isSpectator() || actor.level() != level()) return false;
        if (docked()) {
            var station = currentDock(actor);
            if (station == null || !station.orbiting("earth") || !station.visit(actor.getUUID())) return false;
            if (crewTarget == null) crewTarget = station.id;
            if (!hardLocked(actor.serverLevel(), station) || !StationPassengerPorts.nearConsole(actor, station)
                    || !station.dock(owner())) return false;
        } else if (!nearBoardingPoint(actor)) return false;
        return canAddPassenger(actor) && actor.startRiding(this, true);
    }

    protected StationService currentDock(ServerPlayer actor) {
        if (crewTarget != null) return StationSystems.byId(actor.server, crewTarget);
        var local = StationSystems.stationAt(actor.serverLevel(), actor.blockPosition());
        return local != null && local.berth().distanceToSqr(position()) < 40 ? local : null;
    }

    public boolean nearBoardingPoint(ServerPlayer player) {
        if (player.distanceToSqr(this) <= 100) return true;
        return staged() && seatCount() == 2
                && player.distanceToSqr(getX(), getY() + c20CapsuleOffset(), getZ()) <= 100;
    }

    private double c20CapsuleOffset() {
        int parts = parts();
        double attachedBase = (parts & 1) != 0 ? 0 : (parts & 2) != 0 ? 25.22 : (parts & 4) != 0 ? 38.02 : vehicle().payloadOrigin;
        double pad = phase() == HvFlightComputer.Phase.PAD || phase() == HvFlightComputer.Phase.COUNTDOWN
                ? vehicle().padHeight : 0;
        return vehicle().payloadOrigin - attachedBase + pad;
    }

    @Override protected boolean canAddPassenger(Entity rider) {
        if (!(rider instanceof Player)) return habitableCabin()
                && cn.minerealms.ImmersiveAstra.lunar.CrewSeats.free(this, rider, owner());
        if (!(rider instanceof ServerPlayer player) || seatCount() == 0 || isFreight() || StationFlight.assigned(this)
                || crewManifest().size() >= seatCount()) return false;
        if (player.getUUID().equals(owner())) return pilot() == null;
        if (!Arrays.asList(guestSeats).contains(player.getUUID())) return false;
        if (!acceptsCrewBoarding()) return true;
        var captain = player.serverLevel().getPlayerByUUID(owner()) instanceof ServerPlayer ownerOnDeck ? ownerOnDeck : null;
        var target = docked() ? StationSystems.byId(player.server, crewTarget)
                : captain == null ? null : selectedStation(captain);
        return target != null && target.dock(owner()) && target.visit(player.getUUID());
    }

    public boolean canDismountCrew(ServerPlayer player) {
        return releasingCrew || !player.isAlive() || isRemoved() || landed() || staged();
    }

    protected void releaseCrew() {
        releasingCrew = true;
        try { ejectPassengers(); } finally { releasingCrew = false; }
    }

    protected boolean prepareCrew(ServerPlayer captain, boolean heavy) {
        if (captain.getVehicle() != this && captain.isPassenger()) return false;
        var manifest = crewManifest();
        if (!CrewSystems.ready(captain) || manifest.stream().anyMatch(rider -> rider != captain && !CrewSystems.passengerReady(rider))) return false;
        var target = selectedStation(captain);
        if (target != null && (!target.dock(owner()) || manifest.stream().anyMatch(rider -> !target.visit(rider.getUUID())))) return false;
        if (target == null && manifest.stream().anyMatch(rider -> rider != captain)) return false;
        if (target != null) {
            var port = StationPassengerPorts.reserve(captain.server.getLevel(SpaceRuntime.host()), target, this, heavy);
            if (port == null) {
                captain.displayClientMessage(Component.translatable("astra.flight.berth_unavailable"), true);
                return false;
            }
            crewTarget = target.id;
            captain.displayClientMessage(Component.translatable("astra.flight.berth_reserved", port.name()), true);
        }
        if (captain.getVehicle() != this && !captain.startRiding(this, true)) {
            releaseCrewBerth(captain.serverLevel());
            crewTarget = null;
            return false;
        }
        crewManifest().forEach(CrewSystems::consume);
        return true;
    }

    protected boolean crewAuthorized(ServerLevel level) {
        if (crewTarget == null) return crewManifest().size() <= 1;
        var target = StationSystems.byId(level.getServer(), crewTarget);
        return target != null && target.dock(owner())
                && crewManifest().stream().allMatch(rider -> target.visit(rider.getUUID()));
    }

    protected boolean landAtReservedBerth(ServerLevel space, boolean heavy) {
        var pilot = pilot();
        if (pilot == null) return false;
        var target = crewTarget == null ? StationPassengerPorts.selected(pilot, space)
                : StationSystems.byId(space.getServer(), crewTarget);
        if (target == null || !target.dock(owner())) return false;
        var manifest = crewManifest();
        var exits = StationPassengerPorts.exits(space, target, manifest);
        if (exits.size() != manifest.size()) return false;
        var port = StationPassengerPorts.reserve(space, target, this, heavy);
        if (port == null) return false;
        crewTarget = target.id;
        if (!StationPassengerPorts.clear(space, target, port, this)) return false;
        var position = StationPassengerPorts.position(target, port);
        StationBerths.get(space.getServer()).moor(target.id, getUUID());
        if (heavy) manifest.forEach(StationSystems::allowSiteTransition);
        moveTo(position.x, position.y, position.z, 0, 0);
        if (heavy) return true;
        // NPC crew remain in the pressurized capsule until transfer to the lander.
        releasingCrew = true;
        try { manifest.forEach(Entity::stopRiding); } finally { releasingCrew = false; }
        for (int i = 0; i < manifest.size(); i++) {
            var rider = manifest.get(i);
            var exit = exits.get(i);
            StationSystems.allowSiteTransition(rider);
            rider.teleportTo(space, exit.x, exit.y, exit.z, rider.getYRot(), rider.getXRot());
            rider.fallDistance = 0;
        }
        return true;
    }

    protected void releaseCrewBerth(ServerLevel level) {
        StationBerths.get(level.getServer()).release(crewTarget, getUUID());
    }

    public boolean leaveCrew(ServerPlayer player) {
        if (player.getVehicle() != this) return false;
        if (staged() || landed()) {
            releasingCrew = true;
            try { player.stopRiding(); } finally { releasingCrew = false; }
            return true;
        }
        if (!docked()) return false;
        var level = player.serverLevel();
        var station = StationSystems.byId(level.getServer(), crewTarget);
        if (!hardLocked(level, station)) return false;
        var exits = StationPassengerPorts.exits(level, station, List.of(player));
        if (exits.isEmpty()) return false;
        releasingCrew = true;
        try { player.stopRiding(); } finally { releasingCrew = false; }
        var point = exits.getFirst();
        player.teleportTo(level, point.x, point.y, point.z, player.getYRot(), player.getXRot());
        return true;
    }

    protected boolean boardForReturn(ServerPlayer captain) {
        if (captain.getVehicle() != this) {
            if (docked()) {
                if (!boardCrew(captain)) return false;
            } else if (captain.isPassenger() || !canAddPassenger(captain) || !captain.startRiding(this, true)) return false;
        }
        for (var rider : crewManifest())
            if (!CrewSystems.supplied(rider) && !(rider == captain ? CrewSystems.ready(rider) : CrewSystems.passengerReady(rider))) return false;
        for (var rider : crewManifest())
            if (!CrewSystems.supplied(rider)) CrewSystems.consume(rider);
        return true;
    }

    private boolean luggageAccess(ServerPlayer actor) {
        return getClass() == FlightRocket.class && vehicle() == HvVehicle.C20 && !isFreight() && !StationFlight.assigned(this) && tankerTarget == null && ownedBy(actor)
                && actor.level() == level() && actor.isAlive() && !actor.isSpectator()
                && (docked() ? StationPassengerPorts.nearConsole(actor, currentDock(actor))
                        : (staged() || landed()) && nearBoardingPoint(actor));
    }

    private int luggageItems() {
        int items = 0;
        for (int slot = 0; slot < luggage.getContainerSize(); slot++)
            items += luggage.getItem(slot).getCount();
        return items;
    }

    public boolean manageLuggage(ServerPlayer actor, boolean deposit) {
        if (!luggageAccess(actor)) return false;
        if (deposit) {
            var held = actor.getMainHandItem();
            if (held.isEmpty() || !held.getComponentsPatch().isEmpty() || !held.getItem().canFitInsideContainerItems()
                    || held.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.ITEM) != null
                    || held.getCapability(net.neoforged.neoforge.capabilities.Capabilities.FluidHandler.ITEM) != null) return false;
            int count = Math.min(held.getCount(), (int)(HvCargo.C20_LUGGAGE / HvCargo.ITEM_MASS) - luggageItems());
            if (count <= 0) return false;
            var rest = luggage.addItem(held.copyWithCount(count));
            held.shrink(count - rest.getCount());
            actor.getInventory().setChanged();
        } else {
            for (int slot = 0; slot < luggage.getContainerSize(); slot++) {
                var stack = luggage.getItem(slot).copy();
                if (!stack.isEmpty()) {
                    actor.addItem(stack);
                    luggage.setItem(slot, stack);
                }
            }
        }
        actor.displayClientMessage(Component.translatable("astra.flight.luggage_mass",
                (int)(luggageItems() * HvCargo.ITEM_MASS), (int)HvCargo.C20_LUGGAGE), false);
        return true;
    }

    public boolean hasLuggage() { return !luggage.isEmpty(); }

    protected void saveCrewSeats(CompoundTag tag) {
        if (!luggage.isEmpty()) tag.put("PassengerLuggage", luggage.createTag(registryAccess()));
        if (crewTarget != null) tag.putUUID("CrewTarget", crewTarget);
        for (int i = 0; i < guestSeats.length; i++)
            if (guestSeats[i] != null) tag.putUUID("Guest" + i, guestSeats[i]);
    }

    protected void loadCrewSeats(CompoundTag tag) {
        luggage.fromTag(tag.getList("PassengerLuggage", net.minecraft.nbt.Tag.TAG_COMPOUND), registryAccess());
        crewTarget = tag.hasUUID("CrewTarget") ? tag.getUUID("CrewTarget") : null;
        for (int i = 0; i < guestSeats.length; i++)
            guestSeats[i] = tag.hasUUID("Guest" + i) ? tag.getUUID("Guest" + i) : null;
        publishSeats();
    }

    @Override public void remove(RemovalReason reason) {
        if (reason.shouldDestroy() && tickCount > 0 && level() instanceof ServerLevel server) {
            if (StationFlight.assigned(this)) {
                S50FreightLeases.end(server, getUUID());
                StationBerths.get(server.getServer()).release(StationFlight.target(this), getUUID());
            }
            StationBerths.get(server.getServer()).release(tankerTarget, getUUID());
            releaseCrewBerth(server);
            StationBerths.get(server.getServer()).release(freightStation, getUUID());
        }
        super.remove(reason);
    }


    public FlightRocket(EntityType<? extends FlightRocket> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        data.define(MASK, 0).define(PHASE, 0).define(POWER, 0f).define(ALTITUDE, 0f);
        data.define(SEAT_MAP, new CompoundTag());
        data.define(CREW, false).define(PARKED, false).define(MODEL, 0).define(ENGINE, 0).define(LANDED, false);
    }

    public HvVehicle vehicle() { return HvVehicle.values()[entityData.get(MODEL)]; }
    public HvPropulsion propulsion() { return HvPropulsion.values()[entityData.get(ENGINE)]; }
    public boolean landed() { return entityData.get(LANDED); }
    @Override public boolean isPickable() { return landed() || entityData.get(PARKED) || staged() || level().isClientSide && phase() == HvFlightComputer.Phase.PAD && vehicle() == HvVehicle.C20; }

    public boolean isCrewed() { return entityData.get(CREW); }
    public UUID owner() { return owner; }
    public HvFlightComputer.Snapshot telemetry() { return computer == null ? null : computer.snapshot(); }
    boolean ownedBy(ServerPlayer pilot) { return pilot.getUUID().equals(owner); }
    public boolean staged() { return computer != null && computer.phase() == HvFlightComputer.Phase.PAD; }
    public boolean atPad(BlockPos pad) { return staged() && pad.above().equals(home); }

    private UUID tankerTarget;
    private boolean tankerCargo;
    private UUID freightStation;

    public boolean tankerCargo() {
        return tankerCargo && (!(level() instanceof ServerLevel server)
                || !StationBerths.get(server.getServer()).tankerDelivered(tankerTarget, getUUID()));
    }

    public void cancelTanker() {
        if (!staged() || tankerTarget == null) return;
        tankerCargo = false;
        tankerTarget = null;
        computer.loadPayload(vehicle().payloadMass);
    }

    public boolean startTanker(ServerPlayer actor, UUID station) {
        var target = StationSystems.byId(actor.server, station);
        if (getClass() != FlightRocket.class || StationFlight.assigned(this) || tankerTarget != null || !ownedBy(actor) || !staged() || isFreight() || isVehicle()
                || hasLuggage() || vehicle() != HvVehicle.C20 || !CrewSystems.vacuumReady(actor)
                || target == null || !target.ready() || !target.orbiting("earth") || !target.canAccessCargo(owner)
                || !TankerDepot.FUEL.equals(getPersistentData().getString("AstraFuel"))) return false;
        var berths = StationBerths.get(actor.server);
        if (berths.reserve(station, getUUID(), StationBerths.Port.F1) == null) return false;
        computer.loadPayload(HvCargo.BUS_MASS + TankerDepot.MASS);
        if (!computer.begin()) {
            berths.release(station, getUUID());
            return false;
        }
        tankerTarget = station;
        tankerCargo = true;
        sync();
        return true;
    }

    public boolean refuel(ServerPlayer actor) {
        var level = actor.serverLevel();
        var station = currentDock(actor);
        if (getClass() != FlightRocket.class || !isCrewed() || !docked || actor != pilot() || !actor.isAlive() || actor.isSpectator()
                || !TankerDepot.FUEL.equals(getPersistentData().getString("AstraFuel"))
                || station == null || !station.ready() || !station.orbiting("earth") || !station.dock(owner)
                || !station.canAccessCargo(owner)) return false;
        var berths = StationBerths.get(actor.server);
        return hardLocked(level, station) && berths.transferFuel(station.id, getUUID(), computer);
    }
    private BlockPos returnDock, landing;
    private long rendezvousStarted = -1;

    public BlockPos pad() { return home == null ? null : home.below(); }
    public UUID stationId() {
        if (StationFlight.assigned(this)) return StationFlight.target(this);
        return tankerTarget != null ? tankerTarget : freightStation == null ? crewTarget : freightStation;
    }
    public UUID missionId() { return getUUID(); }
    public int transfers() { return crossings; }
    public HvFlightComputer computer() { return computer; }
    public boolean loaded() { return computer != null; }
    public boolean holdCountdown() {
        if (isCrewed() || phase() != HvFlightComputer.Phase.COUNTDOWN) return false;
        computer.hold();
        if (staged() && level() instanceof ServerLevel level) {
            StationBerths.get(level.getServer()).release(stationId(), getUUID());
            if (StationFlight.assigned(this)) S50FreightLeases.end(level, getUUID());
        }
        sync();
        return true;
    }
    public HvMissionPurpose missionPurpose() {
        if (StationFlight.assigned(this) && StationFlight.purpose(this) != null) return StationFlight.purpose(this);
        return tankerTarget != null ? HvMissionPurpose.TANKER : isFreight() ? HvMissionPurpose.FREIGHT : isCrewed() ? HvMissionPurpose.CREW : HvMissionPurpose.UNCREWED_TEST;
    }
    public boolean configureStation(UUID actor, UUID target, HvMissionPurpose purpose) {
        if (!isFreight() || !staged() || purpose != HvMissionPurpose.FREIGHT || !owner.equals(actor)
                || !(level() instanceof ServerLevel level)) return false;
        var station = StationSystems.byId(level.getServer(), target);
        if (station == null || !station.canAccessCargo(actor)) return false;
        freightStation = target;
        return true;
    }
    public boolean isFreight() { return freightStation != null; }
    public boolean freightMission() { return isFreight(); }
    public BlockPos freightDock() { return returnDock; }
    public boolean landedAtFreightDock() { return landed() && landing != null && landing.equals(blockPosition()); }
    public void selectFreightDock(BlockPos dock, BlockPos target) {
        if (!isFreight() || computer.phase() != HvFlightComputer.Phase.ORBIT) return;
        returnDock = dock.immutable();
        landing = target.immutable();
    }

    public void prepareFreight(UUID actor, UUID station, BlockPos pad, HvVehicle type) {
        if (!type.orbitalDelivery() || computer != null) throw new IllegalStateException("Invalid freight craft");
        owner = actor;
        freightStation = station;
        home = pad.above().immutable();
        computer = new HvFlightComputer(type, HvPropulsion.CHEMICAL);
        setPos(Vec3.atBottomCenterOf(home));
        sync();
    }

    public boolean startFreight(UUID station) {
        if (!isFreight() || !freightStation.equals(station) || !staged() || isRemoved() || isVehicle()
                || !(level() instanceof ServerLevel level) || !SpaceRuntime.rocketTravelEnabled()
                || level.getServer().getLevel(SpaceRuntime.host()) == null) return false;
        var data = FreightData.get(level.getServer());
        if (!data.permitsLaunch(level.getServer(), this)) return false;
        double mass = data.launchPayload(this);
        if (!Double.isFinite(mass) || mass <= 0 || mass > HvCargo.limit(vehicle())) return false;
        computer.loadPayload(mass);
        var berths = StationBerths.get(level.getServer());
        var port = vehicle() == HvVehicle.H40 ? StationBerths.Port.H1 : StationBerths.Port.F1;
        if (berths.reserve(station, getUUID(), port) == null) return false;
        if (!computer.begin()) { berths.release(station, getUUID()); return false; }
        sync();
        return true;
    }

    private boolean exchange(ServerLevel space) {
        if (tankerTarget != null && !tankerCargo()) {
            unloadTanker();
            return true;
        }
        long now = space.getGameTime();
        if (rendezvousStarted == -1) rendezvousStarted = now;
        if (now - rendezvousStarted >= 2400) return true;
        var berths = StationBerths.get(space.getServer());
        if (berths.reserve(stationId(), getUUID(), vehicle() == HvVehicle.H40 ? StationBerths.Port.H1 : StationBerths.Port.F1) == null)
            return now - rendezvousStarted >= 2400;
        var berth = StationSystems.cargoBerth(space, stationId(), owner, vehicle() == HvVehicle.H40);
        if (berth == null) return now - rendezvousStarted >= 2400;
        var area = getBoundingBox().move(berth.subtract(position()));
        if (!space.noCollision(this, area)
                || !space.getEntitiesOfClass(FlightRocket.class, area, other -> other != this).isEmpty()) return false;
        setPos(berth);
        space.getChunkSource().addRegionTicket(FLIGHT, chunkPosition(), 2, getUUID());
        if (!docked) {
            docked = true;
            berths.moor(stationId(), getUUID());
            // Give telemetry and workflows one observable docked phase before cargo transfer.
            return false;
        }
        if (tankerTarget != null) {
            if (berths.transferFuel(tankerTarget, getUUID(), null)) unloadTanker();
            return true;
        }
        return FreightData.get(space.getServer()).docked(space.getServer(), this);
    }

    private void unloadTanker() {
        tankerCargo = false;
        computer.unloadPayload(HvCargo.BUS_MASS);
    }

    private void recoverFreight(ServerLevel level) {
        if (crossings != 2 || !computer.verifiedFlight() || !computer.verifiedOrbit()) { fail(level); return; }
        if (!FreightData.get(level.getServer()).recovered(level.getServer(), this)) return;
        var capsule = new ItemStack(vehicle() == HvVehicle.H40 ? Propulsion.H40_RECOVERED.get() : ReturnDock.RECOVERED_CAPSULE.get());
        if (!cn.minerealms.ImmersiveAstra.launch.LaunchSystems.routeProof(this, capsule)) spawnAtLocation(capsule);
        discard();
    }

    public boolean startStationFlight(ServerPlayer pilot, StationFlight.Plan plan) {
        if (!StationFlight.assigned(this) || !StationFlight.packed(this, plan) || isRemoved() || !ownedBy(pilot)
                || !staged() || isVehicle() || hasLuggage() || pilot.isPassenger() || !CrewSystems.vacuumReady(pilot)
                || plan.mass() > HvCargo.MAX_PAYLOAD || !StationFlight.allowed(pilot.server, owner, missionPurpose(), stationId()))
            return false;
        var berths = StationBerths.get(pilot.server);
        if (stationId() != null && berths.reserve(stationId(), getUUID(), StationBerths.Port.F1) == null) return false;
        computer.loadPayload(plan.mass());
        if (!computer.begin()) {
            berths.release(stationId(), getUUID());
            return false;
        }
        var berth = stationId() == null ? home : BlockPos.containing(StationPassengerPorts.position(
                StationSystems.byId(pilot.server, stationId()), StationBerths.Port.F1));
        S50FreightLeases.beginService((ServerLevel) level(), getUUID(),
                BlockPos.of(getPersistentData().getLong("AstraSite")), home, berth);
        sync();
        return true;
    }

    private boolean serviceAtOrbit(ServerLevel space) {
        var station = stationId();
        if (station != null) {
            if (!StationFlight.allowed(space.getServer(), owner, missionPurpose(), station)) return true;
            var destination = StationSystems.byId(space.getServer(), station);
            var berths = StationBerths.get(space.getServer());
            if (berths.reserve(station, getUUID(), StationBerths.Port.F1) == null) return true;
            var berth = StationPassengerPorts.position(destination, StationBerths.Port.F1);
            space.getChunkAt(BlockPos.containing(berth));
            var area = getBoundingBox().move(berth.subtract(position()));
            if (!space.noCollision(this, area)
                    || !space.getEntitiesOfClass(FlightRocket.class, area, other -> other != this).isEmpty()) return true;
            setPos(berth);
            space.getChunkSource().addRegionTicket(FLIGHT, chunkPosition(), 2, getUUID());
            berths.moor(station, getUUID());
            if (!docked) { docked = true; return false; }
        }
        if (StationFlight.deliver(space, this)) computer.unloadPayload(HvCargo.BUS_MASS);
        return true;
    }

    public boolean start(ServerPlayer pilot, boolean crew) {
        if (isFreight() || tankerTarget != null || StationFlight.assigned(this)) return false;
        if (!ownedBy(pilot) || !staged() || isRemoved() || !crew && (isVehicle() || pilot.isPassenger() || hasLuggage())) return false;
        if (vehicle() == HvVehicle.C20) {
            if (crew ? !CrewSystems.ready(pilot) : !CrewSystems.vacuumReady(pilot)) return false;
        } else if (crew) return false;
        if (crew) {
            if (!prepareCrew(pilot, false)) return false;
            entityData.set(CREW, true);
            computer.loadPayload(vehicle().payloadMass + HvCargo.CREW_MASS * getPassengers().size() + luggageItems() * HvCargo.ITEM_MASS);
        }
        if (vehicle() == HvVehicle.L10 && L10Relays.loaded(this))
            computer.loadPayload(vehicle().payloadMass + HvCargo.L10_RELAY_MASS);
        computer.begin();
        notifyOwner((ServerLevel)level(), "launched");
        return true;
    }

    public void prepare(ServerPlayer pilot, BlockPos pad, HvVehicle vehicle, HvPropulsion profile) {
        home = pad.immutable();
        owner = pilot.getUUID();
        computer = new HvFlightComputer(vehicle, profile);
        setPos(Vec3.atBottomCenterOf(home));
        sync();
    }

    protected final void tickBase() { super.tick(); }
    public int parts() { return entityData.get(MASK); }
    public float throttle() { return entityData.get(POWER); }
    public HvFlightComputer.Phase phase() { return HvFlightComputer.Phase.values()[entityData.get(PHASE)]; }
    public double flightAltitude() { return entityData.get(ALTITUDE); }

    private int mask(){

        if(vehicle()==HvVehicle.C20){int m=8|16|32;if(!computer.firstStageDropped())m|=1;if(!computer.payloadReleased())m|=2|4;if(!computer.fairingDropped())m|=64;if(computer.phase()==HvFlightComputer.Phase.PARACHUTE||computer.phase()==HvFlightComputer.Phase.LANDED)m|=128;return m;}
        if(vehicle()==HvVehicle.P01){if(!computer.payloadReleased())return 31;return computer.phase()==HvFlightComputer.Phase.PARACHUTE||computer.phase()==HvFlightComputer.Phase.LANDED?8|32:8|16;}
        int mask=16;if(!computer.firstStageDropped())mask|=1;if(!computer.payloadReleased())mask|=2;
        if(!computer.fairingDropped())mask|=4|8;
        if(computer.phase()==HvFlightComputer.Phase.PARACHUTE||computer.phase()==HvFlightComputer.Phase.LANDED)mask|=32;return mask;
    }

    private void sync() {
        var previous = phase();
        var current = computer.phase();
        entityData.set(MASK, mask());
        entityData.set(PHASE, current.ordinal());
        entityData.set(POWER, (float)Math.clamp(computer.thrust() /
                (computer.firstStageDropped() ? computer.propulsion().secondStageThrust(vehicle()) : computer.vehicle().thrust1), 0, 1));
        entityData.set(ALTITUDE, (float)computer.altitude());
        if (level() instanceof ServerLevel server && isAddedToLevel() && current != previous && computer.altitude() < 90000
                && (current == HvFlightComputer.Phase.IGNITION || current == HvFlightComputer.Phase.SEPARATION)) {
            server.playSound(null, blockPosition(), (current == HvFlightComputer.Phase.IGNITION
                    ? cn.minerealms.ImmersiveAstra.rocket.RocketSounds.IGNITION
                    : cn.minerealms.ImmersiveAstra.rocket.RocketSounds.SEPARATION).get(),
                    net.minecraft.sounds.SoundSource.BLOCKS, 5f, 1f);
        }
        entityData.set(MODEL, computer.vehicle().ordinal());
        entityData.set(ENGINE, computer.propulsion().ordinal());
        entityData.set(LANDED, computer.phase() == HvFlightComputer.Phase.LANDED);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) return;
        if (computer == null || owner == null || home == null) { discard(); return; }
        if (landed() && isFreight() && tickCount % 10 == 0) recoverFreight(level);
        if (StationFlight.assigned(this) && computer.phase() == HvFlightComputer.Phase.COUNTDOWN
                && (!StationFlight.allowed(level.getServer(), owner, missionPurpose(), stationId())
                || !cn.minerealms.ImmersiveAstra.launch.LaunchComplexMachine.permitsStationDeparture(this))) {
            holdCountdown();
            return;
        }
        if (landed() || staged()) return;
        if (tankerTarget != null && (computer.phase() == HvFlightComputer.Phase.COUNTDOWN
                || computer.phase() == HvFlightComputer.Phase.IGNITION)) {
            var target = StationSystems.byId(level.getServer(), tankerTarget);
            if (target == null || !target.canAccessCargo(owner) || !target.orbiting("earth")
                    || !cn.minerealms.ImmersiveAstra.launch.LaunchComplexMachine.permitsTanker(this)) {
                computer.hold();
                StationBerths.get(level.getServer()).release(tankerTarget, getUUID());
                sync();
                return;
            }
        }
        if (isFreight() && computer.phase() == HvFlightComputer.Phase.COUNTDOWN
                && !FreightData.get(level.getServer()).permitsLaunch(level.getServer(), this)) {
            holdCountdown();
            return;
        }
        if (isCrewed() && computer.phase() == HvFlightComputer.Phase.COUNTDOWN
                && (pilot() == null || !crewAuthorized(level))) {
            computer.hold();
            releaseCrewBerth(level);
            releaseCrew();
            entityData.set(CREW, false);
            sync();
            return;
        }
        if (isCrewed()) for (var pilot : crewManifest()) {
            CrewSystems.protect(pilot);
            pilot.fallDistance = 0;
            if (tickCount % 20 == 0 && computer.phase() != HvFlightComputer.Phase.ORBIT) {
                pilot.displayClientMessage(Component.translatable("astra.flight.telemetry", computer.phase().name(),
                        Math.round(computer.altitude()), Math.round(computer.speed())), true);
            }
        }
        if (entityData.get(PARKED)) {
            if (docked && isCrewed()) {
                StationBerths.get(level.getServer()).replayRefill(crewTarget, getUUID(), computer);
            }
            if (docked && !crewAuthorized(level)) {
                beginCrewReturn(level);
                return;
            }
            if (!docked && tickCount % 20 == 0) {
                if (crewTarget != null) level.getChunkSource().addRegionTicket(FLIGHT, chunkPosition(), 2, getUUID());
                if (!crewAuthorized(level)) beginCrewReturn(level);
                else {
                    tryDock(level);
                    if (!docked && crewTarget != null) {
                        if (crewWaitStarted < 0) crewWaitStarted = level.getGameTime();
                        if (level.getGameTime() - crewWaitStarted >= 2400) beginCrewReturn(level);
                    }
                }
            }
            return;
        }
        if (tickCount % 40 == 1)
            level.getChunkSource().addRegionTicket(FLIGHT, chunkPosition(), 2, getUUID());
        // Keep the same 50 ms integration steps even during unmanned time acceleration.
        for (int step = 0; step < 20 && !computer.terminal(); step++) {
            boolean countdown = computer.phase() == HvFlightComputer.Phase.COUNTDOWN;
            computer.step(.05);
            if (isFreight() && countdown && computer.phase() == HvFlightComputer.Phase.IGNITION)
                FreightData.get(level.getServer()).launched(this);
            if (vehicle() == HvVehicle.L10 && computer.phase() == HvFlightComputer.Phase.ORBIT
                    && computer.verifiedOrbit() && crossings == 1 && getPersistentData().contains("AstraSite")
                    && L10Relays.deploy(this, owner, BlockPos.of(getPersistentData().getLong("AstraSite"))))
                computer.unloadPayload(vehicle().payloadMass);
            if (vehicle().orbitalDelivery() && computer.phase() == HvFlightComputer.Phase.ORBIT) {
                if (isCrewed()) {
                    sync();
                    orbitPosition = positionFor(true);
                    setPos(orbitPosition);
                    entityData.set(PARKED, true);
                    notifyOwner(level, "orbit_ready");
                    tryDock(level);
                    return;
                }
                if (StationFlight.assigned(this)) {
                    sync();
                    if (!serviceAtOrbit(level)) return;
                    docked = false;
                    StationBerths.get(level.getServer()).release(stationId(), getUUID());
                }
                if (tankerTarget != null) {
                    sync();
                    if (!exchange(level)) return;
                    docked = false;
                    StationBerths.get(level.getServer()).release(tankerTarget, getUUID());
                }
                if (isFreight()) {
                    sync();
                    if (!exchange(level)) return;
                    docked = false;
                    StationBerths.get(level.getServer()).release(freightStation, getUUID());
                }
                computer.returnFromOrbit();
            }
            boolean up = computer.altitude() >= 100_000;
            if (up != SpaceRuntime.inSpace(level)) {
                var destination = level.getServer().getLevel(up ? SpaceRuntime.host() : Level.OVERWORLD);
                if (destination == null || crossings != (up ? 0 : 1)) { fail(level); return; }
                Vec3 arrival = positionFor(up);
                var moved = cn.minerealms.ImmersiveAstra.network.FlightBoundary.cross(this, new DimensionTransition(destination, arrival, Vec3.ZERO,
                        0, 0, DimensionTransition.PLACE_PORTAL_TICKET));
                if (moved instanceof FlightRocket next && next.level() == destination) {
                    next.crossings++;
                    next.crewManifest().forEach(CrewSystems::protect);
                    destination.getChunkSource().addRegionTicket(FLIGHT, next.chunkPosition(), 2, next.getUUID());
                } else fail(level);
                return;
            }
        }
        if (computer.phase() == HvFlightComputer.Phase.FAILED) { fail(level); return; }
        setPos(positionFor(SpaceRuntime.inSpace(level)));
        sync();
        if (computer.terminal()) {
            if (StationFlight.assigned(this)) S50FreightLeases.end(level, getUUID());
            releaseCrew();
            notifyOwner(level, "returned");
        }
    }

    // Scale the physical trajectory into the two playable vertical ranges.
    private Vec3 positionFor(boolean space) {
        var target = !space && landing != null && crossings >= 1 ? landing : home;
        double altitude = Math.max(0, computer.altitude());
        double y = space ? SpaceRuntime.SPACE_ENTRY_HEIGHT + (altitude - 100_000) / 1500
                : target.getY() + Math.min(1, altitude / 100_000) * 200;
        return new Vec3(target.getX() + .5, y, target.getZ() + .5);
    }

    private void tryDock(ServerLevel space) {
        if (!landAtReservedBerth(space, false)) return;
        docked = true;
        notifyOwner(space, "docked");
    }

    @Override protected void positionRider(Entity passenger, Entity.MoveFunction move) {
        if (!hasPassenger(passenger)) return;
        if (!(passenger instanceof Player)) {
            var seat = cn.minerealms.ImmersiveAstra.lunar.CrewSeats.seat(this, passenger, false);
            move.accept(passenger, getX() + seat.x, getY() + c20CapsuleOffset() + seat.y, getZ() + seat.z);
            passenger.fallDistance = 0;
            return;
        }
        int seat = seatOf(passenger);
        // The rendered capsule is attached to the lowest surviving stage.
        move.accept(passenger, getX() + (seat == 0 ? 0 : -1.30), getY() + c20CapsuleOffset() + 1.08, getZ() - .40);
        passenger.fallDistance = 0;
    }

    public boolean docked() { return docked; }

    public boolean depart(ServerPlayer pilot) {
        if (!isCrewed() || !ownedBy(pilot) || !entityData.get(PARKED) || isRemoved()
                || computer.phase() != HvFlightComputer.Phase.ORBIT || orbitPosition == null) return false;
        if (docked) {
            var station = currentDock(pilot);
            if (!hardLocked(pilot.serverLevel(), station) || !crewAuthorized(pilot.serverLevel())
                    || pilot.getVehicle() != this && !StationPassengerPorts.nearConsole(pilot, station)) return false;
        }
        return boardForReturn(pilot) && beginCrewReturn(pilot.serverLevel());
    }

    private boolean beginCrewReturn(ServerLevel level) {
        computer.setOrbitalCargo(vehicle().payloadMass + HvCargo.CREW_MASS * getPassengers().size() + luggageItems() * HvCargo.ITEM_MASS);
        if (!computer.returnFromOrbit()) return false;
        entityData.set(PARKED, false);
        releaseCrewBerth(level);
        docked = false;
        crewWaitStarted = -1;
        crewManifest().forEach(StationSystems::allowSiteTransition);
        setPos(orbitPosition);
        level.getChunkSource().addRegionTicket(FLIGHT,chunkPosition(),2,getUUID());
        notifyOwner(level, "returning");
        return true;
    }

    private void notifyOwner(ServerLevel level, String key) {
        ServerPlayer pilot = level.getServer().getPlayerList().getPlayer(owner);
        if (pilot != null) pilot.displayClientMessage(Component.translatable("astra.flight." + key,
                vehicle().display, home.toShortString()), false);
    }

    private void fail(ServerLevel level) {
        if (isFreight()) FreightData.get(level.getServer()).lost(this);
        notifyOwner(level, "failed");
        discard();
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (isFreight() || tankerTarget != null || StationFlight.assigned(this)) return InteractionResult.PASS;
        if (staged() || level().isClientSide && phase() == HvFlightComputer.Phase.PAD && vehicle() == HvVehicle.C20) {
            if (level().isClientSide) return InteractionResult.SUCCESS;
            if (hand == InteractionHand.MAIN_HAND && player.isShiftKeyDown() && player instanceof ServerPlayer pilot
                    && vehicle() == HvVehicle.L10 && ownedBy(pilot) && getPersistentData().contains("AstraSite")
                    && (L10Relays.load(this, pilot, hand) || L10Relays.unload(this, pilot, hand))) return InteractionResult.CONSUME;
            return player instanceof ServerPlayer guest && boardCrew(guest) ? InteractionResult.CONSUME : InteractionResult.FAIL;
        }
        if (entityData.get(PARKED)) {
            if (level().isClientSide) return InteractionResult.SUCCESS;
            if (!(player instanceof ServerPlayer rider)) return InteractionResult.FAIL;
            return (ownedBy(rider) ? depart(rider) : boardCrew(rider)) ? InteractionResult.CONSUME : InteractionResult.FAIL;
        }
        if (!landed()) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer pilot) || !pilot.getUUID().equals(owner) || isRemoved() || hasLuggage()
                || level().dimension() != Level.OVERWORLD || crossings != 2 || !computer.verifiedFlight())
            return InteractionResult.FAIL;
        boolean orbital = vehicle() != HvVehicle.P01;
        if (orbital && !computer.verifiedOrbit()) return InteractionResult.FAIL;
        if (orbital) {
            var data = pilot.getPersistentData();
            var persisted = data.getCompound(Player.PERSISTED_NBT_TAG);
            persisted.putBoolean(FlightKitItem.ORBITAL, true);
            data.put(Player.PERSISTED_NBT_TAG, persisted);
            if (vehicle() == HvVehicle.C20 && !isCrewed()) CrewSystems.recordUncrewedReturn(pilot);
            if (vehicle() == HvVehicle.L10 && !isCrewed() && propulsion().qualifiesForAlfheim()) AlfheimTravel.recordFlight(pilot, propulsion().name());
        }
        var proof = new ItemStack((orbital ? Propulsion.ORBITAL_DATA : Propulsion.FLIGHT_DATA).get());
        boolean delivered = cn.minerealms.ImmersiveAstra.launch.LaunchSystems.routeProof(this, proof);
        discard();
        if (vehicle() == HvVehicle.H40) {
            var capsule = new ItemStack(Propulsion.H40_RECOVERED.get());
            if (!pilot.addItem(capsule)) pilot.drop(capsule, false);
        }
        if (!delivered && !pilot.addItem(proof)) pilot.drop(proof, false);
        return InteractionResult.CONSUME;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (computer == null) return;
        if (tankerTarget != null) {
            tag.putUUID("TankerTarget", tankerTarget);
            tag.putBoolean("TankerCargo", tankerCargo);
            tag.putLong("Rendezvous", rendezvousStarted);
        }
        if (isFreight()) {
            tag.putUUID("FreightStation", freightStation);
            tag.putLong("Rendezvous", rendezvousStarted);
            if (returnDock != null) {
                tag.putLong("FreightDock", returnDock.asLong());
                tag.putLong("FreightLanding", landing.asLong());
            }
        }
        saveCrewSeats(tag);
        if (crewWaitStarted >= 0) tag.putLong("CrewWaitStarted", crewWaitStarted);
        tag.putBoolean("Crewed", isCrewed());
        tag.putBoolean("Docked", docked);
        tag.putUUID("Pilot", owner);
        tag.putLong("Pad", home.asLong());
        tag.putInt("Crossings", crossings);
        tag.putString("Flight", JSON.toJson(computer.snapshot()));
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (!tag.hasUUID("Pilot") || !tag.contains("Flight")) return;
        if (tag.hasUUID("TankerTarget")) {
            tankerTarget = tag.getUUID("TankerTarget");
            tankerCargo = tag.getBoolean("TankerCargo");
            rendezvousStarted = tag.getLong("Rendezvous");
        }
        if (tag.hasUUID("FreightStation")) {
            freightStation = tag.getUUID("FreightStation");
            rendezvousStarted = tag.getLong("Rendezvous");
            if (tag.contains("FreightDock") && tag.contains("FreightLanding")) {
                returnDock = BlockPos.of(tag.getLong("FreightDock"));
                landing = BlockPos.of(tag.getLong("FreightLanding"));
            }
        }
        loadCrewSeats(tag);
        crewWaitStarted = tag.contains("CrewWaitStarted") ? tag.getLong("CrewWaitStarted") : -1;
        entityData.set(CREW, tag.getBoolean("Crewed"));
        docked = tag.getBoolean("Docked");
        owner = tag.getUUID("Pilot");
        home = BlockPos.of(tag.getLong("Pad"));
        crossings = tag.getInt("Crossings");
        computer = HvFlightComputer.restore(JSON.fromJson(tag.getString("Flight"), HvFlightComputer.Snapshot.class));
        if (isCrewed() && computer.phase() == HvFlightComputer.Phase.ORBIT) {
            orbitPosition = positionFor(true);
            entityData.set(PARKED, true);
        }
        sync();
    }
}
