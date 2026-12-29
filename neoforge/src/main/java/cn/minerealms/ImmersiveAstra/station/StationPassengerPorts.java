package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.hv.FlightRocket;
import cn.minerealms.ImmersiveAstra.station.StationBerths.Port;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Physical passenger positions and their matching interior transfer points. */
public final class StationPassengerPorts {
    private StationPassengerPorts() {}

    public static StationService selected(ServerPlayer pilot, ServerLevel space) {
        var index = StationIndex.get(space);
        var center = index.destination(pilot.getUUID());
        return center == null ? null : index.local(center);
    }

    public static Port reserve(ServerLevel space, StationService station, FlightRocket ship, boolean heavy) {
        if (station == null || !station.dock(ship.owner()) || !station.orbiting("earth")) return null;
        var candidates = new ArrayList<Port>();
        if (heavy) {
            if (installed(space, station, Port.P3)) candidates.add(Port.P3);
        } else {
            candidates.add(Port.P1);
            if (installed(space, station, Port.P2)) candidates.add(Port.P2);
        }
        return StationBerths.get(space.getServer()).reserve(station.id, ship.getUUID(), candidates.toArray(Port[]::new));
    }

    public static Vec3 position(StationService station, Port port) {
        return switch (port) {
            case P1 -> station.berth();
            case P2 -> station.berth().add(0, 0, 14);
            case P3 -> station.berth().add(-4, 1.4, 30);
            case F1 -> station.berth().add(-20, 0, 0);
            case H1 -> HeavyCargoBerth.shipPosition(station);
            default -> null;
        };
    }

    public static BlockPos marker(StationService station, Port port) {
        return BlockPos.containing(position(station, port)).below(port == Port.P3 ? 14 : 5);
    }

    public static boolean installed(ServerLevel space, StationService station, Port port) {
        if (port == Port.P1) return true;
        var marker = marker(station, port);
        if (!station.berthGuide || !station.online || !space.getWorldBorder().isWithinBounds(marker)) return false;
        space.getChunkAt(marker);
        return space.getBlockState(marker).is(StationSystems.HULL.get())
                && space.getBlockState(marker.north()).is(StationSystems.HULL.get())
                && space.getBlockState(marker.south()).is(StationSystems.HULL.get());
    }

    static boolean busyHardware(ServerLevel space, StationService station, BlockPos pos) {
        var berths = StationBerths.get(space.getServer());
        if (!berths.active(station.id)) return false;
        var state = space.getBlockState(pos);
        if (state.is(StationSystems.HULL.get())) {
            for (var port : List.of(Port.P2, Port.P3)) {
                if (berths.claim(station.id, port) == null) continue;
                var marker = marker(station, port);
                if (pos.equals(marker) || pos.equals(marker.north()) || pos.equals(marker.south())) return true;
            }
        }
        var ring = pos.subtract(HeavyCargoBerth.collar(station));
        return berths.claim(station.id, Port.H1) != null && ring.getX() == 0
                && Math.max(Math.abs(ring.getY()), Math.abs(ring.getZ())) == 1
                && state.is(com.gregtechceu.gtceu.data.block.GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get());
    }

    public static boolean clear(ServerLevel space, StationService station, Port port, FlightRocket ship) {
        if (station == null || !station.ready() || !station.dock(ship.owner())
                || !installed(space, station, port) || !station.orbiting("earth")
                || !StationSystems.intact(space, station.anchor())) return false;
        Vec3 point = position(station, port);
        var feet = BlockPos.containing(point);
        space.getChunkAt(feet);
        boolean heavy = port == Port.P3;
        var area = heavy ? new AABB(point.x - 5.5, point.y - 12, point.z - 5.5,
                point.x + 5.5, point.y + 5, point.z + 5.5)
                : new AABB(point.x - 2, point.y, point.z - 2, point.x + 2, point.y + 5, point.z + 2);
        return space.getWorldBorder().isWithinBounds(area) && space.noCollision(ship, area)
                && !space.containsAnyLiquid(area)
                && space.getEntitiesOfClass(FlightRocket.class, area, other -> other != ship).isEmpty();
    }

    public static List<Vec3> exits(ServerLevel space, StationService station, List<ServerPlayer> crew) {
        var result = new ArrayList<Vec3>();
        if (station == null || !station.orbiting("earth")) return result;
        for (int x : new int[]{-1, 1}) for (int z : new int[]{-1, 1})
            space.getChunkAt(station.anchor().offset(x, 0, z));
        if (!StationSystems.intact(space, station.anchor())) return result;
        for (var player : crew) {
            if (!station.visit(player.getUUID())) break;
            Vec3 exit = null;
            for (var offset : new int[][]{{0,0},{1,0},{-1,0},{0,1},{0,-1},{1,1},{-1,1}}) {
                var feet = station.anchor().offset(offset[0], 0, offset[1]);
                if (!StationSystems.breathable(space, feet)) continue;
                var candidate = StationSystems.safe(player, space, feet);
                if (candidate != null && !result.contains(candidate)
                        && space.getEntitiesOfClass(ServerPlayer.class, player.getBoundingBox().move(candidate.subtract(player.position())),
                                other -> other != player).isEmpty()) { exit = candidate; break; }
            }
            if (exit == null) break;
            StationSystems.keepArrival(space, station.anchor(), player);
            result.add(exit);
        }
        return result;
    }

    public static boolean nearConsole(ServerPlayer player, StationService station) {
        return station != null && station.visit(player.getUUID())
                && station.anchor().closerThan(player.blockPosition(), 5)
                && StationSystems.breathable(player.serverLevel(), player.blockPosition());
    }
}
