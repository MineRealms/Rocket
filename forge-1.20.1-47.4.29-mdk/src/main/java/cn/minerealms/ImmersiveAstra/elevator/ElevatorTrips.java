package cn.minerealms.ImmersiveAstra.elevator;

import cn.minerealms.ImmersiveAstra.ExampleMod;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Persistent lane scheduling for passenger cabins and freight. */
public final class ElevatorTrips extends SavedData {
    private static final int LANE_COUNT = 8;
    private static final long HEAVY_TRIP_EU = 16_777_216;
    private static final TicketType<UUID> STATION_TICKET =
            TicketType.create("astra_elevator_station", Comparator.<UUID>naturalOrder(), 80);
    private static final RegistryObject<Block> PANEL = ExampleMod.BLOCKS.register("elevator_cabin_panel",
            CabinPanel::new);
    public static final RegistryObject<Item> PANEL_ITEM = ExampleMod.ITEMS.register("elevator_cabin_panel",
            () -> new BlockItem(PANEL.get(), new Item.Properties()));
    private static final List<BlockPos> HEAVY_LANES = List.of(
            new BlockPos(41, 0, 17), new BlockPos(17, 0, 41), new BlockPos(-17, 0, 41),
            new BlockPos(-41, 0, 17), new BlockPos(-41, 0, -17), new BlockPos(-17, 0, -41),
            new BlockPos(17, 0, -41), new BlockPos(41, 0, -17));

    public enum Dock { GROUND, ORBIT;
        Dock other() { return this == GROUND ? ORBIT : GROUND; }
    }

    private static final class Cabin {
        final int lane;
        Dock dock;
        UUID pilot;
        UUID vehicle;
        UUID freight;
        long dockedAt;
        boolean roomBuilt;
        int remaining;
        int duration;

        Cabin(int lane) {
            this.lane = lane;
            dock = lane % 2 == 0 ? Dock.GROUND : Dock.ORBIT;
        }
    }

    public record CabinView(int lane, Dock departure, int remaining, int duration, boolean roomBuilt) {}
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
    }

    private static void onMount(net.minecraftforge.event.entity.EntityMountEvent event) {
        if (event.isDismounting() && event.getEntityMounting() instanceof Player player && player.isAlive()
                && event.getEntityBeingMounted() instanceof ElevatorCabinEntity
                && !cn.minerealms.ImmersiveAstra.lunar.SpaceTransit.internal()) event.setCanceled(true);
    }

    public static ElevatorTrips get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(ElevatorTrips::load, ElevatorTrips::new, "immersiveastra_elevator_trips");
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

    public int reserveFreight(StationData.Station route, UUID manifest, Dock preferred) {
        var available = cabins(route);
        for (var cabin : available) if (manifest.equals(cabin.freight)) return cabin.lane;
        var candidate = available.stream().filter(c -> c.lane % 2 == 1 && c.freight == null && c.pilot == null && c.remaining == 0)
                .min(java.util.Comparator.comparing(c -> c.dock != preferred)).orElse(null);
        if (candidate == null) return -1;
        candidate.freight = manifest;
        setDirty();
        return candidate.lane;
    }

    public boolean freightAt(ServerLevel level, StationData.Station route, int lane, UUID manifest, Dock dock) {
        var cabin = cabins(route).get(lane);
        return manifest.equals(cabin.freight) && cabin.remaining == 0 && cabin.dock == dock
                && level.getGameTime() >= cabin.dockedAt + 60;
    }

    public boolean moveFreight(MinecraftServer server, StationData.Station route, int lane, UUID manifest, Dock from) {
        var cabin = cabins(route).get(lane);
        return manifest.equals(cabin.freight) && cabin.dock == from && depart(server, route, cabin, null);
    }

    public void releaseFreight(StationData.Station route, int lane, UUID manifest) {
        var cabin = cabins(route).get(lane);
        if (manifest.equals(cabin.freight) && cabin.remaining == 0) {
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
        for (var route : StationData.get(server).all()) {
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
        if (route == null || !terminal.isFormed() || player.isPassenger() || player.level() != terminal.getLevel()
                || player.distanceToSqr(Vec3.atCenterOf(boardingPoint)) > 64
                || !route.accessible(player.getUUID()) || route.status != StationData.Status.READY) return false;
        var server = player.server;
        var storage = get(server);
        var departure = terminal.layout().ground ? Dock.GROUND : Dock.ORBIT;
        var selected = storage.cabins(route).stream()
                .filter(c -> (lane < 0 || c.lane == lane) && c.dock == departure && c.remaining == 0
                        && c.freight == null && (c.pilot == null || c.pilot.equals(player.getUUID())))
                .findFirst().orElse(null);
        if (selected == null || storage.cabins(route).stream().anyMatch(c -> c.remaining > 0 && player.getUUID().equals(c.pilot))) {
            return false;
        }
        var ground = terminal(server, route, Dock.GROUND);
        if (ground == null || terminal(server, route, Dock.ORBIT) == null) return false;
        var car = cn.minerealms.ImmersiveAstra.rocket.RocketRegistry.ELEVATOR_CABIN.get().create(player.serverLevel());
        if (car == null) return false;
        car.configure(route.id, selected.lane, route.isHeavyElevator(), ground.getFrontFacing().get2DDataValue(),
                ground.layout().groundDatum(ground.getPos(), ground.getFrontFacing()), route.anchor());
        car.advance(selected.dock == Dock.GROUND ? 0 : ElevatorCabinEntity.LENGTH, false);
        if (!player.serverLevel().addFreshEntity(car)) return false;
        if (!player.startRiding(car, true)) {
            car.discard();
            return false;
        }
        for (var cabin : storage.cabins(route)) {
            if (cabin != selected && player.getUUID().equals(cabin.pilot)) cabin.pilot = null;
        }
        selected.vehicle = car.getUUID();
        selected.pilot = player.getUUID();
        selected.duration = 0;
        storage.setDirty();
        player.closeContainer();
        car.positionRider(player);
        player.connection.teleport(player.getX(), player.getY(), player.getZ(), -car.getYRot(), 0);
        player.fallDistance = 0;
        message(player, "乘舱 " + (selected.lane + 1) + "。按 R 或右键操作发车，到站后再次操作出舱。");
        return true;
    }

    void operateVehicle(ServerPlayer player, ElevatorCabinEntity vehicle) {
        var route = StationData.get(player.server).station(vehicle.routeId());
        if (route == null || !route.accessible(player.getUUID())) return;
        var cabin = cabins(route).get(vehicle.lane());
        if (!vehicle.getUUID().equals(cabin.vehicle) || !player.getUUID().equals(cabin.pilot)) return;
        if (cabin.duration > 0 && cabin.remaining == 0) disembark(player, route, cabin);
        else if (depart(player.server, route, cabin, player)) vehicle.advance(up(cabin), true);
    }

    private static boolean boardAtGroundPanel(ServerPlayer player, BlockPos pos) {
        if (!player.level().dimension().equals(Level.OVERWORLD)
                || player.distanceToSqr(Vec3.atCenterOf(pos)) > 64) return false;
        for (var route : StationData.get(player.server).all()) {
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
        return storage.cabins(route).stream().filter(c -> (lane < 0 || c.lane == lane)
                        && c.dock == dock && c.remaining == 0 && c.pilot == null && c.freight == null)
                .findFirst().map(c -> storage.depart(player.server, route, c, player)).orElse(false);
    }

    private static boolean free(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                && !level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty();
    }

    private static void teleport(ServerPlayer player, ServerLevel level, BlockPos pos) {
        player.teleportTo(level, pos.getX() + .5, pos.getY(), pos.getZ() + .5, player.getYRot(), player.getXRot());
        player.fallDistance = 0;
    }

    public static boolean operatePanel(ServerPlayer player, BlockPos pos, boolean leave) {
        var server = player.server;
        if (!player.level().dimension().equals(StationService.host(server))) return false;
        var route = StationData.get(server).at(pos.getX(), pos.getZ());
        if (route == null || !route.isElevator() || !route.accessible(player.getUUID())) return false;
        var data = get(server);
        for (var cabin : data.cabins(route)) {
            if (!cabin.roomBuilt || !panelPosition(route, cabin.lane).equals(pos)
                    || !player.getUUID().equals(cabin.pilot)) continue;
            return leave || cabin.duration > 0 && cabin.remaining == 0
                    ? data.disembark(player, route, cabin) : data.depart(server, route, cabin, player);
        }
        return false;
    }

    private boolean depart(MinecraftServer server, StationData.Station route, Cabin cabin, ServerPlayer player) {
        if (cabin.remaining > 0) {
            message(player, "行程中，剩余 " + ((cabin.remaining + 19) / 20) + " 秒");
            return false;
        }
        if (route.status != StationData.Status.READY || route.elevatorGround() == null) return false;
        var ground = terminal(server, route, Dock.GROUND);
        var orbit = terminal(server, route, Dock.ORBIT);
        if (ground == null || orbit == null || !ground.isFormed() || !orbit.isFormed()) {
            message(player, "两端主控尚未全部成型或加载。请稍候再试。");
            return false;
        }
        if (route.isHeavyElevator() && !heavyDeparture(server.overworld(), route, cabin)) {
            message(player, "该车道的动力井、电力或阶段运力不足。");
            return false;
        }
        cabin.duration = route.isHeavyElevator() ? 900 : 500;
        cabin.remaining = cabin.duration;
        setDirty();
        message(player, "车道 " + (cabin.lane + 1) + " 已出发，目的地 " + dockText(cabin.dock.other()));
        return true;
    }

    private boolean heavyDeparture(ServerLevel ground, StationData.Station route, Cabin cabin) {
        var datum = ElevatorTerminalLayout.heavyGroundDatum(route.elevatorGround());
        int bestTier = 0;
        for (int x : new int[]{-58, 58}) {
            for (int z : new int[]{-58, 58}) {
                var well = datum.offset(x, 8, z);
                var controller = HeavyElevatorModules.driveController(well);
                keep(ground, route.id, controller);
                loadStructureChunks(ground, well, 1);
                bestTier = Math.max(bestTier, HeavyElevatorModules.prepareDrive(ground, well));
            }
        }
        long active = cabins(route).stream().filter(c -> c.remaining > 0).count();
        if (active >= 2L * bestTier) return false;
        var lane = laneOffset(true, cabin.lane);
        var well = datum.offset(Integer.signum(lane.getX()) * 58, 8, Integer.signum(lane.getZ()) * 58);
        return HeavyElevatorModules.drawDriveEnergy(ground, well, HEAVY_TRIP_EU);
    }

    private boolean disembark(ServerPlayer player, StationData.Station route, Cabin cabin) {
        if (cabin.remaining != 0) {
            message(player, "气闸锁定，舱体尚未到站。");
            return false;
        }
        var terminal = terminal(player.server, route, cabin.dock);
        if (terminal == null || !(terminal.getLevel() instanceof ServerLevel destination)) {
            message(player, "站台尚未加载。请稍候再试。");
            return false;
        }
        Direction facing = terminal.getFrontFacing();
        var landing = terminal.getPos().relative(facing.getOpposite(), 3).relative(facing.getClockWise(), 2);
        if (!free(destination, landing)) {
            message(player, "站台通道有障碍。");
            return false;
        }
        if (player.getVehicle() instanceof ElevatorCabinEntity car) {
            var step = new Vec3(0, route.isHeavyElevator() ? 2 : 0, route.isHeavyElevator() ? 10.8 : 4.4)
                    .yRot((float) Math.toRadians(car.getYRot()));
            var outside = BlockPos.containing(car.position().add(step));
            if (destination == car.level() && free(destination, outside)) landing = outside;
            cn.minerealms.ImmersiveAstra.lunar.SpaceTransit.authorized(player::stopRiding);
            car.discard();
            cabin.vehicle = null;
        }
        teleport(player, destination, landing);
        cabin.pilot = null;
        setDirty();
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
        if (!machine.isFormed()) machine.checkPatternWithLock();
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

    private static String dockText(Dock dock) {
        return dock == Dock.GROUND ? "地面站" : "轨道站";
    }

    private static void message(ServerPlayer player, String text) {
        if (player != null) player.displayClientMessage(Component.literal(text), true);
    }

    private static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (event.getServer().getTickCount() % 5 == 0) ElevatorMeshSolids.update(event.getServer());
        var storage = get(event.getServer());
        for (var cabins : storage.routes.values()) {
            for (var cabin : cabins) {
                if (cabin.remaining <= 0) continue;
                ElevatorCabinEntity car = null;
                if (cabin.vehicle != null) {
                    var player = event.getServer().getPlayerList().getPlayer(cabin.pilot);
                    if (player == null || !(player.getVehicle() instanceof ElevatorCabinEntity mounted)
                            || !cabin.vehicle.equals(mounted.getUUID()) || mounted.transferHeld()) continue;
                    car = mounted;
                    // Let the prepared handoff finish before declaring the destination reached.
                    if (cabin.remaining == 1 && (car.ground() != (cabin.dock.other() == Dock.GROUND))) continue;
                }
                cabin.remaining--;
                if (car != null) car.advance(up(cabin), cabin.remaining > 0);
                storage.setDirty();
                if (cabin.remaining == 0) {
                    cabin.dock = cabin.dock.other();
                    cabin.dockedAt = event.getServer().overworld().getGameTime();
                    var player = cabin.pilot == null ? null : event.getServer().getPlayerList().getPlayer(cabin.pilot);
                    if (player != null) message(player, "已到达" + dockText(cabin.dock) + "，右击面板打开气闸。");
                }
            }
        }
    }

    private static double up(Cabin cabin) {
        double time = 1 - (double) cabin.remaining / Math.max(1, cabin.duration);
        double progress = time * time * (3 - 2 * time);
        return ElevatorCabinEntity.LENGTH * (cabin.dock == Dock.GROUND ? progress : 1 - progress);
    }

    private static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("astra").then(Commands.literal("elevator")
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
        message(owner, allow ? "已允许乘客访问此电梯。" : "已撤销乘客对此电梯的访问。");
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
                state.pilot = cabin.hasUUID("Pilot") ? cabin.getUUID("Pilot") : null;
                state.vehicle = state.pilot != null && cabin.hasUUID("Vehicle") ? cabin.getUUID("Vehicle") : null;
                state.freight = lane % 2 == 1 && cabin.hasUUID("Freight") ? cabin.getUUID("Freight") : null;
                state.dockedAt = cabin.getLong("DockedAt");
                state.roomBuilt = cabin.getBoolean("Room");
                state.duration = Math.max(0, cabin.getInt("Duration"));
                state.remaining = Math.max(0, Math.min(state.duration, cabin.getInt("Remaining")));
            }
            data.routes.put(route.getUUID("Route"), cabins);
        }
        return data;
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
                if (cabin.pilot != null) entry.putUUID("Pilot", cabin.pilot);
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
        CabinPanel() { super(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK).lightLevel(state -> 9)); }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                     InteractionHand hand, BlockHitResult hit) {
            if (player instanceof ServerPlayer serverPlayer) {
                if (level.dimension().equals(Level.OVERWORLD)) {
                    if (!boardAtGroundPanel(serverPlayer, pos)) message(serverPlayer, "该泊位没有可登舱的舱体，请使用地面主控选择可用舱体。");
                } else {
                    operatePanel(serverPlayer, pos, player.isShiftKeyDown());
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
