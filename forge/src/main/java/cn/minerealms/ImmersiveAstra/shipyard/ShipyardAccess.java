package cn.minerealms.ImmersiveAstra.shipyard;

import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

final class ShipyardAccess {
    record Site(StationData.Station station) {
        UUID id() { return station.id; }
        UUID owner() { return station.owner; }
        String body() { return station.body; }
        boolean ready() { return station.canVisit() && station.travel == StationData.Travel.IDLE; }
    }

    static Site site(ServerLevel level, BlockPos pos) {
        if (!level.dimension().equals(StationService.host(level.getServer()))) return null;
        var station = StationData.get(level.getServer()).at(pos.getX(), pos.getZ());
        return station == null || station.archived || station.isElevator() ? null : new Site(station);
    }

    static boolean engineer(Site site, ServerPlayer player) {
        return site.station().canBuild(player.getUUID());
    }

    static boolean crew(Site site, ServerPlayer player) {
        return engineer(site, player) || site.station().canDock(player.getUUID());
    }
}
