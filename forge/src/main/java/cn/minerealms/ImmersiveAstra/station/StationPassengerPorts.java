package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.hv.HvRocketEntity;
import cn.minerealms.ImmersiveAstra.station.StationBerths.Port;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Passenger fixture positions are local to the station's existing anchor. */
public final class StationPassengerPorts {
    private StationPassengerPorts() {}

    public static BlockPos secondMarker(StationData.Station station) { return station.anchor().offset(14, -5, -12); }

    private static boolean secondInstalled(ServerLevel level, StationData.Station station) {
        if (level == null || !station.stacked() || station.isElevator() || !station.berthGuide) return false;
        BlockPos position = secondMarker(station);
        if (!level.getWorldBorder().isWithinBounds(position)) return false;
        level.getChunkAt(position);
        return level.getBlockState(position).is(StationBlocks.CASING.get())
                && level.getBlockState(position.west()).is(StationBlocks.CASING.get())
                && level.getBlockState(position.east()).is(StationBlocks.CASING.get());
    }

    public static Port reserve(ServerLevel ground, StationData.Station station, HvRocketEntity ship) {
        var server = ground.getServer();
        var berths = StationBerths.get(server);
        Port assigned = berths.port(station.id, ship.getUUID());
        if (assigned != null) return assigned;
        // Legacy flights already committed to the original collar retain its capacity.
        boolean legacy = cn.minerealms.ImmersiveAstra.hv.HvProgramData.get(server).missions().stream()
                .anyMatch(m -> m.active && station.id.equals(m.station)
                        && m.purpose == cn.minerealms.ImmersiveAstra.hv.HvMissionPurpose.CREW
                        && !m.phase.equals("PAD") && !m.entity.equals(ship.getUUID())
                        && berths.port(station.id, m.entity) == null);
        var host = StationService.host(server);
        var level = host == null ? null : server.getLevel(host);
        if (secondInstalled(level, station))
            return legacy ? berths.reserve(station.id, ship.getUUID(), Port.P2)
                          : berths.reserve(station.id, ship.getUUID(), Port.P1, Port.P2);
        return legacy ? null : berths.reserve(station.id, ship.getUUID(), Port.P1);
    }

    public static boolean hullReady(ServerLevel level, StationData.Station station, Port port) {
        if (port == null || !StationTemplate.structureIntact(level, station)) return false;
        // An occupied P1 can seal an open hatch while another ship arrives at P2/F1/H1.
        return StationTemplate.hatchClosed(level, station)
                || port != Port.P1 && StationTemplate.sealedCrewCarrier(level, station) != null;
    }

    public static Vec3 secondPosition(StationData.Station station) {
        return Vec3.atBottomCenterOf(station.anchor().offset(14, 1, -12));
    }

    public static boolean firstClear(ServerLevel level, Vec3 berth, HvRocketEntity ship) {
        // Test the approach side of the interface only. A full rocket bounding box
        // would include the pressure wall that the capsule is meant to touch.
        var foot = BlockPos.containing(berth);
        var box = new AABB(foot.offset(-1, 0, -1), foot.offset(2, 3, 2));
        return clear(level, box, ship);
    }

    public static boolean secondClear(ServerLevel level, StationData.Station station, HvRocketEntity ship) {
        if (!secondInstalled(level, station) || station.energy <= 0 || station.oxygen <= 0) return false;
        Vec3 point = secondPosition(station);
        var box = new AABB(point.x - 4, point.y - 3, point.z - 4, point.x + 4, point.y + 4, point.z + 4);
        return clear(level, box, ship);
    }

    private static boolean clear(ServerLevel level, AABB box, HvRocketEntity ship) {
        return level.getWorldBorder().isWithinBounds(box) && level.noCollision(ship, box)
                && !level.containsAnyLiquid(box)
                && level.getEntitiesOfClass(HvRocketEntity.class, box, other -> other != ship).isEmpty();
    }

    public static Vec3 transfer(ServerLevel level, StationData.Station station, Player player, boolean secondary) {
        if (!secondary) return StationTemplate.dockTransfer(level, station, player);
        if (!secondInstalled(level, station) || !station.accessible(player.getUUID())
                || station.travel != StationData.Travel.IDLE || !station.canVisit()
                || station.energy <= 0 || station.oxygen <= 0 || station.absorber <= 0) return null;
        for (int x : new int[]{3, 2, 1}) for (int z : new int[]{2, 3, 4}) {
            Vec3 feet = Vec3.atBottomCenterOf(station.anchor().offset(x, 1, z));
            if (cn.minerealms.ImmersiveAstra.station.airlock.StationPressure.habitable(level, station, feet.add(0, 1.6, 0))
                    && cn.minerealms.ImmersiveAstra.rocket.CapsuleSafety.clearExit(level, player, feet, true)) return feet;
        }
        return null;
    }
}
