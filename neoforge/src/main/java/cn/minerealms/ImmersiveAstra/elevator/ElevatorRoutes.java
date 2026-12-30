package cn.minerealms.ImmersiveAstra.elevator;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import cn.minerealms.ImmersiveAstra.core.station.StationRegions;
import com.gregtechceu.gtceu.data.block.GTBlocks;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.commands.arguments.UuidArgument;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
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
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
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
    record Route(UUID owner, BlockPos center, BlockPos orbit, BlockPos ground, boolean heavy,
                 UUID id, UUID service, BlockPos site) {
        Route(UUID owner, BlockPos center, BlockPos orbit, BlockPos ground, boolean heavy) {
            this(owner, center, orbit, ground, heavy, UUID.nameUUIDFromBytes(
                    (owner + "/" + orbit.asLong()).getBytes(java.nio.charset.StandardCharsets.UTF_8)), null, null);
        }
        boolean independent() { return site != null; }
    }

    public record Site(UUID id, BlockPos anchor, UUID owner) {
        public StationRegions.Area area() { return new StationRegions.Area(anchor.getX(),anchor.getZ()); }
    }
    private final Map<Integer,Route> sites = new HashMap<>();
    private final Map<UUID,java.util.Set<UUID>> guests = new HashMap<>();

    private static int slot(BlockPos site) {
        return StationRegions.allocationSlotAt(site.getX(),site.getZ());
    }

    private void add(Route route) {
        routes.add(route);
        if (route.independent()) sites.put(slot(route.site), route);
    }

    private void remove(Route route) {
        routes.remove(route);
        if (route.independent()) sites.remove(slot(route.site),route);
        relays.remove(route);
        groundedCabins.remove(route);
        guests.remove(route.id);
        commissioned.remove(route.id);
        passengerGrounded.remove(route.id);
        automaticLanes.remove(route.id);
    }

    public static Site siteAt(ServerLevel level, double x, double z) {
        if (!SpaceRuntime.inSpace(level)) return null;
        var route = get(level).sites.get(StationRegions.allocationSlotAt(x,z));
        if (route == null) return null;
        var site = new Site(route.id,route.site,route.owner);
        return site.area().contains(x,z) ? site : null;
    }

    public static boolean orbitalSiteAt(ServerLevel level, double x, double z) {
        if (!SpaceRuntime.inSpace(level)) return false;
        for (var route : get(level).routes) {
            var anchor = route.independent() ? route.site : route.center;
            if (new StationRegions.Area(anchor.getX(), anchor.getZ()).contains(x, z)) return true;
        }
        return false;
    }

    public static boolean guestControl(ServerPlayer player, BlockPos pos) {
        var state = player.level().getBlockState(pos);
        return state.is(ElevatorSystems.PANEL.get()) || state.is(Blocks.IRON_DOOR)
                || state.is(Blocks.STONE_BUTTON) || isWaitingHatch(player.serverLevel(), pos)
                || MetaMachine.getMachine(player.level(),pos) instanceof ElevatorTerminalMachine;
    }

    public static boolean canVisit(ServerLevel level, Site site, UUID actor) {
        return site.owner.equals(actor) || get(level).guests.getOrDefault(site.id,java.util.Set.of()).contains(actor);
    }

    public static boolean hasClearance(ServerLevel space, BlockPos center) {
        var candidate = new StationRegions.Area(center.getX(),center.getZ());
        for (var route : get(space).routes) {
            BlockPos other = route.independent() ? route.site : route.orbit;
            if (!candidate.hasClearance(new StationRegions.Area(other.getX(),other.getZ()))) return false;
        }
        return true;
    }
    private record Trip(Route route, int lane, boolean up, long end) {}
    private record Shipment(Trip trip, FreightCargo cargo, BlockPos source, boolean destinationUp, boolean returning) {}
    // FreightData owns the manifest. This index owns only the cabin, keyed by the same dispatch ID.
    private final Map<UUID, Trip> orders = new HashMap<>();
    // Odd-numbered freight cabins start in orbit, as on the Forge lifts.
    private final Map<Route, Integer> groundedCabins = new HashMap<>();
    private static final int CARGO_LANES = 0xAA;
    private static final int PASSENGER_LANES = 0x55;
    private static final int DOCK_TICKS = 60;
    private final List<Shipment> shipments = new ArrayList<>();
    final List<Route> routes = new ArrayList<>();
    private static final int BOARDING_TICKS = 60;
    private static final int RESERVATION_TICKS = 1400;
    private record Lane(UUID route, int index) {}
    private static final class Seat {
        final String name;
        final int index;
        final long expires;
        boolean requested, aboard;

        Seat(String name,int index,long expires) {
            this.name = name;
            this.index = index;
            this.expires = expires;
        }
    }

    private static final class PassengerRun {
        final Route route;
        final int lane;
        final boolean up;
        final Map<UUID,Seat> seats = new java.util.LinkedHashMap<>();
        ElevatorCabinEntity cabin;
        long departAt = -1, endsAt = -1;
        int duration, tier;
        boolean positioning;

        PassengerRun(Route route,int lane,boolean up) {
            this.route = route;
            this.lane = lane;
            this.up = up;
        }

        boolean flying() { return endsAt >= 0; }
        boolean travelUp() { return up != positioning; }
        int capacity() { return route.heavy ? 4 : 2; }
        int boarded() { return cabin == null ? 0 : cabin.getPassengers().size(); }
        int countdown(long now) { return departAt < 0 || flying() ? 0 : (int)Math.max(0,departAt-now); }
        Trip leg() { return new Trip(route,lane,travelUp(),endsAt); }
    }

    private final Map<Lane,PassengerRun> passengerRuns = new java.util.LinkedHashMap<>();
    private final Map<UUID,PassengerRun> passengers = new HashMap<>();
    private final Map<UUID,Integer> passengerGrounded = new HashMap<>();
    private final Map<UUID,Integer> automaticLanes = new HashMap<>();
    private final java.util.Set<UUID> commissioned = new java.util.HashSet<>();

    public record PassengerTrip(UUID route, int lane, boolean heavy, boolean up, UUID cabin, double distance,
                                int seat, int occupants, String phase) {}
    public record JourneyView(int lane, boolean up, int remaining, int duration, int countdown, int seats,
                              int occupied, int reserved, boolean automatic, int tier, long energy, String names) {}

    /** The snapshot exists only while the player is actually mounted in the registered cabin. */
    public static PassengerTrip passengerTrip(ServerPlayer player) {
        var data = get(player.serverLevel());
        var run = data.passengers.get(player.getUUID());
        if (run == null || !(player.getVehicle() instanceof ElevatorCabinEntity cabin) || run.cabin != cabin) return null;
        return new PassengerTrip(run.route.id,run.lane,run.route.heavy,run.up,cabin.getUUID(),cabin.distanceUp(cabin.getY()),
                cabin.seatIndex(player.getUUID()),run.boarded(),run.flying() ? "running" : "boarding");
    }

    /** Let the route recover its mounted passenger before the station guard attempts its own move. */
    public static boolean controlsPassenger(ServerPlayer player) {
        return player.getVehicle() instanceof ElevatorCabinEntity && passengerTrip(player) != null;
    }

    private final Map<Route, ElevatorRelay> relays = new HashMap<>();
    ElevatorRelay relay(Route route) {
        return relays.computeIfAbsent(route, ignored -> new ElevatorRelay());
    }

    public static boolean hasStoredRoutes(ServerLevel level) { return !get(level).sites.isEmpty(); }

    static ElevatorRoutes get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(
                new Factory<>(ElevatorRoutes::new, ElevatorRoutes::load), "immersiveastra_elevators");
    }

    private static ElevatorRoutes load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new ElevatorRoutes();
        for (Tag value : tag.getList("Routes", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) value;
            if (!row.hasUUID("Owner") || !row.contains("Center", Tag.TAG_LONG) || !row.contains("Orbit", Tag.TAG_LONG)) continue;
            BlockPos orbit = BlockPos.of(row.getLong("Orbit"));
            var legacy = new Route(row.getUUID("Owner"), BlockPos.of(row.getLong("Center")), orbit,
                    row.contains("Ground", Tag.TAG_LONG) ? BlockPos.of(row.getLong("Ground")) : null,
                    row.getBoolean("Heavy"));
            var route = row.contains("Site",Tag.TAG_LONG) && row.hasUUID("Id")
                    ? new Route(legacy.owner,legacy.center,legacy.orbit,legacy.ground,legacy.heavy,
                            row.getUUID("Id"),row.hasUUID("Service") ? row.getUUID("Service") : null,
                            BlockPos.of(row.getLong("Site")))
                    : legacy;
            data.add(route);
            if (row.getBoolean("PassengerService")) data.commissioned.add(route.id);
            if (row.contains("PassengerGrounded",Tag.TAG_INT)) data.passengerGrounded.put(route.id,row.getInt("PassengerGrounded") & PASSENGER_LANES);
            if (row.contains("AutomaticPassengerLanes",Tag.TAG_INT)) data.automaticLanes.put(route.id,row.getInt("AutomaticPassengerLanes") & PASSENGER_LANES);
            for (Tag valueGuest : row.getList("Guests", Tag.TAG_COMPOUND)) {
                var guest = (CompoundTag)valueGuest;
                if (guest.hasUUID("Player")) data.guests.computeIfAbsent(route.id,
                        ignored -> new java.util.HashSet<>()).add(guest.getUUID("Player"));
            }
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
                if (!cargo.empty()) {
                    boolean up = payload.getBoolean("Up");
                    var source = payload.contains("Source", Tag.TAG_LONG) ? BlockPos.of(payload.getLong("Source")) : null;
                    data.shipments.add(new Shipment(new Trip(route, lane, up, payload.getLong("End")), cargo, source,
                            source == null ? up : payload.getBoolean("DestinationUp"), payload.getBoolean("Returning")));
                }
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
            if (commissioned.contains(route.id)) row.putBoolean("PassengerService", true);
            row.putInt("PassengerGrounded",passengerGrounded.getOrDefault(route.id,PASSENGER_LANES));
            row.putInt("AutomaticPassengerLanes",automaticLanes.getOrDefault(route.id,0));
            row.putUUID("Id", route.id);
            if (route.independent()) row.putLong("Site", route.site.asLong());
            if (route.service != null) row.putUUID("Service", route.service);
            var guestRows = new ListTag();
            for (var player : guests.getOrDefault(route.id,java.util.Set.of())) {
                var guest = new CompoundTag();
                guest.putUUID("Player", player);
                guestRows.add(guest);
            }
            row.put("Guests",guestRows);
            row.putInt("GroundedCabins", groundedCabins.getOrDefault(route, 0));
            var manifests = new ListTag();
            for (var shipment : shipments) {
                if (shipment.trip.route != route) continue;
                var payload = shipment.cargo.save(registries);
                payload.putLong("End", shipment.trip.end);
                payload.putBoolean("Up", shipment.trip.up);
                if (shipment.source != null) payload.putLong("Source", shipment.source.asLong());
                payload.putBoolean("DestinationUp", shipment.destinationUp);
                payload.putBoolean("Returning", shipment.returning);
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

    static void commands(RegisterCommandsEvent event) {
        var root = Commands.literal("elevator").executes(context -> {
            var player = context.getSource().getPlayerOrException();
            var data = get(player.serverLevel());
            int visible = 0;
            for (var route : data.routes) {
                if (!route.owner.equals(player.getUUID())
                        && !data.guests.getOrDefault(route.id,java.util.Set.of()).contains(player.getUUID())) continue;
                message(player,route.independent() ? "independent_status" : "legacy_site",route.id.toString());
                visible++;
            }
            return visible;
        });
        var id = Commands.argument("id",UuidArgument.uuid()).suggests((context,builder) -> {
            var player = context.getSource().getPlayer();
            if (player != null) for (var route : get(player.serverLevel()).routes) {
                if (route.independent() && route.owner.equals(player.getUUID()) && route.id.toString().startsWith(builder.getRemainingLowerCase())) builder.suggest(route.id.toString());
            }
            return builder.buildFuture();
        });
        for (String action : List.of("grant","revoke")) {
            id.then(Commands.literal(action).then(Commands.argument("player",GameProfileArgument.gameProfile())
                    .executes(context -> {
                        var owner = context.getSource().getPlayerOrException();
                        var data = get(owner.serverLevel());
                        UUID line = UuidArgument.getUuid(context,"id");
                        var route = data.routes.stream().filter(r -> r.independent() && r.id.equals(line)
                                && r.owner.equals(owner.getUUID())).findFirst().orElse(null);
                        var profiles = GameProfileArgument.getGameProfiles(context,"player");
                        if (route == null || profiles.size() != 1) {
                            message(owner,"owner");
                            return 0;
                        }
                        UUID guest = profiles.iterator().next().getId();
                        if (guest == null || guest.equals(owner.getUUID())) return 0;
                        var allowed = data.guests.computeIfAbsent(route.id,ignored -> new java.util.HashSet<>());
                        boolean changed = action.equals("grant") ? allowed.add(guest) : allowed.remove(guest);
                        if (!changed) return 0;
                        data.setDirty();
                        message(owner,"guests_updated",profiles.iterator().next().getName(),route.id.toString());
                        return 1;
                    })));
        }
        IaCommands.mount(event.getDispatcher(), root.then(id));
    }

    private static void panel(ServerPlayer player, BlockPos pos) {
        var level = player.serverLevel();
        boolean ground = level.dimension() == Level.OVERWORLD;
        if (!ground && !SpaceRuntime.inSpace(level)) return;
        var data = get(level);
        var space = player.server.getLevel(SpaceRuntime.host());
        if (space == null) return;
        for (var route : data.routes) {
            if (route.ground == null) continue;
            var controller = ground ? route.ground : route.orbit;
            if (!ground && route.independent() && pos.equals(returnPanel(route.site))) {
                if (!data.commissioned.contains(route.id) && !data.operational(player.server.overworld(),space,route)) {
                    if (!route.owner.equals(player.getUUID())) message(player,"access");
                    else data.returnFromConstruction(player,route);
                } else data.depart(player,space,route,false);
                return;
            }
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
                && event.getEntity() instanceof ServerPlayer user && user.isAlive() && !user.isSpectator()
                && isWaitingHatch(user.serverLevel(), event.getPos())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            toggleWaitingHatch(user, event.getPos());
            return;
        }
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
        var space = player.server.getLevel(SpaceRuntime.host());
        if (space == null) return;
        var data = get(level);
        var pos = event.getPos().immutable();
        var route = data.routes.stream().filter(r -> pos.equals(machine.layout.ground ? r.ground : r.orbit)).findFirst().orElse(null);
        if (event.getItemStack().is(Items.COMPASS)) {
            if (route == null && machine.layout.ground && machine.isFormed() && player.mayBuild()
                    && terminalOwnedBy(machine, player.getUUID())) {
                if (machine.layout.heavy && machine.getFrontFacing() != Direction.NORTH) {
                    message(player, "north");
                    return;
                }
                data.allocateIndependent(player, space, pos, machine.layout);
            } else if (route != null && route.independent() && route.owner.equals(player.getUUID())) {
                data.constructionAccess(player, space, route, machine);
            } else if (route == null || !route.owner.equals(player.getUUID())) {
                message(player, "owner");
            } else if (data.occupied(route) != 0) {
                message(player, "busy");
            } else {
                data.remove(route);
                data.setDirty();
                message(player, "removed");
            }
        } else operate(player, machine, false);
    }

    private int occupied(Route route) {
        int mask = 0;
        for (var run : passengerRuns.values()) if (run.route == route) mask |= 1 << run.lane;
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
        text.add(Component.translatable(r.independent() ? "astra.lift.independent_status" : "astra.lift.legacy_site", r.id.toString()));
        text.add(Component.translatable("astra.lift.target", (terminal.layout.ground ? r.orbit : r.ground).toShortString()));
        text.add(Component.translatable("astra.lift.lanes", Integer.bitCount(data.occupied(r)),
                data.shipments.stream().filter(s -> s.trip.route == r).count()
                        + data.orders.values().stream().filter(t -> t.route == r).count()));
    }

    private static boolean serves(Route route, StationService station) {
        return station != null && route.ground != null && (route.independent() ? station.id.equals(route.service) && station.owns(route.owner)
                : route.center.equals(station.anchor()) && station.owns(route.owner));
    }

    // Both half-paired and complete terminals keep a physical reference to the original center.
    public static boolean bound(MinecraftServer server, StationService station) {
        return get(server.overworld()).routes.stream().anyMatch(r -> !r.independent() && r.center.equals(station.anchor()));
    }

    public static boolean paired(MinecraftServer server, StationService station) {
        return get(server.overworld()).routes.stream().anyMatch(r -> serves(r, station));
    }

    public static boolean paired(MinecraftServer server, StationService station, BlockPos ground) {
        return get(server.overworld()).routes.stream().anyMatch(r -> serves(r, station) && r.ground.equals(ground));
    }

    public static double progress(MinecraftServer server, StationService station) {
        var space = server.getLevel(SpaceRuntime.host());
        if (space == null || station == null) return 0;
        return get(server.overworld()).routes.stream().filter(r -> r.heavy && serves(r, station))
                .mapToDouble(r -> ElevatorConstruction.progress(space, r.orbit)).max().orElse(0);
    }

    public static boolean finished(MinecraftServer server, StationService station) {
        var space = server.getLevel(SpaceRuntime.host());
        return space != null && get(server.overworld()).routes.stream()
                .anyMatch(r -> serves(r, station) && (!r.heavy || ElevatorConstruction.finished(space, r.orbit)));
    }

    public record FreightSite(UUID id, UUID owner, BlockPos ground, BlockPos orbit, BlockPos anchor, UUID service, boolean heavy,
                              boolean independent) {
        public String label() { return (heavy ? "X-60 UHV" : "X-60 UV") + " [" + id.toString().substring(0, 8) + "]"; }
        boolean accepts(BlockPos pos) {
            return (heavy ? anchor : orbit).closerThan(pos, heavy ? 192 : 64)
                    && (!independent || new StationRegions.Area(anchor.getX(), anchor.getZ()).contains(pos.getX(), pos.getZ()));
        }
    }

    public static FreightSite freightSite(MinecraftServer server, BlockPos ground) {
        return get(server.overworld()).routes.stream().filter(route -> ground != null && ground.equals(route.ground))
                .findFirst().map(ElevatorRoutes::freightSite).orElse(null);
    }

    public static FreightSite independentFreightSite(ServerLevel space, BlockPos pos) {
        if (!SpaceRuntime.inSpace(space)) return null;
        var route = get(space).sites.get(StationRegions.allocationSlotAt(pos.getX(), pos.getZ()));
        if (route == null || route.ground == null) return null;
        var site = freightSite(route);
        return site.accepts(pos) ? site : null;
    }

    public static FreightSite independentFreightSite(MinecraftServer server, UUID id) {
        return get(server.overworld()).routes.stream()
                .filter(route -> route.independent() && route.ground != null && route.id.equals(id))
                .findFirst().map(ElevatorRoutes::freightSite).orElse(null);
    }

    /** A short-haul vessel takes its round-trip charge from the orbital terminal input hatches. */
    public static boolean shuttleSupply(ServerLevel space, FreightSite site, long departure, boolean commit) {
        if (space == null || !site.independent || !space.hasChunkAt(site.orbit)) return false;
        var terminal = terminal(space, site.orbit, false, site.heavy, false);
        if (!terminalOwnedBy(terminal, site.owner) || site.heavy && !ElevatorConstruction.finished(space, site.orbit)) return false;
        var inputs = terminal.getParts().stream()
                .filter(part -> part.getClass() == com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine.class)
                .map(com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine.class::cast)
                .filter(hatch -> hatch.isWorkingEnabled() && hatch.getControllers().size() == 1 && hatch.getControllers().contains(terminal))
                .map(hatch -> hatch.energyContainer).filter(in -> in.getInputVoltage() > 0).toList();
        long required = departure + 16_000;
        for (var in : inputs) required -= Math.min(Math.max(0, required), in.getEnergyStored());
        if (required != 0) return false;
        if (!commit) return true;
        for (var in : inputs) {
            if (departure == 0) break;
            departure -= in.removeEnergy(Math.min(departure, in.getEnergyStored()));
        }
        return departure == 0;
    }

    public static java.util.List<FreightSite> freightSites(MinecraftServer server, java.util.function.Predicate<UUID> permitted) {
        return get(server.overworld()).routes.stream().filter(route -> route.ground != null && permitted.test(route.owner))
                .map(ElevatorRoutes::freightSite).toList();
    }

    public static double freightProgress(MinecraftServer server, FreightSite site) {
        var space = server.getLevel(SpaceRuntime.host());
        return space == null ? 0 : site.heavy ? ElevatorConstruction.progress(space, site.orbit)
                : freightSnapshot(server, site) ? 1 : 0;
    }

    private static FreightSite freightSite(Route route) {
        return new FreightSite(route.id, route.owner, route.ground, route.orbit, route.site == null ? route.center : route.site,
                route.service, route.heavy, route.independent());
    }

    public static boolean freightEndpoint(MinecraftServer server, FreightSite site, BlockPos pos) {
        if (site == null || !site.accepts(pos)) return false;
        if (site.independent) return true;
        var space = server.getLevel(SpaceRuntime.host());
        var station = space == null ? null : StationSystems.byAnchor(space, site.anchor);
        return station != null && station.canAccessCargo(site.owner) && station.orbiting("earth");
    }

    public static boolean freightSnapshot(MinecraftServer server, FreightSite site) {
        var ground = server.overworld();
        var space = server.getLevel(SpaceRuntime.host());
        return space != null && ground.hasChunkAt(site.ground) && space.hasChunkAt(site.orbit)
                && terminalOwnedBy(terminal(ground, site.ground, true, site.heavy, false), site.owner)
                && terminalOwnedBy(terminal(space, site.orbit, false, site.heavy, false), site.owner)
                && (!site.heavy || ElevatorConstruction.finished(space, site.orbit));
    }

    public static boolean freightOnline(MinecraftServer server, FreightSite site) {
        return get(server.overworld()).routes.stream().filter(route -> route.id.equals(site.id))
                .anyMatch(route -> available(server.overworld(), server.getLevel(SpaceRuntime.host()), route));
    }

    private static boolean available(ServerLevel ground, ServerLevel space, Route route) {
        return space != null && terminalOwnedBy(terminal(ground, route.ground, true, route.heavy, true), route.owner)
                && terminalOwnedBy(terminal(space, route.orbit, false, route.heavy, true), route.owner)
                && (!route.heavy || ElevatorConstruction.finished(space, route.orbit));
    }

    static boolean terminalOwnedBy(ElevatorTerminalMachine terminal, UUID owner) {
        if (terminal == null) return false;
        var recorded = terminal.getOwnerUUID();
        return recorded == null || owner.equals(recorded);
    }

    public static int dispatchOrder(MinecraftServer server, UUID routeId, BlockPos controller, UUID id, boolean up) {
        var ground = server.overworld();
        var data = get(ground);
        var existing = data.orders.get(id);
        var space = server.getLevel(SpaceRuntime.host());
        if (existing != null) {
            if (!existing.route.id.equals(routeId) || !existing.route.ground.equals(controller)) return -1;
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
            if (!route.id.equals(routeId) || !controller.equals(route.ground)) continue;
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

    public static boolean hasOrder(MinecraftServer server, UUID route, UUID id, int lane) {
        var trip = get(server.overworld()).orders.get(id);
        return trip != null && trip.lane == lane && trip.route.id.equals(route);
    }

    public static boolean atOrderDock(MinecraftServer server, UUID route, UUID id, int lane, boolean up) {
        var ground = server.overworld();
        var trip = get(ground).orders.get(id);
        return trip != null && trip.lane == lane && trip.up == up && trip.route.id.equals(route)
                && ground.getGameTime() >= trip.end + DOCK_TICKS;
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
        var space = player.server.getLevel(SpaceRuntime.host());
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
                    || !accessible(player, space, route)) message(player, "owner");
            else data.dispatch(player, machine, route, space);
        } else if (route == null) {
            if (player.mayBuild()) data.bind(player, space, machine.getPos().immutable(), machine.layout);
        } else if (route.ground == null) {
            message(player, "pair");
        } else {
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
        if (!terminalOwnedBy(source, route.owner) || !terminalOwnedBy(target, route.owner)) {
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
            int grounded = groundedCabins.getOrDefault(route, 0);
            int free = ~used & CARGO_LANES;
            int nearby = free & (up ? grounded : ~grounded);
            int lane = route.heavy ? drive(ground, route.ground, used, true, nearby)
                    : Integer.numberOfTrailingZeros(nearby == 0 ? free : nearby);
            if (lane < 0) {
                message(player, "power");
                return;
            }
            var cargo = new FreightCargo(lane);
            cargo.load(port);
            if (cargo.empty()) break;
            int duration = route.heavy ? 900 : 500;
            boolean fromGround = (grounded & 1 << lane) != 0;
            shipments.add(new Shipment(new Trip(route, lane, fromGround, ground.getGameTime() + duration),
                    cargo, port.getPos().immutable(), up, false));
            setDirty();
            message(player, "dispatch", lane + 1, duration / 20);
            return;
        }
        message(player, "empty");
    }

    private void deliver(ServerLevel ground, ServerLevel space) {
        if (space == null || ground.getGameTime() % 20 != 0) return;
        long now = ground.getGameTime();
        for (var it = shipments.listIterator(); it.hasNext();) {
            var shipment = it.next();
            var trip = shipment.trip;
            var route = trip.route;
            if (now < trip.end + DOCK_TICKS) continue;
            boolean emptyLeg = !shipment.returning && trip.up != shipment.destinationUp;
            boolean expired = !shipment.returning && shipment.source != null && now >= trip.end + DOCK_TICKS + 2400;
            if (emptyLeg || expired) {
                boolean returnCargo = !emptyLeg;
                if (!available(ground, space, route)) continue;
                int laneMask = 1 << trip.lane;
                if (route.heavy && drive(ground, route.ground, occupied(route) & ~laneMask, true, laneMask, true) < 0) continue;
                discard(trip);
                it.set(new Shipment(new Trip(route, trip.lane, !trip.up, now + (route.heavy ? 900 : 500)),
                        shipment.cargo, shipment.source, shipment.destinationUp, returnCargo));
                setDirty();
                continue;
            }
            var level = trip.up ? space : ground;
            var pos = trip.up ? route.orbit : route.ground;
            // Cargo waiting at a dock uses an expiring ticket and does not pin an idle terminal.
            if (!level.hasChunkAt(pos) && now - trip.end > 100) continue;
            var target = terminal(level, pos, !trip.up, route.heavy, !level.hasChunkAt(pos));
            if (!terminalOwnedBy(target, route.owner)) continue;
            for (var part : target.getParts()) {
                if (!(part instanceof MetaMachine port) || !FreightCargo.port(part, shipment.returning ? IO.IN : IO.OUT)
                        || shipment.returning && !port.getPos().equals(shipment.source)) continue;
                if (shipment.cargo.deliver(port)) setDirty();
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
        if (center == null) {
            message(player, "owner");
            return;
        }
        if (layout.heavy && MetaMachine.getMachine(player.serverLevel(), pos) instanceof ElevatorTerminalMachine terminal
                && terminal.getFrontFacing() != Direction.NORTH) {
            message(player, "north");
            return;
        }
        var existing = routes.stream().filter(r -> !r.independent() && r.owner.equals(player.getUUID()) && r.center.equals(center) && r.heavy == layout.heavy).findFirst().orElse(null);
        if (!layout.ground) {
            if (MetaMachine.getMachine(space, pos) instanceof ElevatorTerminalMachine terminal
                    && terminal.getFrontFacing() != Direction.NORTH) {
                message(player, "north");
                return;
            }
            if (existing == null || existing.independent() || !pos.closerThan(center, 192)) {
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
            add(new Route(player.getUUID(), center, pos, null, layout.heavy));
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
            add(new Route(existing.owner, center, existing.orbit, pos, layout.heavy));
            message(player, "paired");
        }
        setDirty();
    }

    private void allocateIndependent(ServerPlayer player, ServerLevel space, BlockPos ground,
                                     ElevatorTerminalLayout layout) {
        if (routes.stream().anyMatch(r -> r.ground != null && r.ground.closerThan(ground,1024))) {
            message(player,"spacing");
            return;
        }
        long owned = routes.stream().filter(r -> r.owner.equals(player.getUUID())).count();
        if (owned >= 16) {
            message(player,"site_unavailable");
            return;
        }
        for (int i = 0; i < StationRegions.MAX_STATIONS; i++) {
            var region = StationRegions.at(i);
            var site = new BlockPos(region.x()+16,144,region.z()+16);
            if (!StationSystems.validElevatorSite(space,site) || !hasClearance(space,site)) continue;
            var room = waitingRoom(site);
            if (!roomClear(space,room)) continue;
            var orbit = ElevatorTerminalLayout.orbitalController(site,layout.heavy);
            var station = StationSystems.byAnchor(space, StationSystems.ownedStation(player,space));
            UUID service = station == null ? null : station.id;
            var route = new Route(player.getUUID(),site,orbit,ground,layout.heavy,UUID.randomUUID(),service,site);
            for (var pos : BlockPos.betweenClosed(room.offset(-2,-1,-2),room.offset(2,3,2))) {
                if (!shell(room,pos)) continue;
                space.setBlockAndUpdate(pos,pos.getY() == room.getY()-1
                        ? GTBlocks.CASING_STAINLESS_CLEAN.get().defaultBlockState()
                        : StationSystems.WINDOW.get().defaultBlockState());
            }
            installWaitingRoomControls(space,site);
            add(route);
            setDirty();
            message(player,"independent",route.id.toString(),orbit.toShortString());
            return;
        }
        message(player,"site_unavailable");
    }

    private static BlockPos waitingRoom(BlockPos site) { return site.offset(0,0,80); }
    private static BlockPos returnPanel(BlockPos site) { return waitingRoom(site).east(); }

    private static void installWaitingRoomControls(ServerLevel space, BlockPos site) {
        var room = waitingRoom(site);
        var door = StationSystems.LOCK.get().defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z);
        space.setBlockAndUpdate(room.north(2), door);
        space.setBlockAndUpdate(room.north(2).above(), door);
        space.setBlockAndUpdate(returnPanel(site),ElevatorSystems.PANEL.get().defaultBlockState());
    }

    private static boolean isWaitingHatch(ServerLevel level, BlockPos pos) {
        if (!level.getBlockState(pos).is(StationSystems.LOCK.get())) return false;
        var site = siteAt(level, pos.getX(), pos.getZ());
        if (site == null) return false;
        var bottom = waitingRoom(site.anchor).north(2);
        return pos.equals(bottom) || pos.equals(bottom.above());
    }

    private static void toggleWaitingHatch(ServerPlayer player, BlockPos pos) {
        var level = player.serverLevel();
        var site = siteAt(level, pos.getX(), pos.getZ());
        if (site == null || !canVisit(level, site, player.getUUID())) return;
        var bottom = waitingRoom(site.anchor).north(2);
        var lower = level.getBlockState(bottom);
        var upper = level.getBlockState(bottom.above());
        if (!lower.is(StationSystems.LOCK.get()) || lower != upper) return;
        if (lower.getValue(BlockStateProperties.OPEN)
                && !level.getEntities(null, new net.minecraft.world.phys.AABB(bottom).expandTowards(0, 1, 0)).isEmpty()) return;
        var next = lower.cycle(BlockStateProperties.OPEN);
        level.setBlockAndUpdate(bottom, next);
        level.setBlockAndUpdate(bottom.above(), next);
    }

    private static boolean shell(BlockPos room, BlockPos pos) {
        return Math.abs(pos.getX()-room.getX()) == 2 || Math.abs(pos.getZ()-room.getZ()) == 2
                || pos.getY() == room.getY()-1 || pos.getY() == room.getY()+3;
    }

    private static boolean roomClear(ServerLevel space, BlockPos room) {
        for (var pos : BlockPos.betweenClosed(room.offset(-2,-1,-2),room.offset(2,3,2))) {
            if (!space.getBlockState(pos).isAir()) return false;
        }
        return true;
    }

    public static boolean breathable(ServerLevel space, BlockPos pos) {
        if (!SpaceRuntime.inSpace(space)) return false;
        var site = siteAt(space,pos.getX(),pos.getZ());
        var data = get(space);
        if (site == null) {
            for (var route : data.routes) {
                if (!route.independent() && breathableExit(space,route,pos,data.commissioned.contains(route.id))) return true;
            }
            return false;
        }
        var route = data.sites.get(slot(site.anchor));
        if (breathableExit(space,route,pos,data.commissioned.contains(route.id))) return true;
        var room = waitingRoom(site.anchor);
        if (Math.abs(pos.getX()-room.getX()) > 1 || Math.abs(pos.getZ()-room.getZ()) > 1
                || pos.getY() < room.getY() || pos.getY() >= room.getY()+3) return false;
        for (var cell : BlockPos.betweenClosed(room.offset(-2,-1,-2),room.offset(2,3,2))) {
            if (shell(room,cell)) {
                var state = space.getBlockState(cell);
                if (state.is(StationSystems.WINDOW.get()) || state.is(GTBlocks.CASING_STAINLESS_CLEAN.get())
                        || state.is(StationSystems.LOCK.get()) && !state.getValue(BlockStateProperties.OPEN)) continue;
                // Retain pressure checks for independent sites created before the bulkhead upgrade.
                boolean closedDoor = state.is(Blocks.IRON_DOOR)
                        && !state.getValue(net.minecraft.world.level.block.DoorBlock.OPEN);
                if (!state.is(Blocks.GLASS) && !state.is(Blocks.SMOOTH_STONE) && !closedDoor
                        && !state.is(Blocks.STONE_BUTTON)) return false;
            }
        }
        return true;
    }

    private static boolean breathableExit(ServerLevel space, Route route, BlockPos pos, boolean commissioned) {
        if (!commissioned || !route.orbit.closerThan(pos,5)) return false;
        var top = terminal(space,route.orbit,false,route.heavy,false);
        if (top == null) return false;
        var behind = top.getFrontFacing().getOpposite();
        for (int distance=1;distance<=3;distance++) {
            for (int lateral=-1;lateral<=1;lateral++) {
                var feet = route.orbit.relative(behind,distance).relative(behind.getClockWise(),lateral);
                if (pos.equals(feet) || pos.equals(feet.above())) return true;
            }
        }
        return false;
    }

    private void constructionAccess(ServerPlayer player, ServerLevel space, Route route, ElevatorTerminalMachine source) {
        if (occupied(route) != 0 || !accessible(player,space,route)) {
            message(player,"busy");
            return;
        }
        if (commissioned.contains(route.id) || operational(player.server.overworld(),space,route)) {
            message(player,"ready");
            return;
        }
        if (!source.layout.ground) {
            returnFromConstruction(player,route);
            return;
        }
        var destination = space;
        var waiting = waitingRoom(route.site);
        keep(space,waiting,2);
        Vec3 feet = StationSystems.safeSiteExit(player,space,waiting);
        if (feet == null) {
            message(player,"invalid");
            return;
        }
        StationSystems.allowSiteTransition(player);
        player.teleportTo(destination,feet.x,feet.y,feet.z,player.getYRot(),player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
    }

    private void returnFromConstruction(ServerPlayer player, Route route) {
        var ground = player.server.overworld();
        if (!route.owner.equals(player.getUUID()) || commissioned.contains(route.id) || occupied(route) != 0) {
            message(player,"busy");
            return;
        }
        var feet = landing(player,ground,terminal(ground,route.ground,true,route.heavy,true));
        if (feet == null) {
            message(player,"invalid");
            return;
        }
        StationSystems.allowSiteTransition(player);
        player.teleportTo(ground,feet.x,feet.y,feet.z,player.getYRot(),player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
    }

    private boolean operational(ServerLevel ground, ServerLevel space, Route route) {
        if (space == null || route.heavy && !ElevatorConstruction.finished(space,route.orbit)) return false;
        if (terminal(ground,route.ground,true,route.heavy,true) == null
                || terminal(space,route.orbit,false,route.heavy,true) == null) return false;
        if (commissioned.add(route.id)) setDirty();
        return true;
    }

    static void readyForPassengers(ElevatorTerminalMachine top) {
        if (!(top.getLevel() instanceof ServerLevel space) || top.layout.ground
                || !SpaceRuntime.inSpace(space) || !top.isFormed()) return;
        var data = get(space);
        var route = data.at(top);
        if (route == null || !route.independent() || top.layout.heavy != route.heavy
                || route.heavy && !ElevatorConstruction.finished(space,route.orbit)) return;
        if (data.commissioned.add(route.id)) data.setDirty();
    }

    private static boolean accessible(ServerPlayer player, ServerLevel space, Route route) {
        if (route.independent()) return canVisit(space,new Site(route.id,route.site,route.owner),player.getUUID());
        var station = StationSystems.byAnchor(space,route.center);
        return station != null && station.dock(player.getUUID()) && station.orbiting("earth");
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
        if (load && !machine.isFormed()) ElevatorFormation.tryForm(machine);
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

    public static List<JourneyView> schedule(ServerPlayer player, ElevatorTerminalMachine terminal) {
        var data = get(player.serverLevel());
        var route = data.menuRoute(player,terminal);
        if (route == null) return List.of();
        var ground = player.server.overworld();
        long now = ground.getGameTime();
        var rows = new ArrayList<JourneyView>(8);
        for (int lane=0;lane<8;lane++) {
            var run = data.passengerRuns.get(new Lane(route.id,lane));
            boolean cargo = (lane & 1) != 0;
            int tier = route.heavy ? HeavyElevatorModules.driveTier(ground,well(route.ground,lane/2)) : 0;
            long energy = route.heavy ? HeavyElevatorModules.storedDriveEnergy(ground,well(route.ground,lane/2)) : 0;
            if (cargo) {
                var freight = data.freightInLane(route,lane);
                rows.add(new JourneyView(lane,freight == null ? (data.groundedCabins.getOrDefault(route,0) & (1 << lane)) != 0
                        : freight.up,freight == null ? 0 : (int)Math.max(0,freight.end-now),travelTicks(route,1),
                        0,0,freight == null ? 0 : 1,0,false,tier,energy,""));
            } else {
                String names = run == null ? "" : run.seats.values().stream()
                        .sorted(java.util.Comparator.comparingInt(seat -> seat.index)).map(seat -> seat.name)
                        .collect(java.util.stream.Collectors.joining(", "));
                rows.add(new JourneyView(lane,run == null ? data.atGround(route,lane) : run.travelUp(),
                        run == null || !run.flying() ? 0 : (int)Math.max(0,run.endsAt-now),
                        run == null || run.duration == 0 ? travelTicks(route,tier) : run.duration,run == null ? 0 : run.countdown(now),
                        route.heavy ? 4 : 2,run == null ? 0 : run.boarded(),run == null ? 0 : run.seats.size()-run.boarded(),
                        data.automatic(route,lane),tier,energy,names));
            }
        }
        return List.copyOf(rows);
    }

    public static void scheduleAction(ServerPlayer player, ElevatorTerminalMachine terminal,int lane,int action) {
        if (lane < 0 || lane >= 8 || (lane & 1) != 0) return;
        var data = get(player.serverLevel());
        var route = data.menuRoute(player,terminal);
        if (route == null) return;
        var space = player.server.getLevel(SpaceRuntime.host());
        if (action == 0 || action == 3) {
            data.book(player,space,route,lane,terminal.layout.ground,action == 3);
        } else if (action == 1) {
            var run = data.passengers.get(player.getUUID());
            if (run != null && run.route == route && run.lane == lane) data.removePassenger(run,player.getUUID(),player,true);
        } else if (action == 2 && route.owner.equals(player.getUUID())) {
            data.automaticLanes.merge(route.id,1 << lane,(mask,bit) -> mask ^ bit);
            data.setDirty();
        }
    }

    private Route menuRoute(ServerPlayer player, ElevatorTerminalMachine terminal) {
        var level = player.serverLevel();
        if (terminal == null || terminal.getLevel() != level || !player.isAlive() || player.isSpectator()
                || !player.blockPosition().closerThan(terminal.getPos(),8)
                || MetaMachine.getMachine(level,terminal.getPos()) != terminal) return null;
        var route = at(terminal);
        var space = player.server.getLevel(SpaceRuntime.host());
        return route == null || route.ground == null || space == null || !accessible(player,space,route) ? null : route;
    }

    private Trip freightInLane(Route route,int lane) {
        for (var trip : orders.values()) if (trip.route == route && trip.lane == lane) return trip;
        for (var shipment : shipments) if (shipment.trip.route == route && shipment.trip.lane == lane) return shipment.trip;
        return null;
    }

    private boolean atGround(Route route,int lane) {
        return (passengerGrounded.getOrDefault(route.id,PASSENGER_LANES) & (1 << lane)) != 0;
    }

    private boolean automatic(Route route,int lane) {
        return (automaticLanes.getOrDefault(route.id,0) & (1 << lane)) != 0;
    }

    private void depart(ServerPlayer player, ServerLevel space, Route route, boolean up) {
        var known = passengers.get(player.getUUID());
        if (known != null) {
            if (known.route == route && known.up == up) book(player,space,route,known.lane,up,true);
            return;
        }
        for (var run : passengerRuns.values()) {
            if (run.route == route && run.up == up && (!run.flying() || run.positioning)
                    && run.seats.size() < run.capacity()) {
                book(player,space,route,run.lane,up,true);
                return;
            }
        }
        int free = ~occupied(route) & PASSENGER_LANES;
        if (free == 0) {
            message(player,"busy");
            return;
        }
        int local = free & (up ? passengerGrounded.getOrDefault(route.id,PASSENGER_LANES)
                : ~passengerGrounded.getOrDefault(route.id,PASSENGER_LANES));
        int candidates = local == 0 ? free : local;
        var ground = player.server.overworld();
        int lane = route.heavy ? passengerLane(ground,route.ground,occupied(route),candidates) : Integer.numberOfTrailingZeros(candidates);
        if (lane < 0 && route.heavy && candidates != free) lane = passengerLane(ground,route.ground,occupied(route),free);
        if (lane < 0) {
            message(player,"power");
            return;
        }
        book(player,space,route,lane,up,true);
    }

    private void book(ServerPlayer player,ServerLevel space,Route route,int lane,boolean up,boolean board) {
        var ground = player.server.overworld();
        var origin = up ? ground : space;
        if (space == null || route.ground == null || player.serverLevel() != origin
                || !player.isAlive() || player.isSpectator() || player.isPassenger() || player.isSleeping()) return;
        if (!accessible(player,space,route)) {
            message(player,"access");
            return;
        }
        var id = player.getUUID();
        var key = new Lane(route.id,lane);
        var run = passengerRuns.get(key);
        var own = passengers.get(id);
        if (own != null && own != run || run != null && (run.up != up || run.flying() && !run.positioning)) {
            message(player,"busy");
            return;
        }
        if (run == null) {
            if (!operational(ground,space,route)) {
                message(player,route.heavy && !ElevatorConstruction.finished(space,route.orbit) ? "incomplete" : "invalid");
                return;
            }
            run = new PassengerRun(route,lane,up);
            passengerRuns.put(key,run);
        }
        var seat = run.seats.get(id);
        if (seat == null) {
            if (run.seats.size() >= run.capacity()) {
                message(player,"busy");
                return;
            }
            int reserved = 0;
            for (var previous : run.seats.values()) reserved |= 1 << previous.index;
            seat = new Seat(player.getGameProfile().getName(),Integer.numberOfTrailingZeros(~reserved),ground.getGameTime()+RESERVATION_TICKS);
            run.seats.put(id,seat);
            passengers.put(id,run);
        }
        if (board || automatic(route,lane)) {
            seat.requested = true;
            if (!run.flying() && atGround(route,lane) == up) board(run,player,seat,ground,space);
        }
    }

    private void board(PassengerRun run,ServerPlayer player,Seat seat,ServerLevel ground,ServerLevel space) {
        if (seat.aboard || !seat.requested || run.flying() || !accessible(player,space,run.route)
                || !nearDeparture(player,run,ground,space) || player.isPassenger()) return;
        var route = run.route;
        if (run.cabin == null) {
            var base = terminal(ground,route.ground,true,route.heavy,true);
            var top = terminal(space,route.orbit,false,route.heavy,true);
            if (base == null || top == null || landing(player,run.up ? space : ground,run.up ? top : base) == null) return;
            if (route.heavy && !readyDrive(ground,run)) return;
            var cabin = createCabin(run.leg(),player.serverLevel(),base,top,false);
            cabin.advance(run.up ? 0 : ElevatorCabinEntity.LENGTH,false);
            if (!placeCabin(player.serverLevel(),cabin,player,seat.index)) return;
            run.cabin = cabin;
            run.departAt = ground.getGameTime()+BOARDING_TICKS;
            prewarm(run.leg(),cabin,ground,space);
        } else if (!clearSeat(run.cabin,player,seat.index)) return;
        run.cabin.reserveRider(player.getUUID(),seat.index,!player.isShiftKeyDown());
        remember(player,route);
        if (player.containerMenu != player.inventoryMenu) player.closeContainer();
        if (!player.startRiding(run.cabin,true) || player.getVehicle() != run.cabin) {
            run.cabin.forgetRider(player.getUUID());
            player.getPersistentData().remove(RECOVERY);
            return;
        }
        seat.aboard = true;
        run.cabin.schedule(run.countdown(ground.getGameTime()),travelTicks(route,run.tier));
    }

    private static boolean nearDeparture(ServerPlayer player,PassengerRun run,ServerLevel ground,ServerLevel space) {
        if (player.serverLevel() != (run.up ? ground : space) || !player.isAlive()
                || player.isRemoved() || player.isSpectator() || player.isSleeping()) return false;
        var route = run.route;
        var controller = run.up ? route.ground : route.orbit;
        // Physical boarding panels may be on the edge of the terminal's boarding deck.
        return controller.closerThan(player.blockPosition(),run.route.heavy ? 192 : 40)
                || !run.up && route.independent() && returnPanel(route.site).closerThan(player.blockPosition(),8);
    }

    private static boolean readyDrive(ServerLevel ground,PassengerRun run) {
        var position = well(run.route.ground,run.lane/2);
        var controller = HeavyElevatorModules.driveController(position);
        keep(ground,controller,2);
        ground.getChunkAt(controller);
        run.tier = HeavyElevatorModules.prepareDrive(ground,position);
        return run.tier > 0 && HeavyElevatorModules.canDrawDriveEnergy(ground,position,TRIP_ENERGY);
    }

    private static int travelTicks(Route route,int tier) {
        return route.heavy ? 900 - 120 * (Math.clamp(tier,1,4) - 1) : 500;
    }

    private static final long TRIP_ENERGY = 16_777_216L;

    private static BlockPos well(BlockPos controller, int index) {
        return ElevatorTerminalLayout.heavyGroundDatum(controller)
                .offset(index == 1 || index == 2 ? -58 : 58,8,index < 2 ? 58 : -58);
    }

    private static int passengerLane(ServerLevel ground, BlockPos controller, int occupied, int candidates) {
        int best = 0;
        for (int i=0;i<4;i++) {
            var position = well(controller,i);
            var drive = HeavyElevatorModules.driveController(position);
            keep(ground,drive,2);
            ground.getChunkAt(drive);
            best = Math.max(best,HeavyElevatorModules.prepareDrive(ground,position));
        }
        if (Integer.bitCount(occupied) >= best * 2) return -1;
        for (int i=0;i<4;i++) {
            int lane = 2 * i;
            if ((candidates & (1 << lane)) != 0 && HeavyElevatorModules.canDrawDriveEnergy(ground,well(controller,i),TRIP_ENERGY)) {
                return lane;
            }
        }
        return -1;
    }

    private static int drive(ServerLevel ground, BlockPos controller, int occupied, boolean freight) {
        return drive(ground, controller, occupied, freight, 0);
    }

    private static int drive(ServerLevel ground, BlockPos controller, int occupied, boolean freight, int preferred) {
        return drive(ground, controller, occupied, freight, preferred, false);
    }

    private static int drive(ServerLevel ground, BlockPos controller, int occupied, boolean freight, int preferred, boolean requirePreferred) {
        int best = 0;
        var wells = new BlockPos[4];
        for (int i = 0; i < 4; i++) {
            wells[i] = well(controller,i);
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
                if ((occupied & 1 << lane) == 0 && HeavyElevatorModules.drawDriveEnergy(ground, wells[i], TRIP_ENERGY)) return lane;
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
            cabin.releaseRider();
            cabin.discard();
        }
    }

    private static ElevatorCabinEntity createCabin(Trip trip, ServerLevel level, ElevatorTerminalMachine base,
                                                   ElevatorTerminalMachine top, boolean cargo) {
        var route = trip.route;
        var facing = base.getFrontFacing();
        var datum = base.layout.groundDatum(route.ground,facing);
        var station = route.heavy ? route.orbit.offset(0,-26,83)
                : top.layout.groundDatum(route.orbit,top.getFrontFacing());
        var cabin = new ElevatorCabinEntity(ElevatorSystems.CABIN.get(),level);
        cabin.configure(trip.lane,route.heavy,cargo,facing.get2DDataValue(),datum,station);
        return cabin;
    }

    private static boolean placeCabin(ServerLevel level, ElevatorCabinEntity cabin, ServerPlayer passenger,int seat) {
        var pos = cabin.blockPosition();
        if (!level.getWorldBorder().isWithinBounds(cabin.getBoundingBox()) || cabin.getY() < level.getMinBuildHeight() - 32) return false;
        if (passenger != null) {
            keep(level,pos,2);
            level.getChunkAt(pos);
            if (!clearSeat(cabin,passenger,seat)) return false;
        } else if (!level.hasChunkAt(pos)) return false;
        return level.addFreshEntity(cabin);
    }

    private static void prewarm(Trip trip, ElevatorCabinEntity cabin, ServerLevel ground, ServerLevel space) {
        var route = trip.route;
        var destination = trip.up ? space : ground;
        keep(destination,trip.up ? route.orbit : route.ground,3);
        keep(destination,BlockPos.containing(cabin.positionAt(ElevatorCabinEntity.CROSSING,!trip.up)),2);
        keep(destination,BlockPos.containing(cabin.positionAt(trip.up ? ElevatorCabinEntity.LENGTH : 0,!trip.up)),2);
    }

    private boolean advanceFreight(Trip trip, ServerLevel ground, ServerLevel space) {
        double distance = distance(trip, ground.getGameTime());
        var level = distance < ElevatorCabinEntity.CROSSING ? ground : space;
        var cabin = vehicles.get(trip);
        if (cabin == null || cabin.isRemoved() || cabin.level() != level) {
            var route = trip.route;
            // Unattended cargo keeps its manifest even if no one is watching the flight.
            if (!level.hasChunkAt(level == ground ? route.ground : route.orbit)) return false;
            var base = terminal(ground, route.ground, true, route.heavy, false);
            var orbit = terminal(space, route.orbit, false, route.heavy, false);
            if (base == null || orbit == null) return false;
            var next = createCabin(trip,level,base,orbit,true);
            next.advance(distance, true);
            if (!placeCabin(level,next,null,0)) return false;
            discard(trip);
            vehicles.put(trip, next);
        } else cabin.advance(distance, true);
        return true;
    }

    private static boolean clearSeat(ElevatorCabinEntity cabin,ServerPlayer player,int index) {
        Vec3 position = cabin.position().add(cabin.riderOffset(index,cabin.getYRot()));
        return cabin.level().noCollision(player,player.getBoundingBox().move(position.subtract(player.position())));
    }

    private static double passengerDistance(PassengerRun run,long now) {
        double progress = Math.clamp(1d-(run.endsAt-now)/(double)run.duration,0,1);
        double smooth = progress*progress*(3-2*progress);
        return ElevatorCabinEntity.LENGTH*(run.travelUp() ? smooth : 1-smooth);
    }

    private boolean advancePassenger(PassengerRun run,ServerLevel ground,ServerLevel space) {
        var cabin = run.cabin;
        double distance = passengerDistance(run,ground.getGameTime());
        var target = distance < ElevatorCabinEntity.CROSSING ? ground : space;
        if (cabin.level() == target) {
            cabin.advance(distance,true);
            return true;
        }
        var route = run.route;
        var base = terminal(ground,route.ground,true,route.heavy,true);
        var top = terminal(space,route.orbit,false,route.heavy,true);
        if (base == null || top == null) return false;
        var next = createCabin(run.leg(),target,base,top,false);
        next.setUUID(cabin.getUUID());
        next.schedule(0,run.duration);
        next.advance(distance,true);
        var targetPos = next.blockPosition();
        keep(target,targetPos,2);
        target.getChunkAt(targetPos);
        if (!placeCabin(target,next,null,0)) return false;
        for (var entry : List.copyOf(run.seats.entrySet())) {
            var seat = entry.getValue();
            if (!seat.aboard) continue;
            var player = ground.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null || player.getVehicle() != cabin || !clearSeat(next,player,seat.index)) {
                removePassenger(run,entry.getKey(),player,true);
                continue;
            }
            boolean released = cabin.releasedBoardingKey(player.getUUID());
            cabin.releaseRider(player);
            next.reserveRider(player.getUUID(),seat.index,released);
            Vec3 feet = next.position().add(next.riderOffset(seat.index,next.getYRot()));
            float yaw = player.getYRot()+next.getYRot()-cabin.getYRot();
            StationSystems.allowSiteTransition(player);
            if (player.isPassenger() || cn.minerealms.ImmersiveAstra.network.FlightBoundary.cross(player, new DimensionTransition(target,feet,Vec3.ZERO,yaw,
                    player.getXRot(),DimensionTransition.PLACE_PORTAL_TICKET)) != player
                    || player.serverLevel() != target || !player.startRiding(next,true)) {
                next.releaseRider(player);
                removePassenger(run,entry.getKey(),player,true);
            }
        }
        cabin.discard();
        run.cabin = next;
        return true;
    }

    private void removePassenger(PassengerRun run,UUID id,ServerPlayer player,boolean returnToOrigin) {
        var seat = run.seats.remove(id);
        passengers.remove(id,run);
        if (seat == null || !seat.aboard || player == null) return;
        if (run.cabin != null && player.getVehicle() == run.cabin) run.cabin.releaseRider(player);
        if (returnToOrigin) recover(player,run.route);
    }

    private void abandonRun(PassengerRun run,ServerLevel ground) {
        for (var id : List.copyOf(run.seats.keySet())) {
            removePassenger(run,id,ground.getServer().getPlayerList().getPlayer(id),true);
        }
        if (run.cabin != null) run.cabin.discard();
        passengerRuns.remove(new Lane(run.route.id,run.lane),run);
    }

    private boolean startPassengerLeg(PassengerRun run,ServerLevel ground,ServerLevel space,boolean positioning) {
        var route = run.route;
        var base = terminal(ground,route.ground,true,route.heavy,true);
        var top = terminal(space,route.orbit,false,route.heavy,true);
        if (base == null || top == null || route.heavy && !readyDrive(ground,run)) return false;
        var cabin = run.cabin;
        if (positioning) {
            var source = run.up ? space : ground;
            cabin = createCabin(run.leg(),source,base,top,false);
            cabin.advance(run.up ? ElevatorCabinEntity.LENGTH : 0,false);
            var pos = cabin.blockPosition();
            keep(source,pos,2);
            source.getChunkAt(pos);
            if (!placeCabin(source,cabin,null,0)) return false;
        }
        if (cabin == null) return false;
        if (route.heavy && !HeavyElevatorModules.drawDriveEnergy(ground,well(route.ground,run.lane/2),TRIP_ENERGY)) {
            if (positioning) cabin.discard();
            return false;
        }
        run.positioning = positioning;
        run.duration = travelTicks(route,run.tier);
        run.endsAt = ground.getGameTime()+run.duration;
        run.cabin = cabin;
        cabin.schedule(0,run.duration);
        cabin.advance(run.travelUp() ? 0 : ElevatorCabinEntity.LENGTH,true);
        prewarm(run.leg(),cabin,ground,space);
        return true;
    }

    private void checkPassengers(PassengerRun run,ServerLevel ground,ServerLevel space,long now) {
        for (var entry : List.copyOf(run.seats.entrySet())) {
            var id = entry.getKey();
            var seat = entry.getValue();
            var player = ground.getServer().getPlayerList().getPlayer(id);
            boolean registered = player != null && player.isAlive() && !player.isSpectator() && !player.isRemoved();
            boolean access = registered && space != null && accessible(player,space,run.route);
            if (seat.aboard) {
                if (!registered || run.cabin == null || run.cabin.isRemoved() || player.getVehicle() != run.cabin
                        || run.cabin.dismountRequested(id) || !access && (!run.flying() || run.up)) {
                    removePassenger(run,id,player,true);
                }
            } else if (!access || now >= seat.expires || !nearDeparture(player,run,ground,space)) {
                removePassenger(run,id,player,false);
            } else if (automatic(run.route,run.lane)) seat.requested = true;
        }
    }

    private void finishPassengerLeg(PassengerRun run,ServerLevel ground,ServerLevel space) {
        boolean arrivedGround = !run.travelUp();
        passengerGrounded.compute(run.route.id,(id,mask) -> {
            int previous = mask == null ? PASSENGER_LANES : mask;
            return arrivedGround ? previous | (1 << run.lane) : previous & ~(1 << run.lane);
        });
        setDirty();
        if (run.positioning) {
            run.cabin.discard();
            run.cabin = null;
            run.positioning = false;
            run.endsAt = -1;
            return;
        }
        var level = arrivedGround ? ground : space;
        var endpoint = terminal(level,arrivedGround ? run.route.ground : run.route.orbit,arrivedGround,run.route.heavy,true);
        var exits = new java.util.HashSet<BlockPos>();
        for (var entry : List.copyOf(run.seats.entrySet())) {
            var id = entry.getKey();
            var player = ground.getServer().getPlayerList().getPlayer(id);
            if (entry.getValue().aboard && player != null) {
                Vec3 feet = landing(player,level,endpoint,exits);
                if (feet == null) removePassenger(run,id,player,true);
                else {
                    removePassenger(run,id,player,false);
                    if (disembark(player,level,feet)) {
                        exits.add(BlockPos.containing(feet));
                        message(player,"arrived");
                    } else recover(player,run.route);
                }
            } else removePassenger(run,id,player,false);
        }
        if (arrivedGround && run.route.heavy) {
            // Capture only energy paid for a completed physical trip, using that lane's own drive.
            long offered = TRIP_ENERGY * (5 + 5L*run.tier) / 100;
            HeavyElevatorModules.recoverDriveEnergy(ground,well(run.route.ground,run.lane/2),offered);
        }
        run.cabin.discard();
        passengerRuns.remove(new Lane(run.route.id,run.lane),run);
    }

    private void tickPassengers(ServerLevel ground,ServerLevel space) {
        long now = ground.getGameTime();
        for (var run : List.copyOf(passengerRuns.values())) {
            checkPassengers(run,ground,space,now);
            if (space == null || !run.flying() && run.seats.isEmpty()) {
                abandonRun(run,ground);
                continue;
            }
            if (run.flying()) {
                if (run.cabin == null || run.cabin.isRemoved() || !advancePassenger(run,ground,space)) {
                    abandonRun(run,ground);
                } else if (now >= run.endsAt) {
                    finishPassengerLeg(run,ground,space);
                } else if ((run.endsAt-now)%20 == 0) {
                    prewarm(run.leg(),run.cabin,ground,space);
                    for (var id : run.seats.keySet()) {
                        var player = ground.getServer().getPlayerList().getPlayer(id);
                        if (run.seats.get(id).aboard && player != null) {
                            message(player,"travel",run.lane+1,(run.endsAt-now)/20);
                        }
                    }
                }
                continue;
            }
            if (atGround(run.route,run.lane) != run.up) {
                if (now%5 == 0 && run.seats.values().stream().anyMatch(seat -> seat.requested)) {
                    startPassengerLeg(run,ground,space,true);
                }
                continue;
            }
            if (run.cabin != null && run.boarded() == 0) {
                run.cabin.discard();
                run.cabin = null;
                run.departAt = -1;
            }
            if (now%5 == 0) for (var entry : run.seats.entrySet()) {
                var player = ground.getServer().getPlayerList().getPlayer(entry.getKey());
                if (player != null) board(run,player,entry.getValue(),ground,space);
            }
            if (run.cabin == null) continue;
            if (now >= run.departAt) {
                if (!startPassengerLeg(run,ground,space,false)) abandonRun(run,ground);
            } else {
                run.cabin.schedule(run.countdown(now),travelTicks(run.route,run.tier));
                run.cabin.advance(run.up ? 0 : ElevatorCabinEntity.LENGTH,false);
            }
        }
    }

    private static void remember(ServerPlayer player, Route route) {
        var origin = new CompoundTag();
        origin.putUUID("Route",route.id);
        origin.putBoolean("Orbit", SpaceRuntime.inSpace(player.level()));
        origin.putDouble("X", player.getX());
        origin.putDouble("Y", player.getY());
        origin.putDouble("Z", player.getZ());
        player.getPersistentData().put(RECOVERY, origin);
    }

    static void mount(EntityMountEvent event) {
        if (!(event.getEntityMounting() instanceof ServerPlayer player)
                || !(event.getEntityBeingMounted() instanceof ElevatorCabinEntity cabin)) return;
        if (event.isMounting() ? !cabin.accepts(player) : cabin.interceptDismount(player)) event.setCanceled(true);
    }

    static void logout(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var data = get(player.serverLevel());
        var run = data.passengers.get(player.getUUID());
        // Recovery is carried in the player's save and is applied on the next login.
        if (run != null) data.removePassenger(run,player.getUUID(),player,false);
    }

    static void login(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.getPersistentData().contains(RECOVERY)) {
            var data = get(player.serverLevel());
            var run = data.passengers.get(player.getUUID());
            if (run != null) data.removePassenger(run,player.getUUID(),player,false);
            recover(player,run == null ? null : run.route);
        }
    }

    private static void recover(ServerPlayer player, Route route) {
        var origin = player.getPersistentData().getCompound(RECOVERY);
        if (!player.isAlive() || origin.isEmpty()) return;
        var ground = player.server.overworld();
        var space = player.server.getLevel(SpaceRuntime.host());
        if (route == null && origin.hasUUID("Route")) {
            UUID id = origin.getUUID("Route");
            route = get(ground).routes.stream().filter(candidate -> candidate.id.equals(id)).findFirst().orElse(null);
        }
        var level = origin.getBoolean("Orbit") ? space : ground;
        Vec3 point = null;
        if (level != null && (level == ground || route != null && accessible(player,space,route))) {
            var departure = BlockPos.containing(origin.getDouble("X"),origin.getDouble("Y"),origin.getDouble("Z"));
            if (level.getWorldBorder().isWithinBounds(departure)) {
                level.getChunkAt(departure);
                point = StationSystems.safeSiteExit(player,level,departure);
            }
            if (point == null && route != null) {
                point = landing(player,level,terminal(level,level == ground ? route.ground : route.orbit,
                        level == ground,route.heavy,true));
            }
        }
        if (point == null) {
            level = ground;
            if (route != null) point = landing(player,ground,terminal(ground,route.ground,true,route.heavy,true));
            if (point == null) point = safeGroundSpawn(player,ground);
            if (point == null) return;
        }
        if (disembark(player,level,point)) message(player,"cancelled");
    }

    private static Vec3 safeGroundSpawn(ServerPlayer player, ServerLevel level) {
        BlockPos spawn = level.getSharedSpawnPos();
        for (var column : BlockPos.spiralAround(spawn,8,Direction.EAST,Direction.SOUTH)) {
            var top = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,column);
            if (!level.getWorldBorder().isWithinBounds(top)) continue;
            var point = StationSystems.safeSiteExit(player,level,top);
            if (point != null) return point;
        }
        return null;
    }

    private static boolean disembark(ServerPlayer player, ServerLevel level, Vec3 point) {
        StationSystems.allowSiteTransition(player);
        player.teleportTo(level,point.x,point.y,point.z,player.getYRot(),player.getXRot());
        if (player.serverLevel() != level || player.position().distanceToSqr(point) > 1) return false;
        player.getPersistentData().remove(RECOVERY);
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        return true;
    }

    static void tick(ServerTickEvent.Post event) {
        var ground = event.getServer().overworld();
        var data = get(ground);
        ElevatorConstruction.tick(ground);
        ElevatorConstruction.tick(event.getServer().getLevel(SpaceRuntime.host()));
        var space = event.getServer().getLevel(SpaceRuntime.host());
        data.relays.forEach((route, relay) -> relay.tick(route, ground, space));
        if (space != null) for (var trip : data.orders.values()) {
            if (ground.getGameTime() >= trip.end) data.discard(trip);
            else if (data.vehicles.containsKey(trip) || ground.getGameTime() % 20 == 0)
                data.advanceFreight(trip,ground,space);
        }
        if (space != null && !data.shipments.isEmpty()) {
            for (var shipment : data.shipments) {
                var trip = shipment.trip;
                if (ground.getGameTime() >= trip.end) data.discard(trip);
                else if (data.vehicles.containsKey(trip) || ground.getGameTime() % 20 == 0)
                    data.advanceFreight(trip,ground,space);
            }
            data.deliver(ground, space);
        }
        if (!data.passengerRuns.isEmpty()) data.tickPassengers(ground,space);
    }

    private static Vec3 landing(ServerPlayer player, ServerLevel level, ElevatorTerminalMachine machine) {
        return landing(player,level,machine,java.util.Set.of());
    }

    private static Vec3 landing(ServerPlayer player,ServerLevel level,ElevatorTerminalMachine machine,
                                java.util.Set<BlockPos> occupied) {
        if (machine == null) return null;
        var facing = machine.getFrontFacing();
        var approaches = machine.layout.ground ? List.of(facing.getOpposite(),facing) : List.of(facing.getOpposite());
        for (var direction : approaches) {
            for (int n = 1; n <= 3; n++) for (int lateral : new int[]{0,-1,1}) {
                var feet = machine.getPos().relative(direction,n).relative(direction.getClockWise(),lateral);
                if (occupied.contains(feet) || !level.getWorldBorder().isWithinBounds(feet)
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
