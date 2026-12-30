package cn.minerealms.ImmersiveAstra.rocket;

import cn.minerealms.ImmersiveAstra.crew.CrewSystems;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorConstruction;
import cn.minerealms.ImmersiveAstra.launch.LaunchCargo;
import cn.minerealms.ImmersiveAstra.hv.*;
import cn.minerealms.ImmersiveAstra.launch.LaunchSystems;
import cn.minerealms.ImmersiveAstra.launch.LaunchComplexMachine;
import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import cn.minerealms.ImmersiveAstra.station.*;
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
import org.joml.Quaternionf;

import java.util.Comparator;
import java.util.UUID;

import static cn.minerealms.ImmersiveAstra.rocket.MissionPhase.*;

/** Heavy vehicle origin is the command module. The launch deck lies 121.1 m below it. */
public final class RocketEntity extends FlightRocket {
    private static final EntityDataAccessor<CompoundTag> STATE =
            SynchedEntityData.defineId(RocketEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final TicketType<UUID> TICKET = TicketType.create("astra_heavy", Comparator.<UUID>naturalOrder(), 90);
    private static final Vec3 SEAT = new Vec3(0, -1.17, .9);
    private final HeavyFlight flight = new HeavyFlight();
    public static final int GROUND_FUEL = 10_000, GROUND_OXIDIZER = 16_000;
    public static final long GROUND_ENERGY = 2_000_000;
    private int loadedFuel, loadedOxidizer;
    private long loadedEnergy;
    private UUID owner;
    private BlockPos deck, supplyBerth;
    private UUID supplyStation;
    private boolean checkedSupplyReceipt, construction;
    private boolean crew, docked, free, lights = true, hold = true;
    private Vec3 seat = SEAT, velocity = Vec3.ZERO, spin = Vec3.ZERO, angle = Vec3.ZERO;
    private int control, lastControl = -100, crossings;

    public RocketEntity(EntityType<? extends RocketEntity> type, Level level) {
        super(type, level);
        noCulling = true;
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(STATE, new CompoundTag());
    }

    public CompoundTag state() { return entityData.get(STATE); }
    public MissionPhase stage() {
        return level().isClientSide ? MissionPhase.values()[state().getInt("Stage")] : flight.phase;
    }
    @Override public HvFlightComputer.Phase phase() { return HeavyFlight.publicPhase(stage()); }
    @Override public double flightAltitude() { return level().isClientSide ? state().getDouble("Altitude") : flight.navigation.altitude(); }
    @Override public float throttle() { return stage().thrusting() ? 1 : 0; }
    @Override public int parts() { return level().isClientSide ? state().getInt("Parts") : flight.parts; }
    @Override public boolean isCrewed() { return level().isClientSide ? state().getBoolean("Crew") : crew; }
    @Override public boolean holdCountdown() {
        if (crew || flight.phase != COUNTDOWN) return false;
        flight.enter(PAD);
        if (supplyStation != null && level() instanceof ServerLevel world) {
            S50FreightLeases.end(world, getUUID());
            supplyStation = null;
            supplyBerth = null;
            construction = false;
        }
        update();
        return true;
    }
    public int loadedFuel() { return loadedFuel; }
    public int loadedOxidizer() { return loadedOxidizer; }
    public long loadedEnergy() { return loadedEnergy; }
    @Override public boolean loaded() {
        return loadedFuel >= GROUND_FUEL && loadedOxidizer >= GROUND_OXIDIZER && loadedEnergy >= GROUND_ENERGY;
    }
    public void addGroundResources(int fuel, int oxidizer, long energy) {
        loadedFuel = Math.clamp(loadedFuel + fuel, 0, GROUND_FUEL);
        loadedOxidizer = Math.clamp(loadedOxidizer + oxidizer, 0, GROUND_OXIDIZER);
        loadedEnergy = Math.clamp(loadedEnergy + energy, 0, GROUND_ENERGY);
    }
    @Override public boolean docked() { return docked; }
    @Override public BlockPos pad() { return deck == null ? null : deck.below(); }
    @Override public boolean staged() { return stage() == PAD; }
    @Override public int transfers() { return crossings; }
    @Override public UUID owner() { return owner; }
    @Override protected int seatCount() { return 3; }
    @Override public HvVehicle vehicle() { return HvVehicle.C20; }
    @Override public HvPropulsion propulsion() { return HvPropulsion.CHEMICAL; }
    @Override public HvFlightComputer.Snapshot telemetry() { return flight.snapshot(); }
    @Override public boolean landed() { return stage() == LANDED; }
    @Override public boolean isPickable() { return landed() || stage() == ORBIT || staged(); }
    @Override public boolean atPad(BlockPos pad) { return stage() == PAD && pad.above().equals(deck); }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 8192. * 8192.; }
    @Override public boolean shouldRiderSit() { return !state().getBoolean("Free"); }

    @Override public void prepare(ServerPlayer pilot, BlockPos pos, HvVehicle vehicle, HvPropulsion engine) {
        prepare(pilot.getUUID(), pos);
    }

    public void prepare(UUID actor, BlockPos pos) {
        owner = actor;
        deck = pos.immutable();
        setPos(Vec3.atBottomCenterOf(deck).add(0, 121.1, 0));
        update();
    }

    @Override public boolean start(ServerPlayer pilot, boolean crewed) {
        if (!pilot.getUUID().equals(owner) || flight.phase != PAD || !loaded() || isRemoved()) return false;
        if (crewed ? !prepareCrew(pilot, true) : pilot.isPassenger() || isVehicle() || !CrewSystems.vacuumReady(pilot)) return false;
        crew = crewed;
        if (crew) {
            pilot.sendSystemMessage(Component.translatable("astra.launch.controls"));
        }
        flight.enter(COUNTDOWN);
        update();
        return true;
    }

    public boolean startSupply(ServerLevel world, UUID actor, UUID station, BlockPos controller) {
        return startSupply(world, actor, station, controller, false);
    }

    public boolean delivering() { return supplyStation != null && !landed(); }

    public boolean constructionFor(UUID route, UUID actor) {
        return construction && flight.phase == ORBIT && !crew && !isVehicle()
                && owner != null && owner.equals(actor) && supplyStation != null && supplyStation.equals(route);
    }

    public boolean startSupply(ServerLevel world, UUID actor, UUID station, BlockPos controller, boolean elevator) {
        if (level() != world || actor == null || !actor.equals(owner) || !staged() || !loaded() || isRemoved()
                || isVehicle() || crew || hasLuggage() || station == null || controller == null) return false;
        var berth = elevator ? ElevatorConstruction.destination(world.getServer(), station, actor)
                : S50Supply.destination(world, station, actor);
        if (berth == null || LaunchCargo.contents(this).stream().noneMatch(stack ->
                elevator ? stack.is(ElevatorConstruction.casing()) : !stack.isEmpty())) return false;
        construction = elevator;
        checkedSupplyReceipt = false;
        supplyStation = station;
        supplyBerth = berth;
        S50FreightLeases.begin(world, getUUID(), controller, deck, supplyBerth);
        flight.enter(COUNTDOWN);
        update();
        return true;
    }

    @Override public void remove(RemovalReason reason) {
        if (reason.shouldDestroy() && supplyStation != null && tickCount > 0 && level() instanceof ServerLevel world) {
            S50FreightLeases.end(world, getUUID());
        }
        super.remove(reason);
    }

    @Override public boolean depart(ServerPlayer pilot) {
        if (!pilot.getUUID().equals(owner) || flight.phase != ORBIT || !crew || isRemoved() || free) return false;
        if (docked) {
            var station = currentDock(pilot);
            if (!hardLocked(pilot.serverLevel(), station) || !crewAuthorized(pilot.serverLevel())) return false;
        }
        if (!boardForReturn(pilot)) return false;
        releaseCrewBerth(pilot.serverLevel());
        docked = false;
        crewManifest().forEach(StationSystems::allowSiteTransition);
        restrain();
        flight.enter(SPS_SETTLE);
        update();
        return true;
    }

    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer pilot) || isRemoved()) return InteractionResult.FAIL;
        if (flight.phase == PAD) return boardCrew(pilot) ? InteractionResult.CONSUME : InteractionResult.FAIL;
        if (flight.phase == ORBIT && crew)
            return (pilot.getUUID().equals(owner) ? depart(pilot) : boardCrew(pilot)) ? InteractionResult.CONSUME : InteractionResult.FAIL;
        if (!pilot.getUUID().equals(owner)) return InteractionResult.FAIL;
        if (!readyForRecovery()) return InteractionResult.FAIL;
        var data = new ItemStack(Propulsion.ORBITAL_DATA.get());
        if (!LaunchSystems.routeProof(this, data) && !pilot.addItem(data)) pilot.drop(data, false);
        finishRecovery(pilot.serverLevel());
        return InteractionResult.CONSUME;
    }

    public boolean readyForRecovery() {
        return landed() && flight.verified && crossings == 2 && level().dimension() == Level.OVERWORLD
                && getPassengers().isEmpty() && !isRemoved()
                && getPersistentData().getList("AstraHeavyCargo", net.minecraft.nbt.Tag.TAG_COMPOUND).isEmpty();
    }

    public void finishRecovery(ServerLevel level) {
        if (getPersistentData().contains("AstraSite"))
            cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets.heavyRecovered(level,
                    BlockPos.of(getPersistentData().getLong("AstraSite")), this);
        discard();
    }

    public boolean dockCrew(ServerPlayer actor, UUID stationId) {
        if (actor != pilot() || !crew || docked || free || flight.phase != ORBIT
                || !SpaceRuntime.inSpace(actor.serverLevel()) || crewTarget != null && !crewTarget.equals(stationId)) return false;
        var target = StationSystems.byId(actor.server, stationId);
        if (target == null || !target.dock(owner) || !target.orbiting("earth")
                || crewManifest().stream().anyMatch(rider -> !target.visit(rider.getUUID()))) return false;
        boolean selected = crewTarget != null;
        crewTarget = stationId;
        dock(actor);
        if (!docked && !selected) {
            releaseCrewBerth(actor.serverLevel());
            crewTarget = null;
        }
        return docked;
    }

    @Override protected boolean hardLocked(ServerLevel level, StationService station) {
        if (station == null || !docked || !crew || flight.phase != ORBIT || !station.id.equals(crewTarget)
                || level != level() || flight.power <= 0) return false;
        var port = StationBerths.Port.P3;
        return StationBerths.get(level.getServer()).moored(station.id, getUUID(), port)
                && StationPassengerPorts.clear(level, station, port, this)
                && StationPassengerPorts.position(station, port).distanceToSqr(position()) < .01;
    }

    private void dock(ServerPlayer player) {
        if (!(level() instanceof ServerLevel space) || !SpaceRuntime.inSpace(space) || docked || free || flight.phase != ORBIT) return;
        if (!landAtReservedBerth(space, true)) {
            player.displayClientMessage(Component.translatable("astra.launch.no_dock"), true);
            return;
        }
        restrain();
        docked = true;
        update();
    }

    void control(ServerPlayer player, int bits) {
        if (!player.getUUID().equals(owner) || player.getVehicle() != this || lastControl == tickCount
                || bits < 0 || bits >= 4096 || !crew) return;
        control = bits;
        lastControl = tickCount;
        if ((bits & 512) != 0) lights = !lights;
        if (flight.phase != ORBIT || docked) return;
        if ((bits & 64) != 0) {
            if (free) restrain();
            else { free = true; seat = new Vec3(0, -1.95, .1); }
        }
        if ((bits & 128) != 0 && !free) { hold = !hold; spin = Vec3.ZERO; }
        if ((bits & 256) != 0) dock(player);
        else if ((bits & 1024) != 0) depart(player);
        update();
    }

    private void restrain() {
        free = false;
        seat = SEAT;
        velocity = spin = angle = Vec3.ZERO;
        hold = true;
    }

    private void cabin() {
        if (tickCount - lastControl > 5) control = 0;
        if (flight.phase != ORBIT || docked) return;
        Vec3 axes = new Vec3(((control >> 3) & 1) - ((control >> 2) & 1),
                ((control >> 4) & 1) - ((control >> 5) & 1), ((control >> 1) & 1) - (control & 1));
        if (free) {
            velocity = velocity.scale(.9).add(axes.scale(.008));
            Vec3 next = seat.add(velocity);
            seat = new Vec3(Math.clamp(next.x, -2.35, 3.45), Math.clamp(next.y, -1.95, -.95),
                    Math.clamp(next.z, -.7, next.x > 2 ? 1.45 : .4));
        } else if (!hold && flight.rcs > 0 && flight.power > 0) {
            spin = spin.scale(.96).add(axes.z * .025, axes.x * .025, axes.y * .025);
            angle = angle.add(spin);
            flight.rcs = Math.max(0, flight.rcs - axes.length() * .00045);
        }
    }

    public Quaternionf attitude() {
        var angles = level().isClientSide ? vector(state(), "Angle") : angle;
        return new Quaternionf().rotationYXZ((float)Math.toRadians(angles.y), (float)Math.toRadians(angles.x),
                (float)Math.toRadians(angles.z));
    }

    @Override protected void positionRider(Entity passenger, Entity.MoveFunction move) {
        if (!hasPassenger(passenger)) return;
        int index = seatOf(passenger);
        var local = index == 0 ? (level().isClientSide ? vector(state(), "Seat") : seat)
                : new Vec3(index == 1 ? -1.55 : 1.55, SEAT.y, SEAT.z);
        var offset = attitude().transform(local.toVector3f());
        move.accept(passenger, getX() + offset.x, getY() + offset.y, getZ() + offset.z);
    }

    @Override public void tick() {
        tickBase();
        if (!(level() instanceof ServerLevel world) || deck == null) return;
        if (supplyStation != null && !checkedSupplyReceipt) {
            checkedSupplyReceipt = true;
            if (construction) ElevatorConstruction.reconcile(world, this, supplyStation, owner);
            else S50Supply.reconcile(world, this, owner);
        }
        if (flight.phase == PAD || landed()) return;
        if (supplyStation != null && flight.phase == COUNTDOWN && flight.ticks % 10 == 0
                && (!LaunchComplexMachine.permitsSupplyDeparture(this) || !(construction
                ? supplyBerth.equals(ElevatorConstruction.destination(world.getServer(), supplyStation, owner))
                : supplyBerth.equals(S50Supply.destination(world, supplyStation, owner))))) {
            holdCountdown();
            return;
        }
        if (supplyStation != null && flight.phase == ORBIT && SpaceRuntime.inSpace(world)) {
            var target = Vec3.atCenterOf(supplyBerth);
            var delta = target.subtract(position());
            if (delta.lengthSqr() > 1) {
                setPos(position().add(delta.normalize().scale(.3)));
                return;
            }
            if (construction) ElevatorConstruction.receive(world, this, supplyStation, owner);
            else S50Supply.receive(world, this, supplyStation, owner);
            flight.enter(SPS_SETTLE);
            update();
        }
        if (crew && flight.phase == COUNTDOWN && (pilot() == null || !crewAuthorized(world))) {
            flight.enter(PAD);
            releaseCrewBerth(world);
            releaseCrew();
            crew = false;
            update();
            return;
        }
        for (var player : crewManifest()) {
            player.fallDistance = 0;
            CrewSystems.protect(player);
        }
        if (flight.phase == ORBIT && crew && (docked || pilot() != null) && !crewAuthorized(world)) {
            releaseCrewBerth(world);
            docked = false;
            crewManifest().forEach(StationSystems::allowSiteTransition);
            restrain();
            flight.enter(SPS_SETTLE);
            update();
        }
        if (docked) return;
        if (tickCount % 40 == 1) world.getChunkSource().addRegionTicket(TICKET, chunkPosition(), 2, getUUID());
        if (flight.phase == COAST && crossings == 0 || flight.phase == REENTRY && crossings == 1) {
            transfer(world);
            return;
        }
        cabin();
        var before = flight.phase;
        int rate = flight.phase == ORBIT && crew || flight.phase == COUNTDOWN ? 1 : 4;
        for (int i = 0; i < rate && flight.phase == before; i++) flight.step(crew);
        if (flight.phase == SPS_SETTLE && before == ORBIT) {
            releaseCrewBerth(world);
            restrain();
        }
        if (before != flight.phase || tickCount % 2 == 0) update();
        if (flight.phase == COAST && crossings == 0 || flight.phase == REENTRY && crossings == 1) {
            transfer(world);
            return;
        }
        if (flight.phase != ORBIT || supplyStation == null) setPos(location(SpaceRuntime.inSpace(world)));
        if (flight.phase == ORBIT && before != ORBIT && pilot() != null)
            pilot().sendSystemMessage(Component.translatable("astra.launch.controls"));
        if (landed()) {
            if (supplyStation != null) S50FreightLeases.end(world, getUUID());
            var manifest = crewManifest();
            releaseCrew();
            for (int i = 0; i < manifest.size(); i++) exitOnDeck(manifest.get(i), world, i);
            var pilot = world.getServer().getPlayerList().getPlayer(owner);
            if (pilot != null) pilot.sendSystemMessage(Component.translatable("astra.flight.returned"));
        }
    }

    private void transfer(ServerLevel world) {
        boolean up = crossings == 0;
        var destination = world.getServer().getLevel(up ? SpaceRuntime.host() : Level.OVERWORLD);
        // Hold this phase and retry if the destination is unavailable or a travel event vetoes it.
        if (destination == null) return;
        var arrival = up && supplyBerth != null ? Vec3.atCenterOf(supplyBerth).add(0, 42, 0) : location(up);
        if (!destination.hasChunkAt(BlockPos.containing(arrival)) && supplyBerth != null) return;
        releasingCrew = true;
        try {
            var moved = cn.minerealms.ImmersiveAstra.network.FlightBoundary.cross(this, new DimensionTransition(destination, arrival, Vec3.ZERO,
                    0, 0, DimensionTransition.PLACE_PORTAL_TICKET));
            if (moved instanceof RocketEntity next && next.level() == destination) {
                next.crossings++;
                destination.getChunkSource().addRegionTicket(TICKET, next.chunkPosition(), 2, next.getUUID());
                next.crewManifest().forEach(CrewSystems::protect);
            }
        } finally { releasingCrew = false; }
    }

    private void exitOnDeck(ServerPlayer rider, ServerLevel level, int seat) {
        // The 24 x 32 exhaust channel underneath the vehicle has no walking surface.
        for (int radius = 12 + seat; radius <= 21; radius++) {
            for (var face : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                BlockPos feet = deck.relative(face, radius);
                if (!level.isLoaded(feet) || !level.getWorldBorder().isWithinBounds(feet)
                        || !level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), net.minecraft.core.Direction.UP))
                    continue;
                Vec3 target = Vec3.atBottomCenterOf(feet);
                var box = rider.getBoundingBox().move(target.subtract(rider.position()));
                if (!level.noCollision(rider, box) || level.containsAnyLiquid(box)) continue;
                rider.teleportTo(target.x, target.y, target.z);
                rider.fallDistance = 0;
                return;
            }
        }
        rider.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                net.minecraft.world.effect.MobEffects.SLOW_FALLING, 140, 0, false, false));
    }

    private Vec3 location(boolean space) {
        double height = Math.clamp(flight.navigation.altitude() / 350000., 0., 1.);
        double y = space ? SpaceRuntime.SPACE_ENTRY_HEIGHT + 105 : deck.getY() +
                (crossings < 2 && flight.phase != REENTRY ? 121.1 + height * 100 :
                        flight.phase == CHUTES || flight.phase == LANDED ? 2.9 + Math.sqrt(height * 350000 / 3000) * 60
                                : 62.9 + 158.2 * (height * 350000 - 3000) / 347000);
        var column = space && supplyBerth != null ? supplyBerth : deck;
        return new Vec3(column.getX() + .5, y, column.getZ() + .5);
    }

    private static Vec3 vector(CompoundTag tag, String id) {
        return new Vec3(tag.getDouble(id+"X"), tag.getDouble(id+"Y"), tag.getDouble(id+"Z"));
    }
    private static void vector(CompoundTag tag, String id, Vec3 vector) {
        tag.putDouble(id+"X", vector.x); tag.putDouble(id+"Y", vector.y); tag.putDouble(id+"Z", vector.z);
    }

    private void update() {
        var tag = new CompoundTag();
        tag.putInt("Stage", flight.phase.ordinal());
        tag.putInt("Clock", flight.ticks);
        tag.putInt("Parts", flight.parts);
        tag.putDouble("Altitude", flight.navigation.altitude());
        tag.putDouble("Speed", flight.navigation.speed());
        tag.putDouble("Fuel", flight.fuel);
        tag.putDouble("Power", flight.power);
        tag.putDouble("RCS", flight.rcs);
        tag.putBoolean("Free", free);
        tag.putBoolean("Hold", hold);
        tag.putBoolean("Lights", lights);
        tag.putBoolean("Crew", crew);
        tag.putBoolean("Hatch", docked || landed());
        vector(tag, "Angle", angle);
        vector(tag, "Seat", seat);
        entityData.set(STATE, tag);
    }

    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        if (owner == null || deck == null) return;
        saveCrewSeats(tag);
        flight.save(tag);
        tag.putUUID("Owner", owner);
        tag.putInt("LoadedFuel", loadedFuel);
        tag.putInt("LoadedOxidizer", loadedOxidizer);
        tag.putLong("LoadedEnergy", loadedEnergy);
        if (supplyStation != null) {
            tag.putUUID("SupplyStation", supplyStation);
            tag.putBoolean("ElevatorConstruction", construction);
            tag.putLong("SupplyBerth", supplyBerth.asLong());
        }
        tag.putLong("Deck", deck.asLong());
        tag.putInt("Crossings", crossings);
        tag.putBoolean("Crew", crew);
        tag.putBoolean("Docked", docked);
        tag.putBoolean("Free", free);
        tag.putBoolean("Hold", hold);
        tag.putBoolean("Lights", lights);
        vector(tag, "Seat", seat);
        vector(tag, "Angle", angle);
        vector(tag, "Spin", spin);
    }

    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        if (!tag.hasUUID("Owner")) return;
        loadCrewSeats(tag);
        owner = tag.getUUID("Owner");
        // Old pads could only spawn a heavy stack once their controller had filled it.
        loadedFuel = tag.contains("LoadedFuel") ? Math.clamp(tag.getInt("LoadedFuel"), 0, GROUND_FUEL) : GROUND_FUEL;
        loadedOxidizer = tag.contains("LoadedOxidizer") ? Math.clamp(tag.getInt("LoadedOxidizer"), 0, GROUND_OXIDIZER) : GROUND_OXIDIZER;
        loadedEnergy = tag.contains("LoadedEnergy") ? Math.clamp(tag.getLong("LoadedEnergy"), 0, GROUND_ENERGY) : GROUND_ENERGY;
        if (tag.hasUUID("SupplyStation") && tag.contains("SupplyBerth")) {
            supplyStation = tag.getUUID("SupplyStation");
            construction = tag.getBoolean("ElevatorConstruction");
            supplyBerth = BlockPos.of(tag.getLong("SupplyBerth"));
        }
        deck = BlockPos.of(tag.getLong("Deck"));
        flight.load(tag);
        crossings = tag.getInt("Crossings");
        crew = tag.getBoolean("Crew");
        docked = tag.getBoolean("Docked");
        free = tag.getBoolean("Free");
        hold = tag.getBoolean("Hold");
        lights = tag.getBoolean("Lights");
        seat = vector(tag, "Seat");
        angle = vector(tag, "Angle");
        spin = vector(tag, "Spin");
        update();
    }
}
