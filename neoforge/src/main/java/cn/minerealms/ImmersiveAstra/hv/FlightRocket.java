package cn.minerealms.ImmersiveAstra.hv;

import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import cn.minerealms.ImmersiveAstra.crew.CrewSystems;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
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
    private static final EntityDataAccessor<Boolean> PARKED = SynchedEntityData.defineId(FlightRocket.class, EntityDataSerializers.BOOLEAN);
    private boolean docked;
    private Vec3 orbitPosition;

    public FlightRocket(EntityType<? extends FlightRocket> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        data.define(MASK, 0).define(PHASE, 0).define(POWER, 0f).define(ALTITUDE, 0f);
        data.define(CREW, false).define(PARKED, false).define(MODEL, 0).define(ENGINE, 0).define(LANDED, false);
    }

    public HvVehicle vehicle() { return HvVehicle.values()[entityData.get(MODEL)]; }
    public HvPropulsion propulsion() { return HvPropulsion.values()[entityData.get(ENGINE)]; }
    public boolean landed() { return entityData.get(LANDED); }
    @Override public boolean isPickable() { return landed() || entityData.get(PARKED); }

    public boolean isCrewed() { return entityData.get(CREW); }
    public UUID owner() { return owner; }
    public HvFlightComputer.Snapshot telemetry() { return computer == null ? null : computer.snapshot(); }
    boolean ownedBy(ServerPlayer pilot) { return pilot.getUUID().equals(owner); }
    public boolean staged() { return computer != null && computer.phase() == HvFlightComputer.Phase.PAD; }
    public boolean atPad(BlockPos pad) { return staged() && pad.above().equals(home); }

    private UUID freightStation;
    private BlockPos returnDock, landing;
    private long rendezvousStarted = -1;

    public BlockPos pad() { return home == null ? null : home.below(); }
    public UUID stationId() { return freightStation; }
    public UUID missionId() { return getUUID(); }
    public int transfers() { return crossings; }
    public HvFlightComputer computer() { return computer; }
    public boolean loaded() { return computer != null; }
    public boolean holdCountdown() {
        if (isCrewed() || phase() != HvFlightComputer.Phase.COUNTDOWN) return false;
        computer.hold();
        sync();
        return true;
    }
    public HvMissionPurpose missionPurpose() {
        return isFreight() ? HvMissionPurpose.FREIGHT : isCrewed() ? HvMissionPurpose.CREW : HvMissionPurpose.UNCREWED_TEST;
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
                || level.getServer().getLevel(SpaceRuntime.SPACE) == null) return false;
        var data = FreightData.get(level.getServer());
        if (!data.permitsLaunch(level.getServer(), this)) return false;
        double mass = data.launchPayload(this);
        if (!Double.isFinite(mass) || mass <= 0 || mass > HvCargo.limit(vehicle())) return false;
        computer.loadPayload(mass);
        if (!computer.begin()) return false;
        sync();
        return true;
    }

    private boolean exchange(ServerLevel space) {
        long now = space.getGameTime();
        if (rendezvousStarted == -1) rendezvousStarted = now;
        if (!docked && now - rendezvousStarted >= 2400) return true;
        var berth = StationSystems.cargoBerth(space, freightStation, owner, vehicle() == HvVehicle.H40);
        if (berth == null) return now - rendezvousStarted >= 2400;
        var area = getBoundingBox().move(berth.subtract(position()));
        if (!docked && (!space.noCollision(this, area) ||
                !space.getEntitiesOfClass(FlightRocket.class, area, other -> other != this).isEmpty())) return false;
        setPos(berth);
        space.getChunkSource().addRegionTicket(FLIGHT, chunkPosition(), 2, getUUID());
        if (!docked) {
            docked = true;
            // Give telemetry and workflows one observable docked phase before cargo transfer.
            return false;
        }
        return FreightData.get(space.getServer()).docked(space.getServer(), this);
    }

    private void recoverFreight(ServerLevel level) {
        if (crossings != 2 || !computer.verifiedFlight() || !computer.verifiedOrbit()) { fail(level); return; }
        if (!FreightData.get(level.getServer()).recovered(level.getServer(), this)) return;
        var capsule = new ItemStack(vehicle() == HvVehicle.H40 ? Propulsion.H40_RECOVERED.get() : ReturnDock.RECOVERED_CAPSULE.get());
        if (!cn.minerealms.ImmersiveAstra.launch.LaunchSystems.routeProof(this, capsule)) spawnAtLocation(capsule);
        discard();
    }

    public boolean start(ServerPlayer pilot, boolean crew) {
        if (isFreight()) return false;
        if (!ownedBy(pilot) || !staged() || isRemoved() || isVehicle() || pilot.isPassenger()) return false;
        if (vehicle() == HvVehicle.C20) {
            if (crew ? !CrewSystems.ready(pilot) : !CrewSystems.vacuumReady(pilot)) return false;
        } else if (crew) return false;
        if (crew) {
            if (!pilot.startRiding(this, true)) return false;
            entityData.set(CREW, true);
            CrewSystems.consume(pilot);
        }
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
        if (landed() || staged()) return;
        if (isFreight() && computer.phase() == HvFlightComputer.Phase.COUNTDOWN
                && !FreightData.get(level.getServer()).permitsLaunch(level.getServer(), this)) {
            computer.hold();
            sync();
            return;
        }
        if (getFirstPassenger() instanceof ServerPlayer pilot && isCrewed()) {
            CrewSystems.protect(pilot);
            pilot.fallDistance = 0;
            if (tickCount % 20 == 0 && computer.phase() != HvFlightComputer.Phase.ORBIT) {
                pilot.displayClientMessage(Component.translatable("astra.flight.telemetry", computer.phase().name(),
                        Math.round(computer.altitude()), Math.round(computer.speed())), true);
            }
        }
        if (entityData.get(PARKED)) {
            if (!docked && tickCount % 20 == 0) tryDock(level);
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
                if (isFreight()) {
                    sync();
                    if (!exchange(level)) return;
                    docked = false;
                }
                computer.returnFromOrbit();
            }
            boolean up = computer.altitude() >= 100_000;
            if (up != SpaceRuntime.inSpace(level)) {
                var destination = level.getServer().getLevel(up ? SpaceRuntime.SPACE : Level.OVERWORLD);
                if (destination == null || crossings != (up ? 0 : 1)) { fail(level); return; }
                Vec3 arrival = positionFor(up);
                var moved = changeDimension(new DimensionTransition(destination, arrival, Vec3.ZERO,
                        0, 0, DimensionTransition.PLACE_PORTAL_TICKET));
                if (moved instanceof FlightRocket next && next.level() == destination) {
                    next.crossings++;
                    if (next.getFirstPassenger() instanceof ServerPlayer pilot) CrewSystems.protect(pilot);
                    destination.getChunkSource().addRegionTicket(FLIGHT, next.chunkPosition(), 2, next.getUUID());
                } else fail(level);
                return;
            }
        }
        if (computer.phase() == HvFlightComputer.Phase.FAILED) { fail(level); return; }
        setPos(positionFor(SpaceRuntime.inSpace(level)));
        sync();
        if (computer.terminal()) {
            ejectPassengers();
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
        if (!(getFirstPassenger() instanceof ServerPlayer pilot) || !ownedBy(pilot)) return;
        Vec3 berth = StationSystems.berth(pilot, space);
        if (berth == null || !StationSystems.orbiting(space, BlockPos.containing(berth), "earth")) return;
        Vec3 cabin = StationSystems.arrival(pilot, space);
        if (cabin == null || !space.getEntitiesOfClass(FlightRocket.class,
                getBoundingBox().move(berth.subtract(position())), e -> e != this).isEmpty()) return;
        docked = true;
        pilot.stopRiding();
        moveTo(berth.x, berth.y, berth.z, 0, 0);
        pilot.teleportTo(space, cabin.x, cabin.y, cabin.z, pilot.getYRot(), pilot.getXRot());
        notifyOwner(space, "docked");
    }

    public boolean docked() { return docked; }

    public boolean depart(ServerPlayer pilot) {
        if (!isCrewed() || !ownedBy(pilot) || !entityData.get(PARKED) || isRemoved()
                || computer.phase() != HvFlightComputer.Phase.ORBIT || orbitPosition == null) return false;
        if (docked && !StationSystems.orbiting(pilot.serverLevel(), blockPosition(), "earth")) return false;
        if (pilot.getVehicle() != this && (isVehicle() || pilot.isPassenger() || !pilot.startRiding(this, true)))
            return false;
        if (!computer.returnFromOrbit()) return false;
        entityData.set(PARKED, false);
        docked = false;
        setPos(orbitPosition);
        notifyOwner((ServerLevel)level(), "returning");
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
        if (isFreight()) return InteractionResult.PASS;
        if (entityData.get(PARKED)) {
            if (level().isClientSide) return InteractionResult.SUCCESS;
            return player instanceof ServerPlayer pilot && depart(pilot) ? InteractionResult.CONSUME : InteractionResult.FAIL;
        }
        if (!landed()) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer pilot) || !pilot.getUUID().equals(owner) || isRemoved()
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
        if (isFreight()) {
            tag.putUUID("FreightStation", freightStation);
            tag.putLong("Rendezvous", rendezvousStarted);
            if (returnDock != null) {
                tag.putLong("FreightDock", returnDock.asLong());
                tag.putLong("FreightLanding", landing.asLong());
            }
        }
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
        if (tag.hasUUID("FreightStation")) {
            freightStation = tag.getUUID("FreightStation");
            rendezvousStarted = tag.getLong("Rendezvous");
            if (tag.contains("FreightDock") && tag.contains("FreightLanding")) {
                returnDock = BlockPos.of(tag.getLong("FreightDock"));
                landing = BlockPos.of(tag.getLong("FreightLanding"));
            }
        }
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
