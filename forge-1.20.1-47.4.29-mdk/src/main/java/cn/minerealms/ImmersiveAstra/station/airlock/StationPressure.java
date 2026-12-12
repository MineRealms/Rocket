package cn.minerealms.ImmersiveAstra.station.airlock;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationTemplate;
import cn.minerealms.ImmersiveAstra.station.StationTopology;
import cn.minerealms.ImmersiveAstra.station.StationVisibility;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Checks the true shell by compartment, leaving the entire interior available for building. */
@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class StationPressure {
    private record Cell(BlockPos pos, Direction inward) {}
    private record CacheKey(ServerLevel level, UUID station, Shape shape) {}
    private record Result(long expires, BlockPos breach) {}
    private record NetworkKey(ServerLevel level, UUID station) {}
    private record NetworkResult(long expires, StationTopology.Pressure pressure) {}
    private static final Map<CacheKey, Result> RESULTS = new HashMap<>();
    private static final Map<NetworkKey, NetworkResult> NETWORKS = new HashMap<>();
    private static final int RECHECK_TICKS = 40;

    private StationPressure() {}

    private enum Shape {
        STATION(1, 3, 1, 3, 1, 5),
        CYLINDER(-1, 5, -1, 5, 1, 5),
        ELEVATOR(-11, 11, 1, 5, -7, 7),
        RING(-93, 92, 26, 43, -93, 92),
        HALL(-64, 63, 49, 64, -64, 63);

        final int minX, maxX, minY, maxY, minZ, maxZ;
        private List<Cell> shell;

        Shape(int minX, int maxX, int minY, int maxY, int minZ, int maxZ) {
            this.minX = minX;
            this.maxX = maxX;
            this.minY = minY;
            this.maxY = maxY;
            this.minZ = minZ;
            this.maxZ = maxZ;
        }

        boolean contains(int x, int y, int z) {
            if (x < minX || x > maxX || y < minY || y > maxY || z < minZ || z > maxZ) return false;
            if (this == CYLINDER) return StationTemplate.cylindricalInterior(x, y, z);
            if (this != RING) return true;
            int rx = x < 0 ? -x - 1 : x, rz = z < 0 ? -z - 1 : z;
            int outward = Math.max(rx, rz);
            int tangent = rx > rz ? z : x;
            if (outward >= 85 && outward <= 89 && Math.abs(tangent) <= 2) return false;
            return outward >= 59 && (Math.min(rx, rz) < 75 || outward < 78);
        }

        List<Cell> shell() {
            if (shell != null) return shell;
            var boundary = new ArrayList<Cell>();
            for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) for (int y = minY; y <= maxY; y++) {
                if (!contains(x, y, z)) continue;
                for (Direction direction : Direction.values()) {
                    int a = x + direction.getStepX(), b = y + direction.getStepY(), c = z + direction.getStepZ();
                    if (!contains(a, b, c)) boundary.add(new Cell(new BlockPos(a, b, c), direction.getOpposite()));
                }
            }
            shell = List.copyOf(boundary);
            return shell;
        }
    }

    private static Shape compartment(StationData.Station station, Vec3 point) {
        BlockPos p = BlockPos.containing(point).subtract(station.anchor());
        var main = station.isHeavyElevator() ? Shape.HALL : station.isElevator() ? Shape.ELEVATOR
                : station.cylindrical() ? Shape.CYLINDER : Shape.STATION;
        if (main.contains(p.getX(), p.getY(), p.getZ())) return main;
        return station.isHeavyElevator() && Shape.RING.contains(p.getX(), p.getY(), p.getZ()) ? Shape.RING : null;
    }

    public static boolean habitable(ServerLevel level, StationData.Station station, Vec3 point) {
        if (station.stacked() && !station.isElevator()) {
            return network(level, station).habitable().contains(BlockPos.containing(point).subtract(station.anchor()));
        }
        var room = compartment(station, point);
        return room != null && inspect(level, station, room).breach() == null;
    }

    public static List<BlockPos> leaks(ServerLevel level, StationData.Station station) {
        if (station.stacked() && !station.isElevator()) return network(level, station).breaches();
        var shapes = station.isHeavyElevator() ? List.of(Shape.RING, Shape.HALL)
                : List.of(station.isElevator() ? Shape.ELEVATOR : station.cylindrical() ? Shape.CYLINDER : Shape.STATION);
        var holes = new ArrayList<BlockPos>();
        for (var shape : shapes) {
            var result = inspect(level, station, shape);
            if (result.breach() != null) holes.add(result.breach());
        }
        return holes;
    }

    private static StationTopology.Pressure network(ServerLevel level, StationData.Station station) {
        var key = new NetworkKey(level, station.id);
        long now = level.getGameTime();
        var entry = NETWORKS.get(key);
        if (entry != null && entry.expires() > now) return entry.pressure();
        var pressure = StationTopology.pressure(level, station);
        NETWORKS.put(key, new NetworkResult(now + RECHECK_TICKS, pressure));
        return pressure;
    }

    private static Result inspect(ServerLevel level, StationData.Station station, Shape room) {
        var key = new CacheKey(level, station.id, room);
        long now = level.getGameTime();
        var existing = RESULTS.get(key);
        if (existing != null && existing.expires() > now) return existing;
        BlockPos breach = null;
        var origin = station.anchor();
        for (var cell : room.shell()) {
            var pos = origin.offset(cell.pos());
            if (!PressureSeal.seals(level, pos, cell.inward())) {
                if (!station.isElevator() && cell.pos().getX() == 2 && cell.pos().getZ() == 0
                        && (cell.pos().getY() == 1 || cell.pos().getY() == 2)
                        && level.getBlockState(pos).is(cn.minerealms.ImmersiveAstra.station.StationBlocks.BULKHEAD.get())) {
                    var chamber = StationPorts.dockingAirlock(level, station);
                    if (chamber != null && chamber.isolatesOuterVacuum()) continue;
                }
                breach = pos;
                break;
            }
        }
        var result = new Result(now + RECHECK_TICKS, breach);
        RESULTS.put(key, result);
        return result;
    }

    public static void invalidate(ServerLevel level, StationData.Station station) {
        RESULTS.keySet().removeIf(key -> key.level() == level && key.station().equals(station.id));
        NETWORKS.remove(new NetworkKey(level, station.id));
    }

    @SubscribeEvent
    public static void brokeBlock(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level) invalidateNearby(level, event.getPos());
    }

    @SubscribeEvent
    public static void placedBlock(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() instanceof ServerLevel level) invalidateNearby(level, event.getPos());
    }

    private static void invalidateNearby(ServerLevel level, BlockPos pos) {
        RESULTS.keySet().removeIf(key -> key.level() == level && withinStation(key, pos));
        if (!NETWORKS.isEmpty() && StationVisibility.isStationHost(level)) {
            var station = StationData.get(level.getServer()).at(pos.getX(), pos.getZ());
            if (station != null) NETWORKS.remove(new NetworkKey(level, station.id));
        }
    }

    private static boolean withinStation(CacheKey key, BlockPos pos) {
        var station = StationData.get(key.level().getServer()).station(key.station());
        return station != null && station.contains(pos.getX(), pos.getZ());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        RESULTS.clear();
        NETWORKS.clear();
    }
}
