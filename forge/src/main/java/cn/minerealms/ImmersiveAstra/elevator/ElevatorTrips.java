package cn.minerealms.ImmersiveAstra.elevator;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.lunar.SpaceTransit;
import cn.minerealms.ImmersiveAstra.platform.forge.IntegrationService;
import cn.minerealms.ImmersiveAstra.rocket.CapsuleSafety;
import cn.minerealms.ImmersiveAstra.rocket.RocketRegistry;
import cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator;
import com.mojang.logging.LogUtils;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Persistent lane scheduling for passenger cabins and freight. */
public final class ElevatorTrips extends SavedData {
    private static final int LANE_COUNT = 8;
    private static final long HEAVY_TRIP_EU = 16_777_216;
    private static final int HANDOFF_WAIT = 200;
    private static final int RESCUE_WAIT = 240;
    private static final int RECONNECT_WAIT = 1_200;
    private static final int BOARDING_COUNTDOWN = 60;
    private static final int[] HEAVY_TIMES = {960, 860, 760, 660};
    private static final int[] HEAVY_RECOVERY = {10, 15, 20, 25};
    private static final String RIDE = "AstraElevatorRide";
    private static final TicketType<UUID> STATION_TICKET =
            TicketType.create("astra_elevator_station", Comparator.<UUID>naturalOrder(), 80);
    static final RegistryObject<Block> SERVICE_LADDER = IA.BLOCKS.register("elevator_service_ladder",
            ElevatorServiceLadder::new);
    private static final RegistryObject<Block> PANEL = IA.BLOCKS.register("elevator_cabin_panel",
            CabinPanel::new);
    public static final RegistryObject<Item> PANEL_ITEM = IA.ITEMS.register("elevator_cabin_panel",
            () -> new BlockItem(PANEL.get(), new Item.Properties()));
    private static final List<BlockPos> HEAVY_LANES = List.of(
            new BlockPos(41, 0, 17), new BlockPos(17, 0, 41), new BlockPos(-17, 0, 41),
            new BlockPos(-41, 0, 17), new BlockPos(-41, 0, -17), new BlockPos(-17, 0, -41),
            new BlockPos(17, 0, -41), new BlockPos(41, 0, -17));

    public enum Dock { GROUND, ORBIT;
        Dock other() { return this == GROUND ? ORBIT : GROUND; }
    }

    private static final class Seat {
        final int number;
        final String name;
        final Vec3 boardingFeet;
        int absent;

        Seat(int number, String name, Vec3 boardingFeet) {
            this.number = number;
            this.name = name;
            this.boardingFeet = boardingFeet;
        }
    }

    private record Booking(Dock dock, long expires) {}

    private static final class Cabin {
        final int lane;
        Dock dock;
        final Map<UUID, Seat> passengers = new LinkedHashMap<>();
        final Map<UUID, Booking> bookings = new LinkedHashMap<>();
        UUID vehicle;
        UUID freight;
        long dockedAt;
        boolean roomBuilt;
        int remaining;
        int duration;
        int handoffWait;
        int failedHandoff;
        boolean emergency;
        boolean automatic;
        int countdown;
        int tier;
        long paidEnergy;
        long recovery;
        long recoveryExpires;

        Cabin(int lane) {
            this.lane = lane;
            dock = lane % 4 < 2 ? Dock.GROUND : Dock.ORBIT;
        }
    }

    public record CabinView(int lane, Dock departure, int remaining, int duration, boolean roomBuilt) {}
    public record JourneyView(int lane, boolean up, int remaining, int duration, int countdown, int seats,
                              int occupied, int reserved, boolean automatic, int tier, long energy, String names) {}
    public record ModuleBay(int x, int y, int z, int turn, int controllerX, int controllerY, int controllerZ) {}

    private static final List<ModuleBay> HEAVY_BAYS = heavyBays();

    private static List<ModuleBay> heavyBays() {
        var bays = new ArrayList<ModuleBay>();
        for (int i : new int[]{-56, 0, 56}) {
            bays.add(new ModuleBay(i, 24, 96, 0, i - 4, 25, 96));
            bays.add(new ModuleBay(-i, 24, -96, 180, -i + 4, 25, -97));
            bays.add(new ModuleBay(96, 24, -i, 90, 96, 25, -i + 4));
            bays.add(new ModuleBay(-96, 24, i, -90, -97, 25, i - 4));
        }
        return List.copyOf(bays);
    }

    public static List<ModuleBay> heavyModuleBays() { return HEAVY_BAYS; }

    private final Map<UUID, List<Cabin>> routes = new HashMap<>();

    public static void init() {
        MinecraftForge.EVENT_BUS.addListener(ElevatorTrips::tick);
        MinecraftForge.EVENT_BUS.addListener(ElevatorTrips::commands);
        MinecraftForge.EVENT_BUS.addListener(ElevatorTrips::onMount);
        MinecraftForge.EVENT_BUS.addListener(ElevatorTrips::onLogin);
    }

    private static void onMount(net.minecraftforge.event.entity.EntityMountEvent event) {
        if (event.isDismounting() && event.getEntityMounting() instanceof Player player && player.isAlive()
                && !player.isRemoved() && event.getEntityBeingMounted() instanceof ElevatorCabinEntity cabin && !cabin.isRemoved()
                && (!(player instanceof ServerPlayer serverPlayer) || !serverPlayer.hasDisconnected())
                && !SpaceTransit.internal()) event.setCanceled(true);
    }

    public static ElevatorTrips get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(ElevatorTrips::load, ElevatorTrips::new, "immersiveastra_elevator_trips");
    }

    public boolean busy(UUID route) {
        return routes.getOrDefault(route, List.of()).stream().anyMatch(c ->
                c.remaining > 0 || c.freight != null || !c.passengers.isEmpty() || c.vehicle != null || !c.bookings.isEmpty());
    }

    private List<Cabin> cabins(StationData.Station route) {
        return routes.computeIfAbsent(route.id, ignored -> newCabins());
    }

    private static List<Cabin> newCabins() {
        var result = new ArrayList<Cabin>(LANE_COUNT);
        for (int lane = 0; lane < LANE_COUNT; lane++) result.add(new Cabin(lane));
        return result;
    }

    public List<CabinView> snapshot(StationData.Station route) {
        return cabins(route).stream().map(c -> new CabinView(c.lane, c.dock, c.remaining, c.duration, c.roomBuilt)).toList();
    }

    public static BlockPos shuttleController(StationData.Station site) {
        return ElevatorTerminalLayout.orbitalController(site.anchor(), site.isHeavyElevator());
    }

    public static boolean shuttleReady(ServerLevel orbit, StationData.Station site) {
        if (site == null || !site.isElevator() || !site.orbiting("earth")
                || !orbit.dimension().equals(StationService.host(orbit.getServer()))) return false;
        var pos = shuttleController(site);
        return orbit.hasChunkAt(pos) && MetaMachine.getMachine(orbit, pos) instanceof ElevatorTerminalMachine terminal
                && terminal.relayActive();
    }

    public static List<JourneyView> schedule(ServerPlayer player, ElevatorTerminalMachine terminal) {
        var route = terminal.route();
        if (route == null || !route.accessible(player.getUUID()) || player.level() != terminal.getLevel()) return List.of();
        boolean aboard = player.getVehicle() instanceof ElevatorCabinEntity car && car.routeId().equals(route.id)
                && assignedRider(player);
        if (!aboard && player.distanceToSqr(Vec3.atCenterOf(terminal.getPos())) > 64) return List.of();
        var storage = get(player.server);
        return storage.cabins(route).stream().map(cabin -> {
            var drive = route.isHeavyElevator() && route.elevatorGround() != null
                    ? HeavyElevatorModules.driveSnapshot(player.server.overworld(), tractionWell(route, cabin.lane))
                    : new HeavyElevatorModules.DriveSnapshot(0, 0);
            var car = physicalCabin(player.server, cabin);
            int occupied = car == null ? 0 : (int)car.getPassengers().stream()
                    .filter(rider -> cabin.passengers.containsKey(rider.getUUID()) && rider.isAlive()).count();
            String names = cabin.passengers.entrySet().stream().sorted(Comparator.comparingInt(e -> e.getValue().number))
                    .map(e -> e.getValue().name.isBlank()
                            ? player.server.getProfileCache().get(e.getKey()).map(profile -> profile.getName()).orElse("")
                            : e.getValue().name)
                    .filter(name -> !name.isBlank()).collect(java.util.stream.Collectors.joining(", "));
            return new JourneyView(cabin.lane, cabin.dock == Dock.GROUND, cabin.remaining, cabin.duration,
                    cabin.countdown, passengerLane(cabin, -1) ? ElevatorCabinEntity.seats(route.isHeavyElevator()) : 0,
                    occupied, cabin.bookings.size() + cabin.passengers.size() - occupied, cabin.automatic, drive.tier(), drive.energy(), names);
        }).toList();
    }

    public static void scheduleAction(ServerPlayer player, ElevatorTerminalMachine terminal, int lane, int action) {
        var route = terminal.route();
        if (route == null || !route.accessible(player.getUUID()) || !terminal.isFormed() || player.level() != terminal.getLevel()
                || !player.isAlive() || player.isSpectator() || player.distanceToSqr(Vec3.atCenterOf(terminal.getPos())) > 64
                || lane < 0 || lane >= LANE_COUNT) return;
        var storage = get(player.server);
        var cabin = storage.cabins(route).get(lane);
        if (!passengerLane(cabin, lane)) return;
        var id = player.getUUID();
        Dock side = terminal.layout().ground ? Dock.GROUND : Dock.ORBIT;
        switch (action) {
            case 0 -> {
                if (cabin.emergency || cabin.countdown == 1 || cabin.passengers.containsKey(id)
                        || cabin.remaining > 0 && cabin.dock.other() != side || !hasSeat(route, cabin, id, side)) return;
                for (Cabin other : storage.cabins(route)) other.bookings.remove(id);
                cabin.bookings.put(id, new Booking(side, player.server.overworld().getGameTime() + RECONNECT_WAIT));
                if (cabin.dock != side && idle(cabin)) storage.depart(player.server, route, cabin, null);
                storage.setDirty();
            }
            case 1 -> {
                if (cabin.bookings.remove(id) != null) storage.setDirty();
            }
            case 2 -> {
                if (!route.owns(id)) return;
                cabin.automatic = !cabin.automatic;
                storage.setDirty();
            }
            case 3 -> board(player, terminal, lane);
            default -> { }
        }
    }

    private static boolean hasSeat(StationData.Station route, Cabin cabin, UUID player, Dock departure) {
        long reserved = cabin.bookings.entrySet().stream()
                .filter(entry -> !player.equals(entry.getKey()) && entry.getValue().dock() == departure).count();
        return cabin.passengers.size() + reserved < ElevatorCabinEntity.seats(route.isHeavyElevator());
    }

    public int reserveFreight(MinecraftServer server, StationData.Station route, UUID manifest, Dock preferred) {
        var available = cabins(route);
        for (var cabin : available) if (manifest.equals(cabin.freight)) return cabin.lane;
        int powered = poweredLanes(server, route);
        var candidate = available.stream().filter(c -> c.lane % 2 == 1 && idle(c) && enabled(powered, c))
                .min(java.util.Comparator.comparing(c -> c.dock != preferred)).orElse(null);
        if (candidate == null) return -1;
        candidate.freight = manifest;
        setDirty();
        return candidate.lane;
    }

    public boolean validFreightLane(StationData.Station route, int lane, UUID manifest) {
        if (route == null || manifest == null || lane < 0 || lane >= LANE_COUNT || lane % 2 == 0) return false;
        var lanes = routes.get(route.id);
        return lanes != null && manifest.equals(lanes.get(lane).freight);
    }

    public boolean freightAt(ServerLevel level, StationData.Station route, int lane, UUID manifest, Dock dock) {
        if (!validFreightLane(route, lane, manifest)) return false;
        var cabin = cabins(route).get(lane);
        return cabin.remaining == 0 && cabin.dock == dock
                && level.getGameTime() >= cabin.dockedAt + 60;
    }

    public boolean moveFreight(MinecraftServer server, StationData.Station route, int lane, UUID manifest, Dock from) {
        if (!validFreightLane(route, lane, manifest)) return false;
        var cabin = cabins(route).get(lane);
        return cabin.dock == from && depart(server, route, cabin, null);
    }

    public void releaseFreight(StationData.Station route, int lane, UUID manifest) {
        if (!validFreightLane(route, lane, manifest)) return;
        var cabin = cabins(route).get(lane);
        if (cabin.remaining == 0) {
            cabin.freight = null;
            setDirty();
        }
    }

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

    public static Vec3 driveOffset(int well) {
        return new Vec3(well < 2 ? -58 : 58, 8, well % 2 == 0 ? -58 : 58);
    }

    public static int driveQuarterTurn(int well) {
        return switch (well) { case 0 -> 2; case 1 -> 3; case 2 -> 1; default -> 0; };
    }

    public static Vec3 moduleOffset(boolean heavy, int index) {
        if (heavy) {
            var bay = HEAVY_BAYS.get(index);
            return new Vec3(bay.x, bay.y, bay.z);
        }
        return switch (index) { case 0 -> new Vec3(13, 0, .5); case 1 -> new Vec3(-12, 0, .5); default -> new Vec3(.5, 0, 9); };
    }

    public static int moduleQuarterTurn(boolean heavy, int index) {
        if (heavy) return Math.floorMod(HEAVY_BAYS.get(index).turn / 90, 4);
        return switch (index) { case 0 -> 1; case 1 -> 3; default -> 0; };
    }

    static int[] installedFittings(ServerLevel level, BlockPos datum, boolean ground, boolean heavy) {
        if (ground && !heavy) return new int[0];
        int[] fittings = new int[ground ? 4 : (heavy ? HEAVY_BAYS.size() : 3)];
        for (int i = 0; i < fittings.length; i++) {
            if (ground) {
                var well = driveOffset(i);
                fittings[i] = HeavyElevatorModules.driveTier(level, datum.offset((int) well.x, (int) well.y, (int) well.z));
            } else {
                BlockPos position;
                if (heavy) {
                    var bay = HEAVY_BAYS.get(i);
                    position = datum.offset(bay.controllerX, bay.controllerY, bay.controllerZ);
                } else {
                    position = HeavyElevatorModules.standardIndustrialController(datum, i + 1);
                }
                fittings[i] = HeavyElevatorModules.installedIndustrial(level, heavy, position);
            }
        }
        return fittings;
    }

    public static BlockPos roomOrigin(StationData.Station route, int lane) {
        return route.anchor().offset(512 + 64 * (lane % 4), 0, 512 + 64 * (lane / 4));
    }

    public static BlockPos panelPosition(StationData.Station route, int lane) {
        return roomOrigin(route, lane).offset(0, 2, route.isHeavyElevator() ? -7 : -2);
    }

    public static boolean guestControl(ServerPlayer player, BlockPos pos) {
        return player.level().getBlockState(pos).is(PANEL.get());
    }

    static BlockState panelBlock() { return PANEL.get().defaultBlockState(); }

    public static boolean habitable(ServerLevel level, Player player, StationData.Station route) {
        if (!route.isElevator() || !route.accessible(player.getUUID())) return false;
        var storage = get(level.getServer());
        for (var cabin : storage.cabins(route)) {
            if (cabin.roomBuilt && insideRoom(player, route, cabin.lane)) return true;
        }
        if (route.status != StationData.Status.READY) return false;
        if (route.isHeavyElevator() && !HeavyElevatorConstruction.complete(level, route)) return false;
        return route.energy > 0 && route.oxygen > 0 && route.absorber > 0
                && cn.minerealms.ImmersiveAstra.station.airlock.StationPressure.habitable(level, route, player.getEyePosition());
    }

    private static boolean insideRoom(Player player, StationData.Station route, int lane) {
        var origin = roomOrigin(route,lane);
        int half = route.isHeavyElevator() ? 8 : 1;
        return player.getX() >= origin.getX() - half && player.getX() < origin.getX() + half + (route.isHeavyElevator() ? 0 : 1)
                && player.getZ() >= origin.getZ() - half && player.getZ() < origin.getZ() + half + (route.isHeavyElevator() ? 0 : 1)
                && player.getY() >= origin.getY() + 2 && player.getY() < origin.getY() + (route.isHeavyElevator() ? 22 : 7);
    }

    public static void appendVisuals(ServerPlayer player, CompoundTag packet) {
        var server = player.server;
        var storage = get(server);
        boolean ground = player.level().dimension().equals(Level.OVERWORLD);
        var host = StationService.host(server);
        if (!ground && !player.level().dimension().equals(host)) return;
        var list = new ListTag();
        for (var route : StationData.get(server).elevators()) {
            if (!route.isElevator() || route.elevatorGround() == null
                    || route.status != StationData.Status.READY) continue;
            var viewer = storage.cabins(route).stream()
                    .filter(c -> !ground && c.roomBuilt && route.accessible(player.getUUID()) && insideRoom(player,route,c.lane))
                    .findFirst().orElse(null);
            var vehicle = player.getVehicle() instanceof ElevatorCabinEntity car && car.routeId().equals(route.id) ? car : null;
            var datum = route.anchor();
            Direction facing = Direction.NORTH;
            if (ground) {
                var controller = route.elevatorGround();
                if (vehicle == null && (player.position().subtract(Vec3.atCenterOf(controller)).horizontalDistanceSqr() > 512 * 512
                        || !player.serverLevel().hasChunkAt(controller))) continue;
                if (!(MetaMachine.getMachine(player.serverLevel(),controller) instanceof ElevatorTerminalMachine m)
                        || !m.isFormed()) continue;
                facing = m.getFrontFacing();
                datum = m.layout().groundDatum(controller, facing);
            } else {
                if (!route.accessible(player.getUUID()) || !route.contains(player.getX(),player.getZ())
                        || viewer == null && player.position().subtract(Vec3.atCenterOf(datum)).horizontalDistanceSqr() > 512 * 512) continue;
                var controller = ElevatorTerminalLayout.orbitalController(datum, route.isHeavyElevator());
                if (viewer == null && player.serverLevel().hasChunkAt(controller)
                        && (!(MetaMachine.getMachine(player.serverLevel(), controller) instanceof ElevatorTerminalMachine terminal)
                        || !terminal.isFormed())) continue;
            }
            var data = new CompoundTag();
            data.putLong("Datum",datum.asLong());
            data.putBoolean("Ground",ground);
            data.putBoolean("Heavy",route.isHeavyElevator());
            data.putInt("Facing",vehicle == null ? facing.get2DDataValue() : Math.floorMod(2 - vehicle.turns(ground), 4));
            data.putBoolean("Riding", vehicle != null);
            data.putInt("Viewer",viewer == null ? -1 : viewer.lane);
            if (viewer != null) data.putLong("Room",roomOrigin(route,viewer.lane).asLong());
            data.putIntArray(ground ? "Drives" : "Modules", installedFittings(player.serverLevel(), datum, ground, route.isHeavyElevator()));
            int[] lanes = new int[LANE_COUNT * 3];
            int physical = 0;
            for (var cabin : storage.cabins(route)) {
                int i = cabin.lane * 3;
                lanes[i] = cabin.dock == Dock.ORBIT ? 1 : 0;
                lanes[i + 1] = cabin.remaining;
                lanes[i + 2] = cabin.duration;
                if (cabin.vehicle != null && player.serverLevel().getEntity(cabin.vehicle) instanceof ElevatorCabinEntity)
                    physical |= 1 << cabin.lane;
            }
            data.putInt("Physical", physical);
            data.putIntArray("Lanes",lanes);
            list.add(data);
        }
        packet.put("Elevators",list);
    }

    public static boolean board(ServerPlayer player, ElevatorTerminalMachine terminal, int lane) {
        return board(player, terminal, lane, terminal.getPos());
    }

    private static boolean board(ServerPlayer player, ElevatorTerminalMachine terminal, int lane, BlockPos boardingPoint) {
        var route = terminal.route();
        if (route == null || !terminal.isFormed() || !player.isAlive() || player.isSpectator() || player.isPassenger() || player.level() != terminal.getLevel()
                || player.distanceToSqr(Vec3.atCenterOf(boardingPoint)) > 64
                || !route.accessible(player.getUUID()) || route.status != StationData.Status.READY) return false;
        var server = player.server;
        var storage = get(server);
        var departure = terminal.layout().ground ? Dock.GROUND : Dock.ORBIT;
        int powered = storage.poweredLanes(server, route);
        var id = player.getUUID();
        if (storage.cabins(route).stream().anyMatch(c -> c.passengers.containsKey(id))) return false;
        var selected = storage.cabins(route).stream()
                .filter(c -> passengerLane(c, lane) && c.dock == departure && c.remaining == 0 && c.freight == null
                        && (c.passengers.isEmpty() || c.vehicle != null && c.duration == 0)
                        && hasSeat(route, c, id, departure) && (lane >= 0 || enabled(powered, c)))
                .min(Comparator.<Cabin, Boolean>comparing(c -> !c.bookings.containsKey(id))
                        .thenComparing(c -> c.passengers.isEmpty())).orElse(null);
        if (selected == null) {
            var empty = storage.cabins(route).stream()
                    .filter(c -> passengerLane(c, lane) && c.dock != departure && idle(c)
                            && hasSeat(route, c, id, departure) && enabled(powered, c))
                    .filter(c -> storage.depart(server, route, c, null))
                    .findFirst().orElse(null);
            if (empty == null) return false;
            message(player, "recall", empty.lane + 1);
            return true;
        }
        boolean fresh = selected.vehicle == null;
        ElevatorCabinEntity car;
        if (fresh) {
            var ground = terminal(server, route, Dock.GROUND);
            if (ground == null || terminal(server, route, Dock.ORBIT) == null) return false;
            car = RocketRegistry.ELEVATOR_CABIN.get().create(player.serverLevel());
            if (car == null) return false;
            car.configure(route.id, selected.lane, route.isHeavyElevator(), ground.getFrontFacing().get2DDataValue(),
                    ground.layout().groundDatum(ground.getPos(), ground.getFrontFacing()), route.anchor());
            car.advance(selected.dock == Dock.GROUND ? 0 : ElevatorCabinEntity.LENGTH, false);
        } else if (player.serverLevel().getEntity(selected.vehicle) instanceof ElevatorCabinEntity existing && !existing.isRemoved()) {
            car = existing;
        } else return false;
        var origin = player.position();
        var returnPoint = safeLanding(player.serverLevel(), route, departure, origin, player) ? origin
                : exitAt(player.serverLevel(), route, terminal, car, player);
        if (returnPoint == null || fresh && !player.serverLevel().addFreshEntity(car)) return false;
        if (!player.startRiding(car, true)) {
            if (fresh) car.discard();
            return false;
        }
        int used = 0;
        for (var seat : selected.passengers.values()) used |= 1 << seat.number;
        int seat = Integer.numberOfTrailingZeros(~used);
        selected.vehicle = car.getUUID();
        selected.passengers.put(id, new Seat(seat, player.getGameProfile().getName(), returnPoint));
        selected.bookings.remove(id);
        selected.duration = 0;
        syncCabin(car, selected);
        player.getPersistentData().putUUID(RIDE, route.id);
        storage.setDirty();
        player.closeContainer();
        car.positionRider(player);
        player.connection.teleport(player.getX(), player.getY(), player.getZ(), -car.getYRot(), 0);
        player.fallDistance = 0;
        message(player, "aboard", selected.lane + 1);
        return true;
    }

    private static boolean idle(Cabin cabin) {
        return cabin.remaining == 0 && cabin.passengers.isEmpty() && cabin.vehicle == null && cabin.freight == null;
    }

    private static boolean enabled(int powered, Cabin cabin) { return (powered & (1 << cabin.lane)) != 0; }

    private static boolean passengerLane(Cabin cabin, int requested) {
        return cabin.lane % 2 == 0 && (requested < 0 || cabin.lane == requested);
    }

    private Cabin assigned(StationData.Station route, ElevatorCabinEntity car, UUID pilot) {
        var lanes = routes.get(route.id);
        int lane = car.lane();
        if (lanes == null || lane < 0 || lane >= LANE_COUNT) return null;
        var cabin = lanes.get(lane);
        return car.getUUID().equals(cabin.vehicle) && cabin.passengers.containsKey(pilot) ? cabin : null;
    }

    public static boolean assignedRider(ServerPlayer player) {
        if (!(player.getVehicle() instanceof ElevatorCabinEntity car)) return false;
        var route = StationData.get(player.server).station(car.routeId());
        return route != null && route.isElevator() && get(player.server).assigned(route, car, player.getUUID()) != null;
    }

    void operateVehicle(ServerPlayer player, ElevatorCabinEntity vehicle) {
        var route = StationData.get(player.server).station(vehicle.routeId());
        if (route == null) return;
        var cabin = assigned(route, vehicle, player.getUUID());
        if (cabin == null) return;
        if (!route.accessible(player.getUUID()) && !(cabin.remaining == 0 && cabin.dock == Dock.GROUND)) return;
        if (player.isShiftKeyDown() || cabin.duration > 0 && cabin.remaining == 0) {
            disembark(player, route, cabin);
        } else if (cabin.remaining == 0 && cabin.countdown == 0) {
            cabin.countdown = BOARDING_COUNTDOWN;
            syncCabin(vehicle, cabin);
            setDirty();
        } else if (cabin.remaining > 0) {
            message(player, "remaining", (cabin.remaining + 19) / 20);
        }
    }

    private boolean requestExit(ServerPlayer player) {
        if (!(player.getVehicle() instanceof ElevatorCabinEntity car)) return false;
        var route = StationData.get(player.server).station(car.routeId());
        if (route == null) return false;
        var cabin = assigned(route, car, player.getUUID());
        return cabin != null && disembark(player, route, cabin);
    }

    static boolean boardAtGroundPanel(ServerPlayer player, BlockPos pos) {
        if (!player.level().dimension().equals(Level.OVERWORLD)
                || player.distanceToSqr(Vec3.atCenterOf(pos)) > 64) return false;
        for (var route : StationData.get(player.server).elevators()) {
            var controller = route.elevatorGround();
            if (controller == null || pos.distSqr(controller) > 224 * 224) continue;
            if (!(MetaMachine.getMachine(player.serverLevel(), controller) instanceof ElevatorTerminalMachine machine)) continue;
            for (int lane = 0; lane < LANE_COUNT; lane++) {
                if (ElevatorGroundAccess.panel(machine, lane).equals(pos)) return board(player, machine, lane, pos);
            }
        }
        return false;
    }

    public static boolean dispatch(ServerPlayer player, ElevatorTerminalMachine terminal, int lane) {
        var route = terminal.route();
        if (route == null || !route.owns(player.getUUID()) || player.level() != terminal.getLevel()
                || !terminal.isFormed() || player.distanceToSqr(Vec3.atCenterOf(terminal.getPos())) > 64) return false;
        var storage = get(player.server);
        var dock = terminal.layout().ground ? Dock.GROUND : Dock.ORBIT;
        int powered = storage.poweredLanes(player.server, route);
        return storage.cabins(route).stream().filter(c -> c.lane % 2 == 1 && (lane < 0 || c.lane == lane)
                        && c.dock == dock && idle(c) && enabled(powered, c))
                .anyMatch(c -> storage.depart(player.server, route, c, player));
    }

    private static boolean clearExit(ServerLevel level, Vec3 exit, ServerPlayer player) {
        if (CapsuleSafety.clearExit(level, player, exit, true)) return true;
        var body = player.getBoundingBox().move(exit.subtract(player.position()));
        return CapsuleSafety.clearExit(level, player, exit, false)
                && ElevatorMeshSolids.supportsFootprint(level, body, .35);
    }

    private static boolean vacuumProtected(ServerPlayer player) {
        return cn.minerealms.ImmersiveAstra.lunar.LunarEVA.protectedEntity(player)
                || cn.minerealms.ImmersiveAstra.environment.equipment.HabitatEquipment.oxygenProtected(player);
    }

    private static boolean pressureAvailable(StationData.Station route) {
        return route.energy > 0 && route.oxygen > 0 && route.absorber > 0;
    }

    private static boolean teleport(ServerPlayer player, ServerLevel destination, Vec3 exit, float yaw) {
        StationService.allowSiteTransition(player);
        SpaceTransit.authorized(() -> player.teleportTo(destination, exit.x, exit.y, exit.z, yaw, player.getXRot()));
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        return player.serverLevel() == destination;
    }

    public static boolean operatePanel(ServerPlayer player, BlockPos pos, boolean leave) {
        var server = player.server;
        if (!player.level().dimension().equals(StationService.host(server))
                || player.distanceToSqr(Vec3.atCenterOf(pos)) > 64) return false;
        if (player.getVehicle() instanceof ElevatorCabinEntity car) {
            var data = get(server);
            if (leave) return data.requestExit(player);
            data.operateVehicle(player, car);
            return true;
        }
        var route = StationData.get(server).at(pos.getX(), pos.getZ());
        if (route == null || !route.isElevator() || !route.accessible(player.getUUID())) return false;
        var data = get(server);
        for (var cabin : data.cabins(route)) {
            if (!cabin.roomBuilt || !panelPosition(route, cabin.lane).equals(pos)
                    || !cabin.passengers.containsKey(player.getUUID())) continue;
            return data.disembark(player, route, cabin);
        }
        return false;
    }

    private boolean depart(MinecraftServer server, StationData.Station route, Cabin cabin, ServerPlayer player) {
        if (cabin.remaining > 0) {
            message(player, "remaining", (cabin.remaining + 19) / 20);
            return false;
        }
        if (route.status != StationData.Status.READY || route.elevatorGround() == null) return false;
        if (!cabin.passengers.isEmpty()) {
            if (player == null || !assignedRider(player) || !route.accessible(player.getUUID())) return false;
            var riders = ((ElevatorCabinEntity)player.getVehicle()).getPassengers();
            if (cabin.dock == Dock.GROUND && !pressureAvailable(route)
                    && riders.stream().anyMatch(rider -> !(rider instanceof ServerPlayer crew) || !vacuumProtected(crew))) {
                message(player, "pressure");
                return false;
            }
        }
        var ground = terminal(server, route, Dock.GROUND);
        var orbit = terminal(server, route, Dock.ORBIT);
        if (ground == null || orbit == null || !ground.isFormed() || !orbit.isFormed()) {
            message(player, "structure");
            return false;
        }
        int tier = route.isHeavyElevator() ? heavyDeparture(server.overworld(), route, cabin) : 0;
        if (route.isHeavyElevator() && tier == 0) {
            message(player, "power");
            return false;
        }
        startJourney(route, cabin, tier);
        setDirty();
        message(player, "depart", cabin.lane + 1, dockText(cabin.dock.other()));
        return true;
    }

    private static void startJourney(StationData.Station route, Cabin cabin, int tier) {
        cabin.tier = tier;
        cabin.paidEnergy = tier > 0 ? HEAVY_TRIP_EU : 0;
        cabin.countdown = 0;
        cabin.duration = route.isHeavyElevator() ? HEAVY_TIMES[Math.max(0, tier - 1)] : 500;
        cabin.remaining = cabin.duration;
        cabin.handoffWait = 0;
        cabin.failedHandoff = 0;
        cabin.emergency = false;
    }

    private int heavyDeparture(ServerLevel ground, StationData.Station route, Cabin cabin) {
        return enabled(poweredLanes(ground.getServer(), route), cabin)
                ? HeavyElevatorModules.fundJourney(ground, tractionWell(route, cabin.lane), HEAVY_TRIP_EU) : 0;
    }

    private int poweredLanes(MinecraftServer server, StationData.Station route) {
        if (!route.isHeavyElevator()) return (1 << LANE_COUNT) - 1;
        if (route.elevatorGround() == null) return 0;
        var ground = server.overworld();
        int bestTier = 0;
        int powered = 0;
        for (int lane = 0; lane < LANE_COUNT; lane += 2) {
            var well = tractionWell(route, lane);
            keep(ground, route.id, well);
            // Leave chunk completion to the server. A scan cannot wait for GT's async pattern check.
            if (!tractionLoaded(ground, well)) continue;
            int tier = HeavyElevatorModules.prepareDrive(ground, well);
            bestTier = Math.max(bestTier, tier);
            if (tier > 0 && HeavyElevatorModules.canDrawDriveEnergy(ground, well, HEAVY_TRIP_EU)) powered |= 3 << lane;
        }
        long active = cabins(route).stream().filter(c -> c.remaining > 0).count();
        return active < 2L * bestTier ? powered : 0;
    }

    private static BlockPos tractionWell(StationData.Station route, int index) {
        var datum = ElevatorTerminalLayout.heavyGroundDatum(route.elevatorGround());
        var lane = laneOffset(true, index);
        return datum.offset(Integer.signum(lane.getX()) * 58, 8, Integer.signum(lane.getZ()) * 58);
    }

    private static boolean tractionLoaded(ServerLevel ground, BlockPos well) {
        for (int x = (well.getX() - 15) >> 4; x <= (well.getX() + 15) >> 4; x++)
            for (int z = (well.getZ() - 15) >> 4; z <= (well.getZ() + 15) >> 4; z++)
                if (ground.getChunkSource().getChunkNow(x, z) == null) return false;
        return true;
    }

    private boolean disembark(ServerPlayer player, StationData.Station route, Cabin cabin) {
        if (cabin.remaining != 0) {
            message(player, "locked");
            return false;
        }
        var terminal = terminal(player.server, route, cabin.dock);
        var destination = cabin.dock == Dock.GROUND ? player.server.overworld()
                : player.server.getLevel(StationService.host(player.server));
        if (destination == null || player.serverLevel() != destination) return false;
        var car = player.getVehicle() instanceof ElevatorCabinEntity mounted ? mounted : null;
        if (car != null && car.level() != destination) return false;
        var seat = cabin.passengers.get(player.getUUID());
        if (seat == null) return false;
        Vec3 landing = cabin.duration == 0 && seat.boardingFeet != null
                && safeLanding(destination, route, cabin.dock, seat.boardingFeet, player) ? seat.boardingFeet
                : exitAt(destination, route, terminal, car, player);
        if (landing == null) {
            message(player, "blocked");
            return false;
        }
        if (!teleport(player, destination, landing, player.getYRot())) return false;
        removePassenger(player.server, cabin, player.getUUID(), player);
        player.sendSystemMessage(Component.translatable("ia.lift.trip.platform", cabin.lane + 1)
                .withStyle(style -> style.withColor(0x82ebbe).withUnderlined(true).withClickEvent(
                        new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND,
                                "/ia elevator board"))));
        return true;
    }

    /** Resolve the actual landing rather than assuming the rider can reach the control room. */
    public static boolean boardAtPlatform(ServerPlayer player) {
        if (!player.isAlive() || player.isPassenger() || player.isSpectator()) return false;
        boolean ground = player.level().dimension().equals(Level.OVERWORLD);
        if (!ground && !player.level().dimension().equals(StationService.host(player.server))) return false;
        for (var route : StationData.get(player.server).elevators()) {
            boolean heavy = route.isHeavyElevator();
            var center = ground ? route.elevatorGround() : route.anchor();
            if (center == null || !route.accessible(player.getUUID()) || route.status != StationData.Status.READY
                    || player.position().distanceToSqr(Vec3.atCenterOf(center)) > (heavy ? 224 * 224 : 48 * 48)) continue;
            var terminal = terminal(player.server,route,ground ? Dock.GROUND : Dock.ORBIT);
            if (terminal == null) continue;
            if (player.distanceToSqr(Vec3.atCenterOf(terminal.getPos())) <= 64)
                return board(player,terminal,-1);
            int turns = ground && !heavy ? Math.floorMod(2-terminal.getFrontFacing().get2DDataValue(),4) : 0;
            var datum = ground ? terminal.layout().groundDatum(center,terminal.getFrontFacing()) : center;
            double hub = heavy ? 0 : .5;
            var anchor = Vec3.atLowerCornerOf(datum).add(hub,ground ? heavy ? 30 : 9 : heavy ? -14 : -10,hub);
            for (int lane=0;lane<LANE_COUNT;lane+=2) {
                var track = laneOffset(heavy,lane);
                var step = platformStep(heavy,90 * (podQuarterTurn(heavy,track) + turns));
                var threshold = anchor.add(rotateLane(track,turns)).add(step);
                if (player.position().distanceToSqr(threshold) <= 4*4)
                    return board(player,terminal,lane,BlockPos.containing(threshold));
            }
        }
        return false;
    }

    private static Vec3 platformStep(boolean heavy,float yaw) {
        return new Vec3(0,heavy ? 2 : 0,heavy ? 10.8 : 4.4).yRot((float)Math.toRadians(yaw));
    }

    private static Vec3 exitAt(ServerLevel destination, StationData.Station route, ElevatorTerminalMachine terminal,
                               ElevatorCabinEntity car, ServerPlayer player) {
        Dock dock = destination.dimension().equals(Level.OVERWORLD) ? Dock.GROUND : Dock.ORBIT;
        if (dock == Dock.ORBIT && !pressureAvailable(route) && !vacuumProtected(player)) return null;
        if (car != null) {
            var step = platformStep(route.isHeavyElevator(), car.getYRot());
            Vec3 outside = car.position().add(step);
            if (safeLanding(destination, route, dock, outside, player)) return outside;
        }
        if (terminal == null) return null;
        Direction forward = terminal.getFrontFacing().getOpposite();
        BlockPos first = terminal.getPos().relative(forward, 3).relative(forward.getCounterClockWise(), 2);
        for (BlockPos candidate : BlockPos.spiralAround(first, 5, Direction.EAST, Direction.SOUTH)) {
            Vec3 landing = Vec3.atBottomCenterOf(candidate);
            if (safeLanding(destination, route, dock, landing, player)) return landing;
        }
        return null;
    }

    private static boolean safeLanding(ServerLevel level, StationData.Station route, Dock dock,
                                       Vec3 exit, ServerPlayer player) {
        var box = player.getBoundingBox().move(exit.subtract(player.position()));
        return clearExit(level, exit, player) && level.getEntitiesOfClass(ServerPlayer.class, box,
                other -> other != player && !other.isPassenger()).isEmpty()
                && (dock == Dock.GROUND || route.accessible(player.getUUID())
                && (vacuumProtected(player) || pressureAvailable(route)
                && cn.minerealms.ImmersiveAstra.station.airlock.StationPressure.habitable(level, route, exit.add(0, 1.6, 0))));
    }

    private void removePassenger(MinecraftServer server, Cabin cabin, UUID passenger, ServerPlayer player) {
        if (cabin.passengers.remove(passenger) == null) return;
        if (player != null) player.getPersistentData().remove(RIDE);
        var car = physicalCabin(server, cabin);
        if (cabin.passengers.isEmpty()) {
            if (car != null) {
                cabin.dock = car.ground() ? Dock.GROUND : Dock.ORBIT;
                car.discard();
            }
            cabin.vehicle = null;
            cabin.duration = 0;
            cabin.remaining = 0;
            cabin.countdown = 0;
            cabin.handoffWait = 0;
            cabin.failedHandoff = 0;
            cabin.paidEnergy = 0;
            cabin.emergency = false;
        } else if (car != null) syncCabin(car, cabin);
        setDirty();
    }

    private static ElevatorCabinEntity physicalCabin(MinecraftServer server, Cabin cabin) {
        if (cabin.vehicle == null) return null;
        for (var level : server.getAllLevels())
            if (level.getEntity(cabin.vehicle) instanceof ElevatorCabinEntity car && !car.isRemoved()) return car;
        return null;
    }

    private static void syncCabin(ElevatorCabinEntity car, Cabin cabin) {
        var positions = new HashMap<UUID, Integer>();
        cabin.passengers.forEach((id, seat) -> positions.put(id, seat.number));
        car.setSeats(positions);
        car.timing(cabin.countdown, cabin.duration);
    }

    private static boolean reattach(ServerPlayer player, Cabin cabin) {
        if (cabin.vehicle == null || player.isPassenger()
                || !(player.serverLevel().getEntity(cabin.vehicle) instanceof ElevatorCabinEntity car)
                || car.isRemoved() || player.distanceToSqr(car) >= 256 || !player.startRiding(car, true)) return false;
        syncCabin(car, cabin);
        car.positionRider(player);
        return true;
    }

    private static ElevatorTerminalMachine terminal(MinecraftServer server, StationData.Station route, Dock side) {
        var level = side == Dock.GROUND ? server.overworld() : server.getLevel(StationService.host(server));
        var pos = side == Dock.GROUND ? route.elevatorGround()
                : ElevatorTerminalLayout.orbitalController(route.anchor(), route.isHeavyElevator());
        if (level == null || pos == null) return null;
        keep(level, route.id, pos);
        level.getChunkAt(pos);
        if (!(MetaMachine.getMachine(level, pos) instanceof ElevatorTerminalMachine machine)
                || machine.layout().heavy != route.isHeavyElevator()) return null;
        loadStructureChunks(level, pos, route.isHeavyElevator() ? 1 : 2);
        if (!machine.isFormed()) ElevatorFormation.tryForm(machine);
        return machine;
    }

    private static void loadStructureChunks(ServerLevel level, BlockPos pos, int radius) {
        int centerX = pos.getX() >> 4;
        int centerZ = pos.getZ() >> 4;
        for (int x = centerX - radius; x <= centerX + radius; x++) {
            for (int z = centerZ - radius; z <= centerZ + radius; z++) {
                if (!level.hasChunk(x, z)) level.getChunk(x, z);
            }
        }
    }

    static void keep(ServerLevel level, UUID route, BlockPos pos) {
        level.getChunkSource().addRegionTicket(STATION_TICKET, new ChunkPos(pos), 3, route);
        level.resetEmptyTime();
    }

    private static Component dockText(Dock dock) {
        return Component.translatable(dock == Dock.GROUND ? "ia.lift.trip.ground" : "ia.lift.trip.orbit");
    }

    private static void message(ServerPlayer player, String key, Object... args) {
        if (player != null) player.displayClientMessage(Component.translatable("ia.lift.trip." + key, args), true);
    }

    private static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (event.getServer().getTickCount() % 5 == 0) ElevatorMeshSolids.update(event.getServer());
        var server = event.getServer();
        var storage = get(server);
        var stations = StationData.get(server);
        for (var entry : storage.routes.entrySet()) {
            var route = stations.station(entry.getKey());
            for (var cabin : entry.getValue()) {
                long now = server.overworld().getGameTime();
                if (cabin.bookings.entrySet().removeIf(booking -> booking.getValue().expires() <= now
                        || route == null || !route.accessible(booking.getKey()))) storage.setDirty();
                storage.recoverEnergy(server, route, cabin, now);
                if (!cabin.passengers.isEmpty()) storage.tickRider(server, route, cabin);
                else if (cabin.remaining > 0) storage.advance(server, route, cabin, null, null);
                else if (route != null && now % 20 == 0 && idle(cabin) && cabin.bookings.values().stream()
                        .anyMatch(booking -> booking.dock() != cabin.dock)
                        && enabled(storage.poweredLanes(server, route), cabin)) storage.depart(server, route, cabin, null);
            }
        }
    }

    private static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.getPersistentData().hasUUID(RIDE)) return;
        var data = get(player.server);
        var id = player.getPersistentData().getUUID(RIDE);
        var route = StationData.get(player.server).station(id);
        if (route != null && assignedRider(player)) return;
        var cabin = data.routes.getOrDefault(id, List.of()).stream()
                .filter(c -> c.passengers.containsKey(player.getUUID())).findFirst().orElse(null);
        if (cabin != null && reattach(player, cabin)) return;
        if (data.recoverToGround(player, route) && cabin != null)
            data.removePassenger(player.server, cabin, player.getUUID(), player);
    }

    private static ServerPlayer rider(MinecraftServer server, UUID id) {
        var online = server.getPlayerList().getPlayer(id);
        if (online != null) return online;
        var ground = server.overworld().getPlayerByUUID(id);
        if (ground instanceof ServerPlayer player) return player;
        var orbit = server.getLevel(StationService.host(server));
        return orbit != null && orbit.getPlayerByUUID(id) instanceof ServerPlayer player ? player : null;
    }

    private void tickRider(MinecraftServer server, StationData.Station route, Cabin cabin) {
        var car = physicalCabin(server, cabin);
        var mounted = new ArrayList<ServerPlayer>();
        for (UUID id : List.copyOf(cabin.passengers.keySet())) {
            var seat = cabin.passengers.get(id);
            var player = rider(server, id);
            if (player == null || player.hasDisconnected()) {
                if (++seat.absent >= RECONNECT_WAIT) removePassenger(server, cabin, id, null);
            } else if (!player.isAlive()) {
                removePassenger(server, cabin, id, player);
            } else if (player.getVehicle() == car && car != null) {
                seat.absent = 0;
                mounted.add(player);
            } else if (reattach(player, cabin)) {
                seat.absent = 0;
                mounted.add(player);
            } else if (!(cabin.roomBuilt && cabin.vehicle == null && cabin.remaining == 0
                    && route != null && insideRoom(player, route, cabin.lane))) {
                if (++seat.absent >= 5 && seat.absent % 5 == 0) {
                    if (recoverToGround(player, route)) removePassenger(server, cabin, id, player);
                    else if (seat.absent % 40 == 5 && !player.isPassenger())
                        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                                net.minecraft.world.effect.MobEffects.SLOW_FALLING, 100, 0, false, false));
                }
            }
        }
        if (mounted.isEmpty() || car == null) return;
        mounted.sort(Comparator.comparingInt(player -> cabin.passengers.get(player.getUUID()).number));
        ServerPlayer pilot = mounted.get(0);
        syncCabin(car, cabin);
        if (route == null || route.elevatorGround() == null) {
            for (var player : mounted)
                if (recoverToGround(player, route)) removePassenger(server, cabin, player.getUUID(), player);
            return;
        }

        boolean damaged = route.status != StationData.Status.READY;
        boolean unavailable = mounted.stream().anyMatch(player -> !route.accessible(player.getUUID())
                || !pressureAvailable(route) && !vacuumProtected(player));
        if (damaged || unavailable) {
            if (cabin.remaining == 0 && cabin.dock == Dock.GROUND) {
                for (var player : mounted) {
                    if (!damaged && route.accessible(player.getUUID())) continue;
                    if (!disembark(player, route, cabin) && recoverToGround(player, route))
                        removePassenger(server, cabin, player.getUUID(), player);
                }
                cabin.countdown = 0;
                syncCabin(car, cabin);
                return;
            }
            if (!cabin.emergency) emergencyReturn(pilot, route, cabin, car);
        }

        if (cabin.remaining == 0) {
            if (cabin.duration != 0) return;
            if (cabin.countdown == 0 && cabin.automatic) cabin.countdown = BOARDING_COUNTDOWN;
            if (cabin.countdown > 0) {
                // The boarding scan's ticket can expire while the pilot waits on the orbital deck.
                // Warm only this drive during door closure and let the ticket expire after launch.
                if (route.isHeavyElevator() && (cabin.countdown % 20 == 0 || cabin.countdown == 1)) {
                    var ground = server.overworld();
                    var well = tractionWell(route, cabin.lane);
                    keep(ground, route.id, well);
                    if (cabin.countdown == 1 && !tractionLoaded(ground, well)) loadStructureChunks(ground, well, 1);
                }
                if (--cabin.countdown == 0 && depart(server, route, cabin, pilot)) car.advance(up(cabin), true);
                syncCabin(car, cabin);
                setDirty();
            }
            return;
        }

        boolean destinationGround = cabin.dock.other() == Dock.GROUND;
        double distance = up(cabin);
        if (car.ground() != destinationGround) {
            var destination = destinationGround ? server.overworld() : server.getLevel(StationService.host(server));
            if (destination != null && car.nearHandoff(distance) && server.getTickCount() % 20 == 0)
                keep(destination, route.id, BlockPos.containing(car.positionAt(distance, destinationGround)));
            boolean passedSeam = car.requiresTransfer(distance, destinationGround);
            if (car.transferHeld() || passedSeam) {
                boolean prepared = !car.serverCrossing() && FlightTransferCoordinator.crewReady(mounted,car,destination);
                if (!car.serverCrossing() && !prepared) {
                    if (mounted.stream().allMatch(IntegrationService::ready) && ++cabin.handoffWait < HANDOFF_WAIT) return;
                    for(var member:mounted)
                        FlightTransferCoordinator.abort(member.getUUID(), "elevator using server handoff", server.getTickCount());
                    car.useServerCrossing();
                }
                if (passedSeam) {
                    var next = cabin.failedHandoff++ % 10 == 0 && destination != null
                            ? transferCabin(mounted, car, destination, distance, prepared) : null;
                    if (next == null) {
                        if (cabin.failedHandoff >= RESCUE_WAIT) {
                            if (car.ground()) emergencyReturn(pilot, route, cabin, car);
                            else {
                                cabin.failedHandoff = 0;
                                for (var player : mounted) {
                                    if (recoverToGround(player, route)) removePassenger(server, cabin, player.getUUID(), player);
                                    else message(player, "retry");
                                }
                            }
                        }
                        return;
                    }
                    car = next;
                    mounted.removeIf(player -> player.getVehicle() != next);
                    cabin.failedHandoff = 0;
                }
            }
        }
        if (cabin.remaining == 1 && car.ground() != destinationGround) return;
        boolean arrived = cabin.remaining == 1;
        advance(server, route, cabin, car, null);
        if (arrived) for (var player : mounted) message(player, "arrive", dockText(cabin.dock));
    }

    private static ElevatorCabinEntity transferCabin(List<ServerPlayer> players, ElevatorCabinEntity original,
                                                     ServerLevel destination, double distance, boolean prepared) {
        var pos = original.positionAt(distance, destination.dimension().equals(Level.OVERWORLD));
        if (!destination.getWorldBorder().isWithinBounds(BlockPos.containing(pos))) return null;
        keep(destination, original.routeId(), BlockPos.containing(pos));
        destination.getChunkAt(BlockPos.containing(pos));
        if (destination.getEntity(original.getUUID()) != null
                || !net.minecraftforge.common.ForgeHooks.onTravelToDimension(original, destination.dimension())) return null;
        var next = RocketRegistry.ELEVATOR_CABIN.get().create(destination);
        if (next == null) return null;
        next.restoreFrom(original);
        next.advance(distance, true);
        next.setDeltaMovement(original.getDeltaMovement());
        next.setOldPosAndRot();
        for (var player : players) {
            var seat = pos.add(next.riderOffset(next.getYRot(), player.getUUID()));
            if (!destination.noCollision(player, player.getBoundingBox().move(seat.subtract(player.position())))) return null;
            if (players.size() > 1 && !net.minecraftforge.common.ForgeHooks.onTravelToDimension(player, destination.dimension())) return null;
        }
        if (!destination.addFreshEntity(next)) return null;

        if(prepared){
            if(!FlightTransferCoordinator.crewReady(players,original,destination)){
                next.discard();
                return null;
            }
            for(var player:players){
                var seat=pos.add(next.riderOffset(next.getYRot(),player.getUUID()));
                FlightTransferCoordinator.commitCabinSeat(player,next,seat,player.getYRot()-original.handoffRotation());
            }
        }
        var advanced = new ArrayList<ServerPlayer>();
        for (var player : players) {
            var seat = pos.add(next.riderOffset(next.getYRot(), player.getUUID()));
            if (moveAcross(player, destination, seat, player.getYRot() - original.handoffRotation())
                    && player.startRiding(next, true)) {
                advanced.add(player);
                next.positionRider(player);
            }
        }
        if (advanced.size() != players.size() && original.level() instanceof ServerLevel source) {
            if(prepared){
                for(var member:players)FlightTransferCoordinator.abort(member.getUUID(),"cabin transfer vetoed",source.getServer().getTickCount());
                original.useServerCrossing();
            }
            // If another handler vetoed a rider after the preflight, try to keep the party together at the source seam.
            advanced.removeIf(player -> {
                var feet = original.position().add(original.riderOffset(original.getYRot(), player.getUUID()));
                return moveAcross(player, source, feet, player.getYRot() + original.handoffRotation())
                        && player.startRiding(original, true);
            });
            if (advanced.isEmpty()) {
                next.discard();
                for (var player : players)
                    if (player.level() == source && !player.isPassenger()) player.startRiding(original, true);
                return null;
            }
            for (var player : players)
                if (!advanced.contains(player) && player.getVehicle() == original)
                    SpaceTransit.authorized(player::stopRiding);
        }
        original.discard();
        for (var player : advanced) {
            player.fallDistance = 0;
            player.setDeltaMovement(Vec3.ZERO);
            player.connection.send(next.getAddEntityPacket());
            var pose = next.getEntityData().getNonDefaultValues();
            if (pose != null) player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket(next.getId(), pose));
            player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetPassengersPacket(next));
        }
        return next;
    }

    private static boolean moveAcross(ServerPlayer player, ServerLevel destination, Vec3 point, float yaw) {
        StationService.allowSiteTransition(player);
        try {
            SpaceTransit.authorized(() -> player.teleportTo(destination, point.x, point.y, point.z, yaw, player.getXRot()));
        } catch (RuntimeException exception) {
            LogUtils.getLogger().error("Elevator transfer could not move passenger {}", player.getUUID(), exception);
        }
        return player.serverLevel() == destination;
    }

    private void emergencyReturn(ServerPlayer player, StationData.Station route, Cabin cabin, ElevatorCabinEntity car) {
        if (cabin.remaining == 0) startJourney(route, cabin, 0);
        if (cabin.dock == Dock.GROUND) {
            // Smoothstep is symmetric. Swapping origin and elapsed time preserves the current cabin position.
            cabin.remaining = Math.max(1, cabin.duration - cabin.remaining);
            cabin.dock = Dock.ORBIT;
        }
        cabin.emergency = true;
        cabin.paidEnergy = 0;
        cabin.handoffWait = 0;
        cabin.failedHandoff = 0;
        FlightTransferCoordinator.abort(player.getUUID(), "elevator emergency return", player.server.getTickCount());
        car.useServerCrossing();
        setDirty();
        message(player, "return");
    }

    private boolean recoverToGround(ServerPlayer player, StationData.Station route) {
        var ground = player.server.overworld();
        Vec3 landing = null;
        if (route != null) {
            var terminal = terminal(player.server, route, Dock.GROUND);
            if (terminal != null) landing = exitAt(ground, route, terminal, null, player);
        }
        if (landing == null) {
            var spawn = ground.getSharedSpawnPos();
            ground.getChunkAt(spawn);
            for (BlockPos column : BlockPos.spiralAround(spawn, 8, Direction.EAST, Direction.SOUTH)) {
                if (!ground.hasChunkAt(column)) continue;
                var feet = Vec3.atBottomCenterOf(ground.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column));
                if (clearExit(ground, feet, player)) { landing = feet; break; }
            }
        }
        if (landing == null) return false;
        Entity vehicle = player.getVehicle();
        if (!teleport(player, ground, landing, player.getYRot())) {
            if (vehicle instanceof ElevatorCabinEntity car && !player.isPassenger()) player.startRiding(car, true);
            return false;
        }
        player.getPersistentData().remove(RIDE);
        message(player, "recovered");
        return true;
    }

    private void advance(MinecraftServer server, StationData.Station route, Cabin cabin, ElevatorCabinEntity car, ServerPlayer player) {
        cabin.remaining--;
        if (car != null) car.advance(up(cabin), cabin.remaining > 0);
        if (cabin.remaining == 0) {
            cabin.dock = cabin.dock.other();
            cabin.dockedAt = server.overworld().getGameTime();
            if (cabin.dock == Dock.GROUND && !cabin.emergency && cabin.tier > 0 && cabin.paidEnergy > 0) {
                cabin.recovery += cabin.paidEnergy * HEAVY_RECOVERY[cabin.tier - 1] / 100;
                cabin.recoveryExpires = cabin.dockedAt + 200;
                recoverEnergy(server, route, cabin, cabin.dockedAt);
            }
            cabin.paidEnergy = 0;
            message(player, "arrive", dockText(cabin.dock));
        }
        setDirty();
    }

    private void recoverEnergy(MinecraftServer server, StationData.Station route, Cabin cabin, long now) {
        if (cabin.recovery <= 0) return;
        if (route != null && route.isHeavyElevator() && route.elevatorGround() != null && now <= cabin.recoveryExpires) {
            if (now % 20 != 0) return;
            var well = tractionWell(route, cabin.lane);
            var ground = server.overworld();
            keep(ground, route.id, well);
            if (!tractionLoaded(ground, well) || HeavyElevatorModules.prepareDrive(ground, well) == 0
                    || HeavyElevatorModules.recoverJourneyEnergy(ground, well, cabin.recovery) < 0) return;
        }
        cabin.recovery = 0;
        setDirty();
    }

    private static double up(Cabin cabin) {
        double time = 1 - (double)cabin.remaining / Math.max(1, cabin.duration);
        double progress = time * time * (3 - 2 * time);
        return ElevatorCabinEntity.LENGTH * (cabin.dock == Dock.GROUND ? progress : 1 - progress);
    }

    private static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("ia").then(Commands.literal("elevator")
                .then(Commands.literal("board").executes(ctx -> {
                    var player = ctx.getSource().getPlayerOrException();
                    if (boardAtPlatform(player)) return 1;
                    message(player,"unavailable");
                    return 0;
                }))
                .then(Commands.literal("exit").executes(ctx -> {
                    var player = ctx.getSource().getPlayerOrException();
                    return get(player.server).requestExit(player) ? 1 : 0;
                }))
                .then(Commands.literal("invite").then(Commands.argument("player", EntityArgument.player())
                        .executes(ctx -> setAccess(ctx.getSource().getPlayerOrException(),
                                EntityArgument.getPlayer(ctx,"player"),true))))
                .then(Commands.literal("revoke").then(Commands.argument("player", EntityArgument.player())
                        .executes(ctx -> setAccess(ctx.getSource().getPlayerOrException(),
                                EntityArgument.getPlayer(ctx,"player"),false))))));
    }

    private static int setAccess(ServerPlayer owner, ServerPlayer guest, boolean allow) {
        var stations = StationData.get(owner.server);
        var route = StationService.current(owner);
        if (owner.level().dimension().equals(Level.OVERWORLD)) {
            route = stations.owned(owner.getUUID()).stream().filter(s -> s.elevatorGround() != null
                    && owner.distanceToSqr(Vec3.atCenterOf(s.elevatorGround())) < 64)
                    .findFirst().orElse(null);
        }
        if (route == null || !stations.setElevatorAccess(route,owner.getUUID(),guest.getUUID(),allow)) return 0;
        cn.minerealms.ImmersiveAstra.station.StationVisibility.publish(owner.server);
        message(owner, allow ? "grant" : "revoke");
        return 1;
    }

    private static ElevatorTrips load(CompoundTag tag) {
        var data = new ElevatorTrips();
        for (Tag object : tag.getList("Routes", Tag.TAG_COMPOUND)) {
            var route = (CompoundTag) object;
            var cabins = newCabins();
            for (Tag saved : route.getList("Cabins", Tag.TAG_COMPOUND)) {
                var cabin = (CompoundTag) saved;
                int lane = cabin.getInt("Lane");
                if (lane < 0 || lane >= LANE_COUNT) continue;
                var state = cabins.get(lane);
                state.dock = cabin.getBoolean("Orbit") ? Dock.ORBIT : Dock.GROUND;
                state.vehicle = cabin.hasUUID("Vehicle") ? cabin.getUUID("Vehicle") : null;
                state.countdown = Math.max(0, Math.min(BOARDING_COUNTDOWN, cabin.getInt("Countdown")));
                state.automatic = cabin.getBoolean("Automatic");
                state.tier = Math.max(0, Math.min(4, cabin.getInt("TractionTier")));
                state.paidEnergy = Math.max(0, Math.min(HEAVY_TRIP_EU, cabin.getLong("PaidEnergy")));
                state.recovery = Math.max(0, Math.min(HEAVY_TRIP_EU, cabin.getLong("Recovery")));
                state.recoveryExpires = cabin.getLong("RecoveryExpires");
                int taken = 0;
                for (Tag value : cabin.getList("Passengers", Tag.TAG_COMPOUND)) {
                    var seat = (CompoundTag)value;
                    int index = seat.getInt("Seat");
                    if (!seat.hasUUID("Player") || index < 0 || index >= 4 || (taken & (1 << index)) != 0) continue;
                    if (state.passengers.putIfAbsent(seat.getUUID("Player"),
                            new Seat(index, seat.getString("Name"), readFeet(seat))) == null) taken |= 1 << index;
                }
                if (state.passengers.isEmpty() && cabin.hasUUID("Pilot"))
                    state.passengers.put(cabin.getUUID("Pilot"), new Seat(0, "", readFeet(cabin)));
                if (state.passengers.isEmpty()) state.vehicle = null;
                for (Tag value : cabin.getList("Bookings", Tag.TAG_COMPOUND)) {
                    var booking = (CompoundTag)value;
                    if (booking.hasUUID("Player") && state.bookings.size() < 4)
                        state.bookings.put(booking.getUUID("Player"),
                                new Booking(booking.getBoolean("Orbit") ? Dock.ORBIT : Dock.GROUND, booking.getLong("Expires")));
                }
                state.freight = lane % 2 == 1 && cabin.hasUUID("Freight") ? cabin.getUUID("Freight") : null;
                state.dockedAt = cabin.getLong("DockedAt");
                state.roomBuilt = cabin.getBoolean("Room");
                state.emergency = cabin.getBoolean("Emergency");
                state.duration = Math.max(0, cabin.getInt("Duration"));
                state.remaining = Math.max(0, Math.min(state.duration, cabin.getInt("Remaining")));
            }
            data.routes.put(route.getUUID("Route"), cabins);
        }
        return data;
    }

    private static Vec3 readFeet(CompoundTag entry) {
        if (!(entry.contains("EntryX") && entry.contains("EntryY") && entry.contains("EntryZ"))) return null;
        var feet = new Vec3(entry.getDouble("EntryX"), entry.getDouble("EntryY"), entry.getDouble("EntryZ"));
        return Double.isFinite(feet.lengthSqr()) ? feet : null;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        var all = new ListTag();
        routes.forEach((id, cabins) -> {
            var route = new CompoundTag();
            route.putUUID("Route", id);
            var list = new ListTag();
            for (var cabin : cabins) {
                var entry = new CompoundTag();
                entry.putInt("Lane", cabin.lane);
                entry.putBoolean("Orbit", cabin.dock == Dock.ORBIT);
                entry.putBoolean("Room", cabin.roomBuilt);
                entry.putInt("Duration", cabin.duration);
                entry.putInt("Remaining", cabin.remaining);
                if (cabin.emergency) entry.putBoolean("Emergency", true);
                if (cabin.countdown > 0) entry.putInt("Countdown", cabin.countdown);
                if (cabin.automatic) entry.putBoolean("Automatic", true);
                if (cabin.tier > 0) entry.putInt("TractionTier", cabin.tier);
                if (cabin.paidEnergy > 0) entry.putLong("PaidEnergy", cabin.paidEnergy);
                if (cabin.recovery > 0) {
                    entry.putLong("Recovery", cabin.recovery);
                    entry.putLong("RecoveryExpires", cabin.recoveryExpires);
                }
                var passengers = new ListTag();
                cabin.passengers.forEach((rider, seat) -> {
                    var data = new CompoundTag();
                    data.putUUID("Player", rider);
                    data.putInt("Seat", seat.number);
                    data.putString("Name", seat.name);
                    if (seat.boardingFeet != null) {
                        data.putDouble("EntryX", seat.boardingFeet.x);
                        data.putDouble("EntryY", seat.boardingFeet.y);
                        data.putDouble("EntryZ", seat.boardingFeet.z);
                    }
                    passengers.add(data);
                });
                entry.put("Passengers", passengers);
                var bookings = new ListTag();
                cabin.bookings.forEach((rider, booking) -> {
                    var data = new CompoundTag();
                    data.putUUID("Player", rider);
                    data.putBoolean("Orbit", booking.dock() == Dock.ORBIT);
                    data.putLong("Expires", booking.expires());
                    bookings.add(data);
                });
                entry.put("Bookings", bookings);
                if (cabin.vehicle != null) entry.putUUID("Vehicle", cabin.vehicle);
                if (cabin.freight != null) entry.putUUID("Freight", cabin.freight);
                if (cabin.dockedAt != 0) entry.putLong("DockedAt", cabin.dockedAt);
                list.add(entry);
            }
            route.put("Cabins", list);
            all.add(route);
        });
        tag.put("Routes", all);
        return tag;
    }

    private static final class CabinPanel extends Block {
        CabinPanel() { super(BlockBehaviour.Properties.of().strength(5, 6).requiresCorrectToolForDrops().sound(SoundType.METAL).lightLevel(state -> 9)); }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                     InteractionHand hand, BlockHitResult hit) {
            if (player instanceof ServerPlayer serverPlayer) {
                if (level.dimension().equals(Level.OVERWORLD)) {
                    if (!boardAtGroundPanel(serverPlayer, pos)) message(serverPlayer, "unavailable");
                } else {
                    operatePanel(serverPlayer, pos, player.isShiftKeyDown());
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
