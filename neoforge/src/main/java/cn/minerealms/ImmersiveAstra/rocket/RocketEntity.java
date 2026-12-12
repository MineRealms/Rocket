package cn.minerealms.ImmersiveAstra.rocket;

import cn.minerealms.ImmersiveAstra.crew.CrewSystems;
import cn.minerealms.ImmersiveAstra.hv.*;
import cn.minerealms.ImmersiveAstra.launch.LaunchSystems;
import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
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
    private UUID owner;
    private BlockPos deck;
    private boolean crew, docked, free, lights = true, hold = true;
    boolean releasing;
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
        if (crew || flight.phase != COUNTDOWN || !getPersistentData().getList("AstraHeavyCargo", 10).isEmpty()) return false;
        flight.enter(PAD);
        update();
        return true;
    }
    @Override public boolean docked() { return docked; }
    @Override public BlockPos pad() { return deck == null ? null : deck.below(); }
    @Override public boolean staged() { return stage() == PAD; }
    @Override public int transfers() { return crossings; }
    @Override public UUID owner() { return owner; }
    @Override public HvVehicle vehicle() { return HvVehicle.C20; }
    @Override public HvPropulsion propulsion() { return HvPropulsion.CHEMICAL; }
    @Override public HvFlightComputer.Snapshot telemetry() { return flight.snapshot(); }
    @Override public boolean landed() { return stage() == LANDED; }
    @Override public boolean isPickable() { return landed() || stage() == ORBIT; }
    @Override public boolean atPad(BlockPos pad) { return stage() == PAD && pad.above().equals(deck); }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 8192. * 8192.; }
    @Override public boolean shouldRiderSit() { return !state().getBoolean("Free"); }

    @Override public void prepare(ServerPlayer pilot, BlockPos pos, HvVehicle vehicle, HvPropulsion engine) {
        owner = pilot.getUUID();
        deck = pos.immutable();
        setPos(Vec3.atBottomCenterOf(deck).add(0, 121.1, 0));
        update();
    }

    @Override public boolean start(ServerPlayer pilot, boolean crewed) {
        if (!pilot.getUUID().equals(owner) || flight.phase != PAD || pilot.isPassenger() || isVehicle() || isRemoved()) return false;
        if (crewed ? !CrewSystems.ready(pilot) : !CrewSystems.vacuumReady(pilot)) return false;
        if (crewed && !pilot.startRiding(this, true)) return false;
        crew = crewed;
        if (crew) {
            CrewSystems.consume(pilot);
            pilot.sendSystemMessage(Component.translatable("astra.launch.controls"));
        }
        flight.enter(COUNTDOWN);
        update();
        return true;
    }

    @Override public boolean depart(ServerPlayer pilot) {
        if (!pilot.getUUID().equals(owner) || flight.phase != ORBIT || !crew || isRemoved() || free) return false;
        if (pilot.getVehicle() != this && (pilot.isPassenger() || isVehicle() || !pilot.startRiding(this, true))) return false;
        if (!CrewSystems.supplied(pilot)) {
            if (!CrewSystems.ready(pilot)) { release(); return false; }
            CrewSystems.consume(pilot);
        }
        docked = false;
        restrain();
        flight.enter(SPS_SETTLE);
        update();
        return true;
    }

    private void release() {
        releasing = true;
        try { ejectPassengers(); } finally { releasing = false; }
    }

    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer pilot) || !pilot.getUUID().equals(owner) || isRemoved()) return InteractionResult.FAIL;
        if (flight.phase == ORBIT && crew) return depart(pilot) ? InteractionResult.CONSUME : InteractionResult.FAIL;
        if (!landed() || !flight.verified || crossings != 2 || level().dimension() != Level.OVERWORLD
                || !getPersistentData().getList("AstraHeavyCargo", 10).isEmpty()) return InteractionResult.FAIL;
        var data = new ItemStack(Propulsion.ORBITAL_DATA.get());
        if (!LaunchSystems.routeProof(this, data) && !pilot.addItem(data)) pilot.drop(data, false);
        if (getPersistentData().contains("AstraSite"))
            cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets.heavyRecovered(pilot.serverLevel(),
                    BlockPos.of(getPersistentData().getLong("AstraSite")), this);
        discard();
        return InteractionResult.CONSUME;
    }

    private void dock(ServerPlayer player) {
        if (!(level() instanceof ServerLevel space) || docked || flight.phase != ORBIT) return;
        var berth = StationSystems.berth(player, space);
        // The heavy service module is 10.8 m wide. Keep its skirt west of the deck.
        if (berth != null) berth = berth.add(-3.5, 1.4, 0);
        var cabin = StationSystems.arrival(player, space);
        if (berth == null || cabin == null || !space.noCollision(this, getBoundingBox().move(berth.subtract(position())).expandTowards(0, -12, 0))
                || !space.getEntitiesOfClass(FlightRocket.class,
                getBoundingBox().move(berth.subtract(position())), e -> e != this).isEmpty()) {
            player.displayClientMessage(Component.translatable("astra.launch.no_dock"), true);
            return;
        }
        restrain();
        docked = true;
        release();
        setPos(berth);
        player.teleportTo(space, cabin.x, cabin.y, cabin.z, player.getYRot(), player.getXRot());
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
        var local = level().isClientSide ? vector(state(), "Seat") : seat;
        var offset = attitude().transform(local.toVector3f());
        move.accept(passenger, getX() + offset.x, getY() + offset.y, getZ() + offset.z);
    }

    @Override public void tick() {
        tickBase();
        if (!(level() instanceof ServerLevel world) || deck == null || flight.phase == PAD || landed()) return;
        if (getFirstPassenger() instanceof ServerPlayer player) {
            player.fallDistance = 0;
            CrewSystems.protect(player);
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
        if (flight.phase == SPS_SETTLE && before == ORBIT) restrain();
        if (before != flight.phase || tickCount % 2 == 0) update();
        if (flight.phase == COAST && crossings == 0 || flight.phase == REENTRY && crossings == 1) {
            transfer(world);
            return;
        }
        setPos(location(SpaceRuntime.inSpace(world)));
        if (flight.phase == ORBIT && before != ORBIT && getFirstPassenger() instanceof ServerPlayer pilot)
            pilot.sendSystemMessage(Component.translatable("astra.launch.controls"));
        if (landed()) {
            var passenger = getFirstPassenger() instanceof ServerPlayer rider ? rider : null;
            release();
            if (passenger != null) exitOnDeck(passenger, world);
            var pilot = world.getServer().getPlayerList().getPlayer(owner);
            if (pilot != null) pilot.sendSystemMessage(Component.translatable("astra.flight.returned"));
        }
    }

    private void transfer(ServerLevel world) {
        boolean up = crossings == 0;
        var destination = world.getServer().getLevel(up ? SpaceRuntime.SPACE : Level.OVERWORLD);
        // Hold this phase and retry if the destination is unavailable or a travel event vetoes it.
        if (destination == null) return;
        releasing = true;
        try {
            var moved = changeDimension(new DimensionTransition(destination, location(up), Vec3.ZERO,
                    0, 0, DimensionTransition.PLACE_PORTAL_TICKET));
            if (moved instanceof RocketEntity next && next.level() == destination) {
                next.crossings++;
                destination.getChunkSource().addRegionTicket(TICKET, next.chunkPosition(), 2, next.getUUID());
                if (next.getFirstPassenger() instanceof ServerPlayer pilot) CrewSystems.protect(pilot);
            }
        } finally { releasing = false; }
    }

    private void exitOnDeck(ServerPlayer rider, ServerLevel level) {
        // The 24 x 32 exhaust channel underneath the vehicle has no walking surface.
        for (int radius = 12; radius <= 21; radius++) {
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
        return new Vec3(deck.getX() + .5, y, deck.getZ() + .5);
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
        flight.save(tag);
        tag.putUUID("Owner", owner);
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
        owner = tag.getUUID("Owner");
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
