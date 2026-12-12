package cn.minerealms.ImmersiveAstra.elevator;

import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import cn.minerealms.ImmersiveAstra.station.StationService;
import net.minecraft.server.MinecraftServer;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Persist links in the overworld. Passenger leases are transient. Cargo leases persist until the receiving bus accepts delivery. */
public final class ElevatorRoutes extends SavedData {
    private static final List<BlockPos> HEAVY_LANES = List.of(
            new BlockPos(41, 0, 17), new BlockPos(17, 0, 41), new BlockPos(-17, 0, 41),
            new BlockPos(-41, 0, 17), new BlockPos(-41, 0, -17), new BlockPos(-17, 0, -41),
            new BlockPos(17, 0, -41), new BlockPos(41, 0, -17));

    public static BlockPos laneOffset(boolean heavy, int lane) {
        if (heavy) return HEAVY_LANES.get(lane);
        return new BlockPos(-9 + 6 * (lane / 2), 0, lane % 2 == 0 ? -4 : 4);
    }

    static Vec3 rotateLane(BlockPos lane, int turns) {
        int x = lane.getX(), z = lane.getZ();
        return switch (turns) {
            case 1 -> new Vec3(z, 0, -x);
            case 2 -> new Vec3(-x, 0, -z);
            case 3 -> new Vec3(-z, 0, x);
            default -> new Vec3(x, 0, z);
        };
    }

    public static int podQuarterTurn(boolean heavy, BlockPos track) {
        if (heavy && Math.abs(track.getX()) > Math.abs(track.getZ())) return track.getX() > 0 ? 1 : 3;
        return track.getZ() > 0 ? 0 : 2;
    }

    private static final TicketType<BlockPos> TICKET = TicketType.create("immersiveastra:elevator", BlockPos::compareTo, 100);
    record Route(UUID owner, BlockPos center, BlockPos orbit, BlockPos ground, boolean heavy) {}
    private record Trip(Route route, int lane, boolean up, long end) {}
    private record Shipment(Trip trip, FreightCargo cargo) {}
    // FreightData owns the manifest. This index owns only the cabin, keyed by the same dispatch ID.
    private final Map<UUID, Trip> orders = new HashMap<>();
    // Odd-numbered freight cabins start in orbit, as on the Forge lifts.
    private final Map<Route, Integer> groundedCabins = new HashMap<>();
    private static final int CARGO_LANES = 0xAA;
    private static final int DOCK_TICKS = 60;
    private final List<Shipment> shipments = new ArrayList<>();
    final List<Route> routes = new ArrayList<>();
    private final Map<UUID, Trip> passengers = new HashMap<>();

    private final Map<Route, ElevatorRelay> relays = new HashMap<>();
    ElevatorRelay relay(Route route) {
        return relays.computeIfAbsent(route, ignored -> new ElevatorRelay());
    }

    static ElevatorRoutes get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(
                new Factory<>(ElevatorRoutes::new, ElevatorRoutes::load), "immersiveastra_elevators");
    }

    private static ElevatorRoutes load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new ElevatorRoutes();
        for (Tag value : tag.getList("Routes", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) value;
            if (!row.hasUUID("Owner") || !row.contains("Center", Tag.TAG_LONG) || !row.contains("Orbit", Tag.TAG_LONG)) continue;
            var route = new Route(row.getUUID("Owner"), BlockPos.of(row.getLong("Center")),
                    BlockPos.of(row.getLong("Orbit")), row.contains("Ground", Tag.TAG_LONG)
                    ? BlockPos.of(row.getLong("Ground")) : null, row.getBoolean("Heavy"));
            data.routes.add(route);
            data.groundedCabins.put(route, row.getInt("GroundedCabins") & CARGO_LANES);
            if (row.contains("Power")) data.relay(route).load(row);
            if (route.ground == null) continue;
            for (Tag valueOrder : row.getList("Orders", Tag.TAG_COMPOUND)) {
                var order = (CompoundTag) valueOrder;
                int lane = order.getInt("Lane");
                if (!order.hasUUID("Id") || lane < 0 || lane >= 8 || lane % 2 == 0
                        || (data.occupied(route) & 1 << lane) != 0) continue;
                data.orders.putIfAbsent(order.getUUID("Id"), new Trip(route, lane,
                        order.getBoolean("Up"), order.getLong("End")));
            }
            for (Tag manifest : row.getList("Cargo", Tag.TAG_COMPOUND)) {
                var payload = (CompoundTag) manifest;
                int lane = payload.getInt("Lane");
                if (lane < 0 || lane >= 8 || lane % 2 == 0 || (data.occupied(route) & 1 << lane) != 0) continue;
                var cargo = FreightCargo.read(payload, registries);
                if (!cargo.empty()) data.shipments.add(new Shipment(
                        new Trip(route, lane, payload.getBoolean("Up"), payload.getLong("End")), cargo));
            }
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var rows = new ListTag();
        for (var route : routes) {
            var row = new CompoundTag();
            row.putUUID("Owner", route.owner);
            row.putLong("Center", route.center.asLong());
            row.putLong("Orbit", route.orbit.asLong());
            if (route.ground != null) row.putLong("Ground", route.ground.asLong());
            row.putBoolean("Heavy", route.heavy);
            row.putInt("GroundedCabins", groundedCabins.getOrDefault(route, 0));
            var manifests = new ListTag();
            for (var shipment : shipments) {
                if (shipment.trip.route != route) continue;
                var payload = shipment.cargo.save(registries);
                payload.putLong("End", shipment.trip.end);
                payload.putBoolean("Up", shipment.trip.up);
                manifests.add(payload);
            }
            row.put("Cargo", manifests);
            var dispatched = new ListTag();
            orders.forEach((id, trip) -> {
                if (trip.route != route) return;
                var order = new CompoundTag();
                order.putUUID("Id", id);
                order.putInt("Lane", trip.lane);
                order.putLong("End", trip.end);
                order.putBoolean("Up", trip.up);
                dispatched.add(order);
            });
            row.put("Orders", dispatched);
            if (relays.containsKey(route)) relays.get(route).save(row);
            rows.add(row);
        }
        tag.put("Routes", rows);
        return tag;
    }

    private static void panel(ServerPlayer player, BlockPos pos) {
        var level = player.serverLevel();
        boolean ground = level.dimension() == Level.OVERWORLD;
        if (!ground && !SpaceRuntime.inSpace(level)) return;
        var data = get(level);
        var space = player.server.getLevel(SpaceRuntime.SPACE);
        if (space == null || data.passengers.containsKey(player.getUUID())) return;
        for (var route : data.routes) {
            if (route.ground == null) continue;
            var controller = ground ? route.ground : route.orbit;
            if (!controller.closerThan(pos, route.heavy ? 192 : 40)) continue;
            var machine = terminal(level, controller, ground, route.heavy, false);
            if (machine == null) continue;
            if (!controller.closerThan(pos, 8)) {
                if (!ground) continue;
                var facing = machine.getFrontFacing();
                var datum = machine.layout.groundDatum(controller, facing);
                boolean berth = false;
                for (int i = 0; i < 8; i++) {
                    var track = laneOffset(route.heavy, i);
                    int x = track.getX(), z = track.getZ();
                    if (!route.heavy) {
                        x += 2;
                        z = Integer.signum(z) * 8;
                    } else if (Math.abs(x) > Math.abs(z)) {
                        x = Integer.signum(x) * 57;
                        z += 3;
                    } else {
                        x += 3;
                        z = Integer.signum(z) * 57;
                    }
                    var expected = datum.relative(facing.getClockWise(), x)
                            .relative(facing.getOpposite(), z).above(route.heavy ? 32 : 9);
                    if (expected.equals(pos)) {
                        berth = true;
                        break;
                    }
                }
                if (!berth) continue;
            }
            data.depart(player, space, route, ground);
            return;
        }
        message(player, "panel");
    }

    static void interact(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() == InteractionHand.MAIN_HAND && event.getItemStack().isEmpty()
                && event.getLevel().getBlockState(event.getPos()).is(ElevatorSystems.PANEL.get())
                && !event.getEntity().isSpectator()) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            if (event.getEntity() instanceof ServerPlayer player && player.isAlive() && !player.isPassenger())
                panel(player, event.getPos());
            return;
        }
        if (event.getHand() != InteractionHand.MAIN_HAND || !event.getEntity().isShiftKeyDown()
                || event.getEntity().isSpectator() || (!event.getItemStack().isEmpty() && !event.getItemStack().is(Items.COMPASS))
                || !(MetaMachine.getMachine(event.getLevel(), event.getPos()) instanceof ElevatorTerminalMachine machine)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.isAlive() || player.isPassenger()) return;
        ServerLevel level = player.serverLevel();
        if (machine.layout.ground ? level.dimension() != Level.OVERWORLD : !SpaceRuntime.inSpace(level)) {
            message(player, "dimension");
            return;
        }
        var space = player.server.getLevel(SpaceRuntime.SPACE);
        if (space == null) return;
        var data = get(level);
        var pos = event.getPos().immutable();
        var route = data.routes.stream().filter(r -> pos.equals(machine.layout.ground ? r.ground : r.orbit)).findFirst().orElse(null);
        if (event.getItemStack().is(Items.COMPASS)) {
            if (route == null || !route.owner.equals(player.getUUID())) {
                message(player, "owner");
            } else if (data.occupied(route) != 0) {
                message(player, "busy");
            } else {
                data.routes.remove(route);
                data.relays.remove(route);
                data.groundedCabins.remove(route);
                data.setDirty();
                message(player, "removed");
            }
        } else operate(player, machine, false);
    }

    private int occupied(Route route) {
        int mask = 0;
        for (var trip : passengers.values()) if (trip.route == route) mask |= 1 << trip.lane;
        for (var order : orders.values()) if (order.route == route) mask |= 1 << order.lane;
        for (var cargo : shipments) if (cargo.trip.route == route) mask |= 1 << cargo.trip.lane;
        return mask;
    }

    static void status(ElevatorTerminalMachine terminal, List<Component> text) {
        if (!(terminal.getLevel() instanceof ServerLevel level)) return;
        var data = get(level);
        var r = data.at(terminal);
        if (r == null) {
            text.add(Component.translatable("astra.lift.first"));
            return;
        }
        if (r.ground == null) {
            text.add(Component.translatable("astra.lift.pair"));
            return;
        }
        text.add(Component.translatable("astra.lift.target", (terminal.layout.ground ? r.orbit : r.ground).toShortString()));
        text.add(Component.translatable("astra.lift.lanes", Integer.bitCount(data.occupied(r)),
                data.shipments.stream().filter(s -> s.trip.route == r).count()
                        + data.orders.values().stream().filter(t -> t.route == r).count()));
    }

    private static boolean serves(Route route, StationService station) {
        return station != null && route.ground != null && route.center.equals(station.anchor())
                && station.owns(route.owner);
    }

    public static boolean paired(MinecraftServer server, StationService station) {
        return get(server.overworld()).routes.stream().anyMatch(r -> serves(r, station));
    }

    public static boolean paired(MinecraftServer server, StationService station, BlockPos ground) {
        return get(server.overworld()).routes.stream().anyMatch(r -> serves(r, station) && r.ground.equals(ground));
    }

    public static double progress(MinecraftServer server, StationService station) {
        var space = server.getLevel(SpaceRuntime.SPACE);
        if (space == null || station == null) return 0;
        return get(server.overworld()).routes.stream().filter(r -> r.heavy && r.center.equals(station.anchor())
                        && station.owns(r.owner))
                .mapToDouble(r -> ElevatorConstruction.progress(space, r.orbit)).max().orElse(0);
    }

    public static boolean finished(MinecraftServer server, StationService station) {
        var space = server.getLevel(SpaceRuntime.SPACE);
        return space != null && get(server.overworld()).routes.stream()
                .anyMatch(r -> serves(r, station) && (!r.heavy || ElevatorConstruction.finished(space, r.orbit)));
    }

    private static boolean available(ServerLevel ground, ServerLevel space, Route route) {
        return space != null && terminal(ground, route.ground, true, route.heavy, true) != null
                && terminal(space, route.orbit, false, route.heavy, true) != null
                && (!route.heavy || ElevatorConstruction.finished(space, route.orbit));
    }

    public static int dispatchOrder(MinecraftServer server, StationService station, BlockPos controller, UUID id, boolean up) {
        var ground = server.overworld();
        var data = get(ground);
        var existing = data.orders.get(id);
        var space = server.getLevel(SpaceRuntime.SPACE);
        if (existing != null) {
            if (!serves(existing.route, station) || !existing.route.ground.equals(controller)) return -1;
            if (existing.up == up || ground.getGameTime() < existing.end + DOCK_TICKS) return existing.lane;
            // The empty car has reached the loading side. Its own drive must pay again for the loaded leg.
            if (!available(ground, space, existing.route)) return existing.lane;
            int laneMask = 1 << existing.lane;
            if (existing.route.heavy && drive(ground, controller,
                    data.occupied(existing.route) & ~laneMask, true, laneMask, true) < 0) return existing.lane;
            data.discard(existing);
            data.orders.put(id, new Trip(existing.route, existing.lane, up,
                    ground.getGameTime() + (existing.route.heavy ? 900 : 500)));
            data.setDirty();
            return existing.lane;
        }
        for (var route : data.routes) {
            if (!serves(route, station) || !controller.equals(route.ground)) continue;
            int mask = data.occupied(route);
            int free = ~mask & CARGO_LANES;
            if (free == 0 || !available(ground, space, route)) return -1;
            int grounded = data.groundedCabins.getOrDefault(route, 0);
            int nearby = free & (up ? grounded : ~grounded);
            int lane = route.heavy ? drive(ground, route.ground, mask, true, nearby)
                    : Integer.numberOfTrailingZeros(nearby == 0 ? free : nearby);
            if (lane < 0) return -1;
            boolean fromGround = (grounded & 1 << lane) != 0;
            data.orders.put(id, new Trip(route, lane, fromGround, ground.getGameTime() + (route.heavy ? 900 : 500)));
            data.setDirty();
            return lane;
        }
        return -1;
    }

    public static boolean loadedLeg(MinecraftServer server, UUID id, boolean up) {
        var trip = get(server.overworld()).orders.get(id);
        return trip != null && trip.up == up;
    }

    public static boolean arrived(MinecraftServer server, StationService station, UUID id, int lane, boolean up) {
        var ground = server.overworld();
        var trip = get(ground).orders.get(id);
        return trip != null && trip.lane == lane && trip.up == up && serves(trip.route, station)
                && ground.getGameTime() >= trip.end + DOCK_TICKS && available(ground, server.getLevel(SpaceRuntime.SPACE), trip.route);
    }

    private void recordDock(Trip trip) {
        if ((trip.lane & 1) == 0) return;
        int previous = groundedCabins.getOrDefault(trip.route, 0);
        groundedCabins.put(trip.route, trip.up ? previous & ~(1 << trip.lane) : previous | 1 << trip.lane);
        setDirty();
    }

    public static boolean releaseOrder(MinecraftServer server, UUID id) {
        var data = get(server.overworld());
        var trip = data.orders.get(id);
        if (trip == null) return true;
        if (server.overworld().getGameTime() < trip.end + DOCK_TICKS) return false;
        data.discard(trip);
        data.recordDock(trip);
        data.orders.remove(id);
        data.setDirty();
        return true;
    }

    public static boolean owned(ServerLevel level, BlockPos controller, UUID owner) {
        boolean ground = level.dimension() == Level.OVERWORLD;
        if (!ground && !SpaceRuntime.inSpace(level)) return false;
        for (var route : get(level).routes)
            if (route.ground != null && route.owner.equals(owner)
                    && controller.equals(ground ? route.ground : route.orbit)) return true;
        return false;
    }

    private Route at(ElevatorTerminalMachine terminal) {
        return routes.stream().filter(r -> terminal.getPos().equals(terminal.layout.ground ? r.ground : r.orbit))
                .findFirst().orElse(null);
    }

    static void operate(ServerPlayer player, ElevatorTerminalMachine machine, boolean cargo) {
        var level = player.serverLevel();
        var space = player.server.getLevel(SpaceRuntime.SPACE);
        if (space == null || !player.isAlive() || player.isPassenger() || player.isSpectator() || machine.getLevel() != level
                || !player.blockPosition().closerThan(machine.getPos(), 8)
                || MetaMachine.getMachine(level, machine.getPos()) != machine) return;
        if (machine.layout.ground ? level.dimension() != Level.OVERWORLD : !SpaceRuntime.inSpace(level)) {
            message(player, "dimension");
            return;
        }
        var data = get(level);
        var route = data.at(machine);
        if (!machine.isFormed() || (route != null && route.heavy != machine.layout.heavy)) {
            message(player, "invalid");
        } else if (cargo) {
            if (route == null || route.ground == null || !route.owner.equals(player.getUUID())
                    || !accessible(player, space, route.center)) message(player, "owner");
            else data.dispatch(player, machine, route, space);
        } else if (route == null) {
            if (player.mayBuild()) data.bind(player, space, machine.getPos().immutable(), machine.layout);
        } else if (route.ground == null) {
            message(player, "pair");
        } else if (!data.passengers.containsKey(player.getUUID())) {
            data.depart(player, space, route, machine.layout.ground);
        }
    }

    private void dispatch(ServerPlayer player, ElevatorTerminalMachine source, Route route, ServerLevel space) {
        if (route.heavy && !ElevatorConstruction.finished(space, route.orbit)) {
            message(player, "incomplete");
            return;
        }
        boolean up = source.layout.ground;
        var ground = player.server.overworld();
        var target = terminal(up ? space : ground, up ? route.orbit : route.ground, !up, route.heavy, true);
        if (target == null) {
            message(player, "invalid");
            return;
        }
        int used = occupied(route);
        if ((used & 0xAA) == 0xAA) {
            message(player, "busy");
            return;
        }
        for (var part : source.getParts()) {
            if (!FreightCargo.port(part, IO.IN) || !(part instanceof MetaMachine port) || !FreightCargo.waiting(port)) continue;
            if (target.getParts().stream().noneMatch(p -> p.getClass() == port.getClass() && FreightCargo.port(p, IO.OUT))) continue;
            int lane = route.heavy ? drive(ground, route.ground, used, true) : Integer.numberOfTrailingZeros(~used & 0xAA);
            if (lane < 0) {
                message(player, "power");
                return;
            }
            var cargo = new FreightCargo(lane);
            cargo.load(port);
            if (cargo.empty()) break;
            int duration = route.heavy ? 900 : 500;
            shipments.add(new Shipment(new Trip(route, lane, up, ground.getGameTime() + duration), cargo));
            setDirty();
            message(player, "dispatch", lane + 1, duration / 20);
            return;
        }
        message(player, "empty");
    }

    private void deliver(ServerLevel ground, ServerLevel space) {
        if (space == null || ground.getGameTime() % 20 != 0) return;
        for (var it = shipments.iterator(); it.hasNext();) {
            var shipment = it.next();
            var trip = shipment.trip;
            if (ground.getGameTime() < trip.end) continue;
            var level = trip.up ? space : ground;
            var pos = trip.up ? trip.route.orbit : trip.route.ground;
            // A blocked hatch must not permanently force-load its surrounding chunks.
            if (!level.hasChunkAt(pos) && ground.getGameTime() - trip.end > 100) continue;
            var target = terminal(level, pos, !trip.up, trip.route.heavy, !level.hasChunkAt(pos));
            if (target == null) continue;
            for (var part : target.getParts()) {
                if (FreightCargo.port(part, IO.OUT) && part instanceof MetaMachine port && shipment.cargo.deliver(port))
                    setDirty();
                if (shipment.cargo.empty()) {
                    recordDock(trip);
                    it.remove();
                    setDirty();
                    break;
                }
            }
        }
    }

    private void bind(ServerPlayer player, ServerLevel space, BlockPos pos, ElevatorTerminalLayout layout) {
        var center = StationSystems.ownedStation(player, space);
        if (center == null || !accessible(player, space, center)) {
            message(player, "owner");
            return;
        }
        if (layout.heavy && MetaMachine.getMachine(player.serverLevel(), pos) instanceof ElevatorTerminalMachine terminal
                && terminal.getFrontFacing() != Direction.NORTH) {
            message(player, "north");
            return;
        }
        var existing = routes.stream().filter(r -> r.owner.equals(player.getUUID()) && r.heavy == layout.heavy).findFirst().orElse(null);
        if (!layout.ground) {
            if (MetaMachine.getMachine(space, pos) instanceof ElevatorTerminalMachine terminal
                    && terminal.getFrontFacing() != Direction.NORTH) {
                message(player, "north");
                return;
            }
            if (!pos.closerThan(center, 192)) {
                message(player, "distance");
                return;
            }
            if (existing != null) {
                if (occupied(existing) != 0 || terminal(space, existing.orbit, false, existing.heavy, true) != null) {
                    message(player, "bound");
                    return;
                }
                routes.remove(existing);
                relays.remove(existing);
                groundedCabins.remove(existing);
            }
            routes.add(new Route(player.getUUID(), center, pos, null, layout.heavy));
            message(player, "pair");
        } else {
            if (routes.stream().anyMatch(r -> r.ground != null && r.ground.closerThan(pos, 1024))) {
                message(player, "spacing");
                return;
            }
            if (existing == null || !existing.center.equals(center) || existing.ground != null
                    || terminal(space, existing.orbit, false, layout.heavy, true) == null) {
                message(player, "first");
                return;
            }
            routes.remove(existing);
            routes.add(new Route(existing.owner, center, existing.orbit, pos, layout.heavy));
            message(player, "paired");
        }
        setDirty();
    }

    private static boolean accessible(ServerPlayer player, ServerLevel space, BlockPos center) {
        Vec3 arrival = StationSystems.arrival(player, space);
        return arrival != null && center.closerThan(BlockPos.containing(arrival), 12);
    }

    static void keep(ServerLevel level, BlockPos pos, int radius) {
        level.getChunkSource().addRegionTicket(TICKET, new ChunkPos(pos), radius, pos);
    }

    static ElevatorTerminalMachine terminal(ServerLevel level, BlockPos pos, boolean ground, boolean heavy, boolean load) {
        if (pos == null || !level.getWorldBorder().isWithinBounds(pos)) return null;
        if (load) {
            keep(level, pos, heavy ? 2 : 3);
            level.getChunkAt(pos);
        }
        if ((!load && !level.hasChunkAt(pos)) || !(MetaMachine.getMachine(level, pos) instanceof ElevatorTerminalMachine machine)
                || machine.layout.ground != ground || machine.layout.heavy != heavy) return null;
        if (load && !machine.isFormed() && machine.checkPatternWithLock()) machine.onStructureFormed();
        return machine.isFormed() ? machine : null;
    }

    static boolean connected(ServerLevel level, BlockPos pos, boolean heavy) {
        if (!SpaceRuntime.inSpace(level)) return false;
        for (var r : get(level).routes) {
            if (r.heavy == heavy && r.ground != null && (!heavy || ElevatorConstruction.finished(level, r.orbit))
                    && pos.closerThan(r.orbit, heavy ? 192 : 64)
                    && terminal(level, r.orbit, false, heavy, false) != null) return true;
        }
        return false;
    }

    private void depart(ServerPlayer player, ServerLevel space, Route route, boolean up) {
        if (route.heavy && !ElevatorConstruction.finished(space, route.orbit)) {
            message(player, "incomplete");
            return;
        }
        var ground = player.server.overworld();
        if (!accessible(player, space, route.center)) {
            message(player, "access");
            return;
        }
        if (terminal(ground, route.ground, true, route.heavy, true) == null
                || terminal(space, route.orbit, false, route.heavy, true) == null) {
            message(player, "invalid");
            return;
        }
        int occupied = occupied(route);
        if (occupied == 255) {
            message(player, "busy");
            return;
        }
        int lane = route.heavy ? drive(ground, route.ground, occupied, false) : Integer.numberOfTrailingZeros(~occupied);
        if (lane < 0) {
            message(player, "power");
            return;
        }
        int duration = route.heavy ? 900 : 500;
        var trip = new Trip(route, lane, up, ground.getGameTime() + duration);
        remember(player);
        if (!advance(trip, ground, space, player)) {
            discard(trip);
            recover(player);
            return;
        }
        passengers.put(player.getUUID(), trip);
        message(player, "travel", lane + 1, duration / 20);
    }

    private static int drive(ServerLevel ground, BlockPos controller, int occupied, boolean freight) {
        return drive(ground, controller, occupied, freight, 0);
    }

    private static int drive(ServerLevel ground, BlockPos controller, int occupied, boolean freight, int preferred) {
        return drive(ground, controller, occupied, freight, preferred, false);
    }

    private static int drive(ServerLevel ground, BlockPos controller, int occupied, boolean freight, int preferred, boolean requirePreferred) {
        var datum = ElevatorTerminalLayout.heavyGroundDatum(controller);
        int best = 0;
        var wells = new BlockPos[4];
        for (int i = 0; i < 4; i++) {
            wells[i] = datum.offset(i == 1 || i == 2 ? -58 : 58, 8, i < 2 ? 58 : -58);
            keep(ground, wells[i], 2);
            ground.getChunkAt(HeavyElevatorModules.driveController(wells[i]));
            best = Math.max(best, HeavyElevatorModules.prepareDrive(ground, wells[i]));
        }
        if (Integer.bitCount(occupied) >= best * 2) return -1;
        for (int pass = preferred == 0 ? 1 : 0; pass < (requirePreferred ? 1 : 2); pass++) {
            for (int i = 0; i < 4; i++) {
                int lane = 2 * i;
                if (freight || (occupied & 1 << lane) != 0) lane++;
                if (((preferred & 1 << lane) != 0) != (pass == 0)) continue;
                if ((occupied & 1 << lane) == 0 && HeavyElevatorModules.drawDriveEnergy(ground, wells[i], 16_777_216L)) return lane;
            }
        }
        return -1;
    }

    private static final String RECOVERY = "ImmersiveAstraElevatorOrigin";
    private final Map<Trip, ElevatorCabinEntity> vehicles = new HashMap<>();

    private static double distance(Trip trip, long now) {
        double t = Math.clamp(1.0 - (trip.end - now) / (trip.route.heavy ? 900.0 : 500.0), 0.0, 1.0);
        double progress = t * t * (3 - 2 * t);
        return ElevatorCabinEntity.LENGTH * (trip.up ? progress : 1.0 - progress);
    }

    private void discard(Trip trip) {
        var cabin = vehicles.remove(trip);
        if (cabin != null) {
            cabin.ejectPassengers();
            cabin.discard();
        }
    }

    private boolean advance(Trip trip, ServerLevel ground, ServerLevel space, ServerPlayer passenger) {
        double distance = distance(trip, ground.getGameTime());
        var level = distance < ElevatorCabinEntity.CROSSING ? ground : space;
        var cabin = vehicles.get(trip);
        if (cabin == null || cabin.isRemoved() || cabin.level() != level) {
            var route = trip.route;
            // Unattended cargo keeps its manifest even if no one is watching the flight.
            if (passenger == null && !level.hasChunkAt(level == ground ? route.ground : route.orbit)) return false;
            if (passenger != null && !accessible(passenger, space, route.center)) return false;
            var base = terminal(ground, route.ground, true, route.heavy, passenger != null);
            var orbit = terminal(space, route.orbit, false, route.heavy, passenger != null);
            if (base == null || orbit == null) return false;
            var facing = base.getFrontFacing();
            var datum = base.layout.groundDatum(route.ground, facing);
            var station = orbit.layout.groundDatum(route.orbit, orbit.getFrontFacing());
            if (route.heavy) station = route.orbit.offset(0, -26, 83);
            var next = new ElevatorCabinEntity(ElevatorSystems.CABIN.get(), level);
            next.configure(trip.lane, route.heavy, passenger == null, facing.get2DDataValue(), datum, station);
            next.advance(distance, true);
            var pos = next.blockPosition();
            if (!level.getWorldBorder().isWithinBounds(pos) || next.getY() < level.getMinBuildHeight() - 32) return false;
            if (passenger == null && !level.hasChunkAt(pos)) return false;
            if (passenger != null) {
                keep(level, pos, 2);
                level.getChunkAt(pos);
            }
            if (!level.addFreshEntity(next)) return false;
            discard(trip);
            vehicles.put(trip, next);
            if (passenger != null) {
                Vec3 seat = next.position().add(next.riderOffset(next.getYRot()));
                passenger.teleportTo(level, seat.x, seat.y, seat.z, passenger.getYRot(), passenger.getXRot());
                if (passenger.serverLevel() != level || !passenger.startRiding(next, true)) return false;
            }
        } else cabin.advance(distance, true);
        return true;
    }

    private static void remember(ServerPlayer player) {
        var origin = new CompoundTag();
        origin.putBoolean("Orbit", SpaceRuntime.inSpace(player.level()));
        origin.putDouble("X", player.getX());
        origin.putDouble("Y", player.getY());
        origin.putDouble("Z", player.getZ());
        player.getPersistentData().put(RECOVERY, origin);
    }

    static void login(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.getPersistentData().contains(RECOVERY)) {
            var data = get(player.serverLevel());
            var trip = data.passengers.remove(player.getUUID());
            if (trip != null) data.discard(trip);
            recover(player);
        }
    }

    private static void recover(ServerPlayer player) {
        var origin = player.getPersistentData().getCompound(RECOVERY);
        player.getPersistentData().remove(RECOVERY);
        if (!player.isAlive() || origin.isEmpty()) return;
        var level = origin.getBoolean("Orbit") ? player.server.getLevel(SpaceRuntime.SPACE) : player.server.overworld();
        var point = new Vec3(origin.getDouble("X"), origin.getDouble("Y"), origin.getDouble("Z"));
        if (level != null) {
            if (SpaceRuntime.inSpace(level)) {
                var station = StationSystems.arrival(player, level);
                if (station != null) point = station;
            }
            level.getChunkAt(BlockPos.containing(point));
        }
        if (level == null || !level.getWorldBorder().isWithinBounds(BlockPos.containing(point))
                || !level.noCollision(player, player.getBoundingBox().move(point.subtract(player.position())))) {
            level = player.server.overworld();
            point = Vec3.atBottomCenterOf(level.getSharedSpawnPos());
        }
        player.teleportTo(level, point.x, point.y, point.z, player.getYRot(), player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        message(player, "cancelled");
    }

    static void tick(ServerTickEvent.Post event) {
        var ground = event.getServer().overworld();
        var data = get(ground);
        ElevatorConstruction.tick(ground);
        ElevatorConstruction.tick(event.getServer().getLevel(SpaceRuntime.SPACE));
        var space = event.getServer().getLevel(SpaceRuntime.SPACE);
        data.relays.forEach((route, relay) -> relay.tick(route, ground, space));
        if (space != null) for (var trip : data.orders.values()) {
            if (ground.getGameTime() >= trip.end) data.discard(trip);
            else if (data.vehicles.containsKey(trip) || ground.getGameTime() % 20 == 0)
                data.advance(trip, ground, space, null);
        }
        if (data.passengers.isEmpty() && data.shipments.isEmpty()) return;
        if (space != null && !data.shipments.isEmpty()) {
            for (var shipment : data.shipments) {
                var trip = shipment.trip;
                if (ground.getGameTime() >= trip.end) data.discard(trip);
                else if (data.vehicles.containsKey(trip) || ground.getGameTime() % 20 == 0)
                    data.advance(trip, ground, space, null);
            }
            data.deliver(ground, space);
        }
        if (data.passengers.isEmpty()) return;
        for (var it = data.passengers.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            var player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            var trip = entry.getValue();
            var r = trip.route;
            long left = trip.end - ground.getGameTime();
            var cabin = data.vehicles.get(trip);
            if (space == null || player == null || !player.isAlive() || player.isSpectator()
                    || cabin == null || cabin.isRemoved() || player.getVehicle() != cabin
                    || !data.advance(trip, ground, space, player)) {
                data.discard(trip);
                if (player != null) recover(player);
                it.remove();
                continue;
            }
            if (left > 0) {
                if (left % 20 == 0) {
                    keep(trip.up ? space : ground, trip.up ? r.orbit : r.ground, r.heavy ? 2 : 3);
                    message(player, "travel", trip.lane + 1, left / 20);
                }
                continue;
            }
            it.remove();
            data.discard(trip);
            var groundTerminal = terminal(ground, r.ground, true, r.heavy, true);
            var arrival = StationSystems.arrival(player, space);
            if (groundTerminal == null || terminal(space, r.orbit, false, r.heavy, true) == null
                    || arrival == null || !r.center.closerThan(BlockPos.containing(arrival), 12)) {
                recover(player);
                continue;
            }
            var point = trip.up ? arrival : landing(player, ground, groundTerminal);
            if (point == null) {
                recover(player);
                continue;
            }
            data.recordDock(trip);
            player.getPersistentData().remove(RECOVERY);
            player.teleportTo(trip.up ? space : ground, point.x, point.y, point.z, player.getYRot(), player.getXRot());
            player.setDeltaMovement(Vec3.ZERO);
            player.fallDistance = 0;
            message(player, "arrived");
        }
    }

    private static Vec3 landing(ServerPlayer player, ServerLevel level, ElevatorTerminalMachine machine) {
        for (var direction : List.of(machine.getFrontFacing().getOpposite(), machine.getFrontFacing())) {
            for (int n = 1; n <= 3; n++) {
                var feet = machine.getPos().relative(direction, n);
                if (!level.getWorldBorder().isWithinBounds(feet)
                        || !level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)) continue;
                Vec3 p = Vec3.atBottomCenterOf(feet);
                var box = new AABB(p.x - .31, p.y, p.z - .31, p.x + .31, p.y + 1.85, p.z + .31);
                if (level.noCollision(player, box) && !level.containsAnyLiquid(box)) return p;
            }
        }
        return null;
    }

    private static void message(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("astra.lift." + key, args), true);
    }
}
