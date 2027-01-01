package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.cargo.CargoMenu;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import net.minecraft.core.BlockPos;
import cn.minerealms.ImmersiveAstra.freight.LunarHandling;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Single-use two-stage lander. The Forge descent and ascent budgets are integrated at 50 ms. */
public final class LunarCraftEntity extends Entity {
    public enum Phase { DESCENT_BURN, DESCENDING, LANDED, ASCENT_BURN, ASCENDING, APPROACH, RECOVERY, FAILED }
    private static final EntityDataAccessor<Boolean> DETACHED =
            SynchedEntityData.defineId(LunarCraftEntity.class, EntityDataSerializers.BOOLEAN);
    private static final TicketType<UUID> TICKET =
            TicketType.create("immersiveastra_lander_approach", Comparator.<UUID>naturalOrder(), 80);
    private final LunarHandling handling=new LunarHandling();
    public LunarHandling handling(){return handling;}
    private UUID owner, station;
    private final SimpleContainer cargo = new SimpleContainer(9) {
        @Override public boolean stillValid(Player player) {
            return player instanceof ServerPlayer server && cargoAccessible(server);
        }
    };

    private boolean cargoAccessible(ServerPlayer player) {
        return owner != null && owner.equals(player.getUUID()) && player.level() == level()
                && player.isAlive() && !player.isSpectator() && !isRemoved()
                && (phase == Phase.LANDED || phase == Phase.RECOVERY || phase == Phase.FAILED
                    || phase == Phase.DESCENT_BURN && phaseTime == 0 && player.getVehicle() == this)
                && (player.getVehicle() == this || !player.isPassenger() && player.distanceToSqr(position()) <= 81);
    }
    private Phase phase = Phase.DESCENT_BURN;
    private double altitude = 100000, vertical, phaseTime, propellant = 4563.2, used, energy = 200000, oxygen = 900;
    private int transfers;
    private boolean sampled, moving;
    private BlockPos landing;
    private CompletableFuture<?> preparation;
    private int wait;
    private boolean rejected;

    public LunarCraftEntity(EntityType<? extends LunarCraftEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        noCulling = true;
        setNoGravity(true);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) { builder.define(DETACHED, false); }

    void initialize(ServerPlayer pilot, Vec3 berth, UUID stationId) {
        owner = pilot.getUUID();
        station = stationId;
        int seed = getUUID().hashCode();
        landing = new BlockPos(((seed & 127) - 64) * 512 + 8, 0, (((seed >>> 7) & 127) - 64) * 512 + 8);
        setPos(berth);
    }

    public UUID stationId() {
        // Existing flights stored a berth-derived UUID instead of the station's identity.
        if (level() instanceof ServerLevel level && StationSystems.byId(level.getServer(), station) == null) {
            var origin = LunarResearchData.get(level.getServer()).origin(getUUID());
            var host = level.getServer().getLevel(SpaceRuntime.host());
            var service = host == null || origin == null ? null : StationSystems.byAnchor(host, origin);
            if (service != null && service.visit(owner)) station = service.id;
        }
        return station;
    }
    public UUID owner() { return owner; }
    public Phase phase() { return phase; }
    public boolean detached() { return entityData.get(DETACHED); }
    public boolean habitableCabin() { return oxygen > 0 && energy > 0 && phase != Phase.FAILED; }
    public int transfers() { return transfers; }
    public boolean sampled() { return sampled; }
    public boolean waitingAtStation() { return phase == Phase.DESCENT_BURN && phaseTime == 0; }
    public double propellantUsed() { return used; }

    boolean locked(ServerPlayer pilot) {
        return !moving && !isRemoved() && pilot.isAlive() && !pilot.hasDisconnected() && phase != Phase.FAILED && phase != Phase.RECOVERY;
    }

    @Override protected boolean canAddPassenger(Entity passenger) {
        if (passenger instanceof Player) return passenger.getUUID().equals(owner)
                && getPassengers().stream().noneMatch(p -> p instanceof Player);
        return CrewSeats.crew(passenger, owner) && getPassengers().stream()
                .filter(p -> !(p instanceof Player)).count() < 2;
    }

    @Override protected void positionRider(Entity passenger, MoveFunction move) {
        if (hasPassenger(passenger)) {
            var seat = passenger instanceof Player ? new Vec3(0, .75, -.35) : CrewSeats.seat(this, passenger, true);
            move.accept(passenger, getX() + seat.x, getY() + seat.y, getZ() + seat.z);
            passenger.fallDistance = 0;
        }
    }

    @Override public boolean isPickable() { return true; }

    @Override public InteractionResult interact(Player user, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(user instanceof ServerPlayer pilot)) return InteractionResult.SUCCESS;
        String action = phase == Phase.FAILED || phase == Phase.RECOVERY || pilot.isShiftKeyDown() && sampled
                ? "cargo" : pilot.isShiftKeyDown() ? "sample" : "board";
        return command(pilot, action) ? InteractionResult.CONSUME : InteractionResult.PASS;
    }

    boolean useSurface(ServerPlayer player, BlockPos clicked) {
        if (phase != Phase.LANDED || player.isPassenger() || !player.getUUID().equals(owner)) return false;
        var access = access(player.serverLevel(), player);
        if (access == null || clicked.distSqr(BlockPos.containing(access).below()) > 4
                || player.serverLevel().getBlockState(clicked).isAir()) return false;
        return command(player, player.isShiftKeyDown() ? "sample" : "board");
    }

    boolean command(ServerPlayer pilot, String key) {
        if (!pilot.getUUID().equals(owner) || pilot.level() != level() || !pilot.isAlive()
                || pilot.isSpectator() || isRemoved()) return false;
        var world = pilot.serverLevel();
        if ("status".equals(key)) {
            pilot.sendSystemMessage(Component.translatable("astra.lunar.status", Component.translatable(
                    "astra.lunar.phase." + phase.name().toLowerCase(java.util.Locale.ROOT)),
                    (int) altitude, (int) propellant, (int) energy, (int) oxygen));
            return true;
        }
        if ("cargo".equals(key) && cargoAccessible(pilot)) {
            pilot.openMenu(new SimpleMenuProvider((id, inventory, viewer) ->
                    new CargoMenu(id, inventory, cargo),
                    Component.translatable("immersiveastra.lunar.cargo.title")));
            return true;
        }
        if ("exit".equals(key) && phase == Phase.FAILED && pilot.getVehicle() == this) {
            var destination = world.dimension().equals(LunarSystems.MOON)
                    ? altitude <= 0 ? access(world, pilot) : null : home(pilot, world);
            if (destination == null || destination.distanceToSqr(position()) > 48 * 48) return false;
            if (!CrewSeats.disembark(this, destination, !world.dimension().equals(LunarSystems.MOON))) return false;
            disembark(pilot, destination);
            return true;
        }
        if (phase != Phase.LANDED || !world.dimension().equals(LunarSystems.MOON)) return false;
        if (pilot.getVehicle() == this && "return".equals(key)) {
            if (burnMass(1930) > propellant) return LunarSystems.tell(pilot, "cargo_reserve");
            var host = pilot.server.getLevel(SpaceRuntime.host());
            if (host == null || home(pilot, host) == null) return LunarSystems.tell(pilot, "station");
            var stage = LunarSystems.STAGE.get().create(world);
            if (stage == null) return false;
            stage.setPos(position());
            if (!world.addFreshEntity(stage)) return false;
            entityData.set(DETACHED, true);
            phase = Phase.ASCENT_BURN;
            phaseTime = 0;
            return true;
        }
        var exit = access(world, pilot);
        if (exit == null) return LunarSystems.tell(pilot, "blocked");
        if (pilot.getVehicle() == this && "exit".equals(key)) {
            if (!LunarEVA.equipped(pilot)) return LunarSystems.tell(pilot, "suit");
            disembark(pilot, exit);
            LunarSystems.tell(pilot, "outside");
            return true;
        }
        if (pilot.isPassenger() || pilot.distanceToSqr(exit) > 16 || Math.abs(pilot.getY() - exit.y) > 2) return false;
        if ("board".equals(key) && getPassengers().stream().noneMatch(Player.class::isInstance)
                && pilot.startRiding(this, true)) {
            LunarSystems.tell(pilot, "boarded");
            return true;
        }
        if (!"sample".equals(key) || sampled || !pilot.onGround() || !LunarEVA.equipped(pilot)) return false;
        if (pilot.getInventory().getFreeSlot() < 0) return LunarSystems.tell(pilot, "full");
        var stack = LunarResearchData.get(pilot.server).issue(this, owner);
        if (stack.isEmpty()) return false;
        sampled = true;
        if (!pilot.addItem(stack)) pilot.drop(stack, false);
        LunarSystems.tell(pilot, "sampled");
        return true;
    }

    private void disembark(ServerPlayer pilot, Vec3 exit) {
        moving = true;
        try {
            pilot.stopRiding();
            pilot.teleportTo(exit.x, exit.y, exit.z);
            pilot.setDeltaMovement(Vec3.ZERO);
            pilot.fallDistance = 0;
        } finally {
            moving = false;
        }
    }

    private Vec3 access(ServerLevel level, ServerPlayer pilot) {
        for (int dx : new int[]{6, -6}) for (int dz : new int[]{0, -2, 2}) {
            var pos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, landing.offset(dx, 0, dz));
            if (Math.abs(pos.getY() - landing.getY()) > 3 || !level.getWorldBorder().isWithinBounds(pos)) continue;
            var below = level.getBlockState(pos.below());
            if (!below.isFaceSturdy(level, pos.below(), Direction.UP) || !below.getFluidState().isEmpty()
                    || below.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)) continue;
            var feet = Vec3.atBottomCenterOf(pos);
            var body = AABB.ofSize(feet.add(0, 1, 0), 0.8, 2, 0.8);
            if (!level.containsAnyLiquid(body) && level.noCollision(pilot, body)) return feet;
        }
        return null;
    }

    private boolean prepareMoon(ServerLevel moon, ServerPlayer pilot) {
        var center = new ChunkPos(landing);
        moon.getChunkSource().addRegionTicket(TICKET, center, 3, getUUID());
        if (preparation == null) {
            var tasks = new java.util.ArrayList<CompletableFuture<?>>();
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                tasks.add(moon.getChunkSource().getChunkFuture(center.x + x, center.z + z, ChunkStatus.FULL, true)
                        .thenAccept(result -> result.orElseThrow(() -> new IllegalStateException("Missing lunar chunk"))));
            }
            preparation = CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new));
        }
        if (preparation.isCompletedExceptionally() || ++wait > 600) {
            fail(pilot);
            return false;
        }
        if (!preparation.isDone()) return false;
        for (var pos : BlockPos.spiralAround(landing, 12, Direction.EAST, Direction.SOUTH)) {
            landing = moon.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos).immutable();
            var box = new AABB(landing).inflate(4, 0, 4).expandTowards(0, 10, 0);
            if (moon.getWorldBorder().isWithinBounds(box) && moon.noCollision(box) && !moon.containsAnyLiquid(box)
                    && moon.getBlockState(landing.below()).isFaceSturdy(moon, landing.below(), Direction.UP)
                    && access(moon, pilot) != null) return true;
        }
        fail(pilot);
        return false;
    }

    private double burnMass(double dv) {
        int units = 0;
        for (int slot = 0; slot < cargo.getContainerSize(); slot++) units += cargo.getItem(slot).getCount();
        return (1400 + propellant + units * cn.minerealms.ImmersiveAstra.hv.HvCargo.ITEM_MASS)
                * -Math.expm1(-dv / (345 * 9.80665));
    }

    private boolean burn(double dv) {
        double needed = burnMass(dv);
        if (needed > propellant) return false;
        propellant -= needed;
        used += needed;
        return true;
    }

    @Override public void tick() {
        super.tick();
        if(phase==Phase.LANDED)handling.tick(this,cargo::getItem,cargo::setItem,()->burnMass(1930)<=propellant);
        if (!(level() instanceof ServerLevel level)) return;
        if (phase == Phase.FAILED) {
            if (level.dimension().equals(LunarSystems.MOON) && isVehicle() && landing != null && altitude > 0) {
                altitude = Math.max(0, altitude - 140);
                positionAboveMoon();
            }
            return;
        }
        if (phase == Phase.RECOVERY) {
            if (cargo.isEmpty() && !isVehicle()) discard();
            return;
        }
        var pilot = getPassengers().stream().filter(ServerPlayer.class::isInstance)
                .map(ServerPlayer.class::cast).filter(player -> player.getUUID().equals(owner)).findFirst().orElse(null);
        if (pilot == null) return;
        if (tickCount % 40 == 1) level.getChunkSource().addRegionTicket(TICKET, chunkPosition(), 2, getUUID());
        energy = Math.max(0, energy - 1.25);
        oxygen = Math.max(0, oxygen - .001 * getPassengers().size());
        if (!habitableCabin()) { fail(pilot); return; }
        pilot.setAirSupply(pilot.getMaxAirSupply());
        if (phase == Phase.LANDED) return;
        if (phase == Phase.DESCENT_BURN) {
            if (phaseTime == 0 && burnMass(3780) > propellant) {
                LunarSystems.tell(pilot, "cargo_reserve");
                return;
            }
            var moon = pilot.server.getLevel(LunarSystems.MOON);
            if (moon == null) { fail(pilot); return; }
            if (phaseTime == 0 && !prepareMoon(moon, pilot)) return;
            if (tickCount % 40 == 0) moon.getChunkSource().addRegionTicket(TICKET, new ChunkPos(landing), 3, getUUID());
        }
        if (tickCount % 20 == 0) commandStatus(pilot);
        advance(level, pilot, .05);
    }

    private void commandStatus(ServerPlayer pilot) {
        pilot.displayClientMessage(Component.translatable("astra.lunar.flight",
                Component.translatable("astra.lunar.phase." + phase.name().toLowerCase(java.util.Locale.ROOT)),
                (int) altitude, (int) propellant), true);
    }

    private void advance(ServerLevel level, ServerPlayer pilot, double dt) {
        phaseTime += dt;
        if (phase == Phase.DESCENT_BURN) {
            if (!burn(1850 * Math.min(dt, 30 - (phaseTime - dt)) / 30)) { fail(pilot); return; }
            if (phaseTime >= 30) {
                var moon = pilot.server.getLevel(LunarSystems.MOON);
                if (moon == null) { fail(pilot); return; }
                transfer(pilot, moon, new Vec3(landing.getX() + .5, 8000, landing.getZ() + .5), Phase.DESCENDING);
            }
        } else if (phase == Phase.DESCENDING) {
            double gravity = 4.9048695e12 / Math.pow(1737400 + altitude, 2);
            double target = -Math.max(2, Math.min(1500, altitude * .08));
            vertical += Math.max(-gravity, Math.min(8, (target - vertical) * .12)) * dt;
            altitude = Math.max(0, altitude + vertical * dt);
            positionAboveMoon();
            if (altitude <= 0) {
                vertical = 0;
                phase = Phase.LANDED;
                pilot.sendSystemMessage(Component.translatable("astra.lunar.landed"));
            }
        } else if (phase == Phase.ASCENT_BURN) {
            if (!burn(1900 * Math.min(dt, 25 - (phaseTime - dt)) / 25)) { fail(pilot); return; }
            if (phaseTime >= 25) phase = Phase.ASCENDING;
        } else if (phase == Phase.ASCENDING) {
            vertical = Math.min(1300, vertical + 10 * dt);
            altitude = Math.min(100000, altitude + vertical * dt);
            positionAboveMoon();
            if (altitude >= 100000 && tickCount % 20 == 0) {
                var host = pilot.server.getLevel(SpaceRuntime.host());
                var arrival = host == null ? null : home(pilot, host);
                if (arrival == null) { LunarSystems.tell(pilot, "station"); return; }
                transfer(pilot, host, targetPort(pilot, arrival).add(-10, 0, 0), Phase.APPROACH);
            }
        } else if (phase == Phase.APPROACH) {
            var exit = home(pilot, level);
            if (exit == null || transfers != 2) return;
            Vec3 delta = targetPort(pilot, exit).subtract(position());
            if (delta.lengthSqr() > .04) {
                setPos(position().add(delta.normalize().scale(Math.min(delta.length(), dt * 5))));
                return;
            }
            var carrier = CrewSeats.carrier(level, stationId(), owner, position());
            if (carrier != null) CrewSeats.follow(this, carrier, owner);
            if (!CrewSeats.disembark(this, exit, true)) return;
            disembark(pilot, exit);
            LunarResearchData.get(pilot.server).returned(getUUID(), owner);
            pilot.sendSystemMessage(Component.translatable("astra.lunar.home"));
            phase = Phase.RECOVERY;
        }
    }

    private void positionAboveMoon() {
        double floor = landing.getY() + 5;
        setPos(landing.getX() + .5, floor + altitude * (8000 - floor) / 100000, landing.getZ() + .5);
    }

    private void transfer(ServerPlayer pilot, ServerLevel target, Vec3 pos, Phase next) {
        moving = true;
        try {
            phase = next;
            phaseTime = 0;
            var moved = changeDimension(new DimensionTransition(target, pos, Vec3.ZERO,
                    0, 0, DimensionTransition.PLACE_PORTAL_TICKET));
            if (moved instanceof LunarCraftEntity craft && craft.level() == target) {
                craft.transfers++;
                if (pilot.level() == target && !pilot.isPassenger()) pilot.startRiding(craft, true);
                craft.getPassengers().forEach(craft::positionRider);
            } else fail(pilot);
        } finally {
            moving = false;
        }
    }

    private Vec3 targetPort(ServerPlayer pilot, Vec3 exit) {
        var origin = LunarResearchData.get(pilot.server).origin(getUUID());
        return origin == null ? exit.add(12,0,0) : cn.minerealms.ImmersiveAstra.station.StationLunarPort.berth(origin);
    }

    private Vec3 home(ServerPlayer pilot, ServerLevel host) {
        var origin = LunarResearchData.get(pilot.server).origin(getUUID());
        // Legacy flights predate route reservations and retain the original return behavior.
        if (origin != null && (!origin.equals(StationSystems.station(pilot, host))
                || !StationSystems.orbiting(host, origin, "moon"))) return null;
        return StationSystems.arrival(pilot, host);
    }

    @Override public void remove(RemovalReason reason) {
        if (reason.shouldDestroy() && !moving && level() instanceof ServerLevel host) {
            releaseTickets(host);
            LunarResearchData.get(host.getServer()).clear(getUUID());
        }
        super.remove(reason);
    }

    private void releaseTickets(ServerLevel world) {
        world.getChunkSource().removeRegionTicket(TICKET, chunkPosition(), 2, getUUID());
        var moon = world.getServer().getLevel(LunarSystems.MOON);
        if (moon != null && landing != null)
            moon.getChunkSource().removeRegionTicket(TICKET, new ChunkPos(landing), 3, getUUID());
    }

    private void fail(ServerPlayer pilot) {
        releaseTickets(pilot.serverLevel());
        LunarResearchData.get(pilot.server).clear(getUUID());
        phase = Phase.FAILED;
        if (!rejected) LunarSystems.tell(pilot, "failed");
        rejected = true;
    }

    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        handling.save(tag);
        if (owner == null || station == null || landing == null) return;
        tag.putUUID("Owner", owner);
        tag.putUUID("Station", station);
        tag.putString("Phase", phase.name());
        tag.putLong("Landing", landing.asLong());
        tag.putDouble("Altitude", altitude);
        tag.putDouble("Vertical", vertical);
        tag.putDouble("PhaseTime", phaseTime);
        tag.putDouble("Propellant", propellant);
        tag.putDouble("Used", used);
        tag.putDouble("Energy", energy);
        tag.putDouble("Oxygen", oxygen);
        tag.putInt("Transfers", transfers);
        tag.putBoolean("Sampled", sampled);
        tag.put("Cargo", cargo.createTag(registryAccess()));
        tag.putBoolean("Detached", detached());
    }

    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        handling.load(tag);
        if (!tag.hasUUID("Owner") || !tag.hasUUID("Station") || !tag.contains("Landing")) {
            phase = Phase.FAILED;
            return;
        }
        if (tag.contains("Cargo")) cargo.fromTag(tag.getList("Cargo", 10), registryAccess());
        owner = tag.getUUID("Owner");
        station = tag.getUUID("Station");
        landing = BlockPos.of(tag.getLong("Landing"));
        try { phase = Phase.valueOf(tag.getString("Phase")); }
        catch (IllegalArgumentException invalid) { phase = Phase.FAILED; }
        altitude = tag.getDouble("Altitude");
        vertical = tag.getDouble("Vertical");
        phaseTime = tag.getDouble("PhaseTime");
        propellant = tag.getDouble("Propellant");
        used = tag.getDouble("Used");
        energy = tag.getDouble("Energy");
        oxygen = tag.getDouble("Oxygen");
        transfers = tag.getInt("Transfers");
        sampled = tag.getBoolean("Sampled");
        entityData.set(DETACHED, tag.getBoolean("Detached"));
        if (!Double.isFinite(altitude + vertical + phaseTime + propellant + used + energy + oxygen)
                || propellant < 0 || used < 0 || Math.abs(propellant + used - 4563.2) > .1) phase = Phase.FAILED;
    }
}
