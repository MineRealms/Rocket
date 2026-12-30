package cn.minerealms.ImmersiveAstra.elevator;

import cn.minerealms.ImmersiveAstra.launch.physics.SweptBox;
import cn.minerealms.ImmersiveAstra.launch.physics.SweptTriangle;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Static surfaces exported from the station meshes and shared by both movement simulations. */
public final class ElevatorMeshSolids {
    public record Placement(BlockPos origin, boolean ground, boolean heavy, int facing, int dockedLanes, int fittings) {
        public Placement(BlockPos origin, boolean ground, boolean heavy, int facing) {
            this(origin, ground, heavy, facing, 0, 0);
        }
    }
    private record MeshBox(String mesh, double[] center, double[] half, double[][] axes) {}
    private record MeshSurface(String mesh, double[][] vertices, int[] indices) {}
    private record MeshModel(List<MeshBox> boxes, List<MeshSurface> surfaces) {}
    private record Solid(SweptBox.Obstacle shape, AABB bounds) {}
    private record Branch(AABB bounds, Branch left, Branch right, List<Solid> solids) {}
    private record CableRun(double base, double length, List<Solid> segment, AABB bounds) {}
    private record Snapshot(List<Placement> placements, List<Branch> terminals, Map<Placement, Branch> stationGeometry,
                            List<CableRun> cables) {}

    // The first resident collision query can precede all elevator
    // placements. No level needs the collision library until it has a lift.
    private static final class Geometry {
        static final Map<String, MeshModel> LIBRARY = load();
    }
    private static final Map<Level, Snapshot> LEVELS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final List<String> DRIVES = List.of("i", "ii", "iii", "iv");
    private static final List<String> MODULES = List.of("assembly", "extraction", "mining");

    private ElevatorMeshSolids() {}

    public static int fittings(boolean ground, int[] kinds) {
        int result = 0, bits = ground ? 3 : 2;
        for (int i = 0; i < Math.min(kinds.length, ground ? 4 : 12); i++) {
            result |= (kinds[i] & ((1 << bits) - 1)) << (i * bits);
        }
        return result;
    }

    private static Map<String, MeshModel> load() {
        try (var stream = ElevatorMeshSolids.class.getResourceAsStream("/data/immersiveastra/elevator_collision.json")) {
            if (stream == null) throw new IllegalStateException("Missing elevator collision mesh data");
            try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                return new Gson().fromJson(reader, new TypeToken<Map<String, MeshModel>>() {}.getType());
            }
        } catch (Exception error) {
            LogUtils.getLogger().error("Unable to load elevator collision mesh data", error);
            return Map.of();
        }
    }

    public static void replace(Level level, List<Placement> placements) {
        if (placements.isEmpty()) {
            LEVELS.remove(level);
            return;
        }
        var previous = LEVELS.get(level);
        if (previous != null && previous.placements.equals(placements)) return;
        var terminals = new ArrayList<Branch>();
        var cables = new ArrayList<CableRun>();
        var previousGeometry = previous == null ? Map.<Placement, Branch>of() : previous.stationGeometry;
        var stationGeometry = new HashMap<Placement, Branch>();
        for (var placement : placements) {
            String key = (placement.heavy ? "heavy" : "standard") + (placement.ground ? "_ground" : "_orbit");
            var model = Geometry.LIBRARY.get(key);
            if (model == null) continue;
            int turns = placement.heavy ? 0 : Math.floorMod(2 - placement.facing, 4);
            String family = placement.heavy ? "heavy" : "standard";
            double pivot = placement.heavy ? 0 : .5;
            var origin = new SweptBox.V(placement.origin.getX() + pivot, placement.origin.getY(), placement.origin.getZ() + pivot);
            var rotationPivot = new SweptBox.V(pivot, 0, pivot);
            var stationKey = new Placement(placement.origin, placement.ground, placement.heavy, placement.facing);
            var station = previousGeometry.get(stationKey);
            if (station == null) {
                var solids = new ArrayList<Solid>();
                addModel(solids, model, origin, rotationPivot, turns);
                if (!solids.isEmpty()) station = index(solids);
            }
            if (station != null) {
                stationGeometry.put(stationKey, station);
                terminals.add(station);
            }
            if (placement.ground) {
                var cable = Geometry.LIBRARY.get(family + "_cable");
                if (cable != null) {
                    var segment = new ArrayList<Solid>();
                    double height = placement.heavy ? 30 : 9;
                    double length = placement.heavy ? 8206 : 8192;
                    addBoxes(segment, cable.boxes, origin.add(new SweptBox.V(0, height, 0)), new SweptBox.V(0, 0, 0), turns);
                    double radius = placement.heavy ? 32 : 15;
                    cables.add(new CableRun(origin.y() + height, length, List.copyOf(segment),
                            new AABB(origin.x() - radius, origin.y() + height, origin.z() - radius,
                                    origin.x() + radius, origin.y() + height + length, origin.z() + radius)));
                }
            }
            for (int lane = 0; lane < 8; lane++) {
                if ((placement.dockedLanes & (1 << lane)) == 0) continue;
                String podKey = (placement.heavy ? "heavy" : "standard") + (lane % 2 == 0 ? "_pod_passenger" : "_pod_cargo");
                var pod = Geometry.LIBRARY.get(podKey);
                if (pod == null) continue;
                var track = ElevatorTrips.laneOffset(placement.heavy, lane);
                double deck = placement.ground ? (placement.heavy ? 30 : 9) : (placement.heavy ? -14 : -10);
                int podTurn = ElevatorTrips.podQuarterTurn(placement.heavy, track);
                var position = origin.add(turn(new SweptBox.V(track.getX(), deck, track.getZ()), turns));
                var capsule = new ArrayList<Solid>();
                addBoxes(capsule, pod.boxes, position, new SweptBox.V(0, 0, 0), (turns + podTurn) % 4);
                if (!capsule.isEmpty()) terminals.add(index(capsule));
            }
            int bits = placement.ground ? 3 : 2;
            int count = placement.ground ? 4 : (placement.heavy ? ElevatorTrips.heavyModuleBays().size() : 3);
            for (int i = 0; i < count; i++) {
                int kind = (placement.fittings >>> (i * bits)) & ((1 << bits) - 1);
                var variants = placement.ground ? DRIVES : MODULES;
                if (kind < 1 || kind > variants.size()) continue;
                var part = Geometry.LIBRARY.get(family + (placement.ground ? "_drive_" : "_module_") + variants.get(kind - 1));
                if (part == null) continue;
                var offset = placement.ground ? ElevatorTrips.driveOffset(i) : ElevatorTrips.moduleOffset(placement.heavy, i);
                int rotation = placement.ground ? ElevatorTrips.driveQuarterTurn(i) : ElevatorTrips.moduleQuarterTurn(placement.heavy, i);
                var position = origin.add(turn(new SweptBox.V(offset.x, offset.y, offset.z).sub(rotationPivot), turns));
                var solids = new ArrayList<Solid>();
                addModel(solids, part, position, new SweptBox.V(0, 0, 0), (turns + rotation) % 4);
                if (!solids.isEmpty()) terminals.add(index(solids));
            }
        }
        LEVELS.put(level, new Snapshot(List.copyOf(placements), List.copyOf(terminals), Map.copyOf(stationGeometry), List.copyOf(cables)));
    }

    private static void addModel(List<Solid> solids, MeshModel model, SweptBox.V origin, SweptBox.V pivot, int turns) {
        addBoxes(solids, model.boxes, origin, pivot, turns);
        for (var source : model.surfaces) {
            var vertices = new SweptBox.V[source.vertices.length];
            for (int i = 0; i < vertices.length; i++) vertices[i] = transform(source.vertices[i], origin, pivot, turns);
            for (int i = 0; i < source.indices.length; i += 3) {
                var a = vertices[source.indices[i]];
                var b = vertices[source.indices[i + 1]];
                var c = vertices[source.indices[i + 2]];
                var box = new AABB(a.x(), a.y(), a.z(), b.x(), b.y(), b.z())
                        .minmax(new AABB(c.x(), c.y(), c.z(), c.x(), c.y(), c.z())).inflate(.0001);
                solids.add(new Solid(new SweptTriangle(a, b, c, source.mesh), box));
            }
        }
    }

    private static void addBoxes(List<Solid> solids, List<MeshBox> boxes, SweptBox.V origin, SweptBox.V pivot, int turns) {
        for (var source : boxes) {
            var center = transform(source.center, origin, pivot, turns);
            var solid = new SweptBox.Box(center, vector(source.half), turn(vector(source.axes[0]), turns),
                    turn(vector(source.axes[1]), turns), turn(vector(source.axes[2]), turns), source.mesh);
            double x = solid.radius(new SweptBox.V(1, 0, 0));
            double y = solid.radius(new SweptBox.V(0, 1, 0));
            double z = solid.radius(new SweptBox.V(0, 0, 1));
            var bounds = new AABB(center.x() - x, center.y() - y, center.z() - z,
                    center.x() + x, center.y() + y, center.z() + z);
            solids.add(new Solid(solid, bounds));
        }
    }

    public static void collect(Level level, AABB area, List<SweptBox.Obstacle> out) {
        var snapshot = LEVELS.get(level);
        if (snapshot == null) return;
        for (var terminal : snapshot.terminals) collect(terminal, area, out);
        for (var cable : snapshot.cables) if (cable.bounds.intersects(area)) collect(cable, area, out);
    }

    private static void collect(CableRun cable, AABB area, List<SweptBox.Obstacle> out) {
        int first = Math.max(0, (int) Math.floor((area.minY - cable.base) / 32));
        int last = Math.min((int) Math.ceil(cable.length / 32) - 1, (int) Math.floor((area.maxY - cable.base) / 32));
        for (int index = first; index <= last; index++) {
            double offset = index * 32.0, scale = Math.min(1, (cable.length - offset) / 32);
            for (var solid : cable.segment) {
                var bounds = solid.bounds;
                double low = cable.base + offset + (bounds.minY - cable.base) * scale;
                double high = cable.base + offset + (bounds.maxY - cable.base) * scale;
                if (!area.intersects(bounds.minX, low, bounds.minZ, bounds.maxX, high, bounds.maxZ)) continue;
                var box = (SweptBox.Box) solid.shape;
                var c = box.center();
                var half = box.half();
                var fitted = new SweptBox.V(half.x() * scaleAxis(box.x(), scale), half.y() * scaleAxis(box.y(), scale),
                        half.z() * scaleAxis(box.z(), scale));
                out.add(new SweptBox.Box(new SweptBox.V(c.x(), cable.base + offset + (c.y() - cable.base) * scale, c.z()),
                        fitted, box.x(), box.y(), box.z(), box.owner()));
            }
        }
    }

    private static double scaleAxis(SweptBox.V axis, double verticalScale) {
        return Math.abs(axis.y()) > .999 ? verticalScale : 1;
    }

    public static boolean supportsFootprint(Level level, AABB bounds, double step) {
        var feet = new SweptBox.V((bounds.minX + bounds.maxX) / 2, bounds.minY + .001,
                (bounds.minZ + bounds.maxZ) / 2);
        var half = new SweptBox.V(bounds.getXsize() / 2, .001, bounds.getZsize() / 2);
        var candidates = new ArrayList<SweptBox.Obstacle>();
        collect(level, new AABB(bounds.minX, bounds.minY - step - .002, bounds.minZ,
                bounds.maxX, bounds.minY + .002, bounds.maxZ), candidates);
        var down = new SweptBox.V(0, -step - .001, 0);
        for (var shape : candidates) {
            var hit = shape.sweep(feet, half, down);
            if (hit != null && hit.normal().y() > .55) return true;
        }
        return false;
    }

    private static void collect(Branch branch, AABB area, List<SweptBox.Obstacle> out) {
        if (!branch.bounds.intersects(area)) return;
        if (branch.left == null) {
            for (var solid : branch.solids) if (solid.bounds.intersects(area)) out.add(solid.shape);
            return;
        }
        collect(branch.left, area, out);
        collect(branch.right, area, out);
    }

    private static Branch index(List<Solid> solids) {
        AABB bounds = solids.get(0).bounds;
        for (int i = 1; i < solids.size(); i++) bounds = bounds.minmax(solids.get(i).bounds);
        if (solids.size() <= 8) return new Branch(bounds, null, null, List.copyOf(solids));
        double x = bounds.getXsize(), y = bounds.getYsize(), z = bounds.getZsize();
        if (x >= y && x >= z) solids.sort(Comparator.comparingDouble(s -> s.bounds.minX + s.bounds.maxX));
        else if (y >= z) solids.sort(Comparator.comparingDouble(s -> s.bounds.minY + s.bounds.maxY));
        else solids.sort(Comparator.comparingDouble(s -> s.bounds.minZ + s.bounds.maxZ));
        int middle = solids.size() / 2;
        return new Branch(bounds, index(solids.subList(0, middle)), index(solids.subList(middle, solids.size())), List.of());
    }

    static void update(MinecraftServer server) {
        var overworld = server.overworld();
        var orbit = server.getLevel(StationService.host(server));
        var ground = new ArrayList<Placement>();
        var space = new ArrayList<Placement>();
        var trips = ElevatorTrips.get(server);
        for (var route : StationData.get(server).elevators()) {
            var anchor = route.elevatorGround();
            if (anchor == null || route.status != StationData.Status.READY) continue;
            var lanes = trips.snapshot(route);
            add(overworld, ground, route.id, anchor, null, route.isHeavyElevator(), docked(lanes, ElevatorTrips.Dock.GROUND));
            if (orbit != null) add(orbit, space, route.id, ElevatorTerminalLayout.orbitalController(route.anchor(), route.isHeavyElevator()),
                    route.anchor(), route.isHeavyElevator(), docked(lanes, ElevatorTrips.Dock.ORBIT));
        }
        replace(overworld, ground);
        if (orbit != null && orbit != overworld) replace(orbit, space);
    }

    private static int docked(List<ElevatorTrips.CabinView> lanes, ElevatorTrips.Dock dock) {
        int result = 0;
        for (var lane : lanes) if (lane.remaining() == 0 && lane.departure() == dock) result |= 1 << lane.lane();
        return result;
    }

    private static void add(ServerLevel level, List<Placement> out, UUID route, BlockPos controller, BlockPos orbitalOrigin, boolean heavy,
                            int dockedLanes) {
        if (level.players().stream().noneMatch(player ->
                player.position().subtract(Vec3.atCenterOf(controller)).horizontalDistanceSqr() < 640 * 640)) return;
        ElevatorTrips.keep(level, route, controller);
        if (!level.hasChunkAt(controller)) {
            // The orbital datum and orientation are fixed and its model is visible during chunk loads.
            if (orbitalOrigin != null) out.add(new Placement(orbitalOrigin, false, heavy, Direction.NORTH.get2DDataValue(), dockedLanes,
                    fittings(false, ElevatorTrips.installedFittings(level, orbitalOrigin, false, heavy))));
            return;
        }
        if (!(MetaMachine.getMachine(level, controller) instanceof ElevatorTerminalMachine terminal) || !terminal.isFormed()) return;
        boolean ground = orbitalOrigin == null;
        var facing = ground ? terminal.getFrontFacing() : Direction.NORTH;
        var origin = ground ? terminal.layout().groundDatum(controller, facing) : orbitalOrigin;
        out.add(new Placement(origin, ground, heavy, facing.get2DDataValue(), dockedLanes,
                fittings(ground, ElevatorTrips.installedFittings(level, origin, ground, heavy))));
    }

    private static SweptBox.V vector(double[] v) { return new SweptBox.V(v[0], v[1], v[2]); }

    private static SweptBox.V transform(double[] position, SweptBox.V origin, SweptBox.V pivot, int turns) {
        return origin.add(turn(vector(position).sub(pivot), turns));
    }

    private static SweptBox.V turn(SweptBox.V v, int turns) {
        return switch (turns) {
            case 1 -> new SweptBox.V(v.z(), v.y(), -v.x());
            case 2 -> new SweptBox.V(-v.x(), v.y(), -v.z());
            case 3 -> new SweptBox.V(-v.z(), v.y(), v.x());
            default -> v;
        };
    }
}
