package cn.minerealms.ImmersiveAstra.shipyard;

import cn.minerealms.ImmersiveAstra.station.StationSystems;
import cn.minerealms.ImmersiveAstra.station.StationService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

final class ShipyardAccess {
    record Site(StationService station) {
        UUID id() { return station.id; }
        UUID owner() { return station.owner; }
        String body() { return station.orbitalBody(); }
        boolean ready() { return station.ready(); }
    }

    static Site site(ServerLevel level, BlockPos pos) {
        var station = StationSystems.claimAt(level, pos);
        return station == null ? null : new Site(station);
    }

    static boolean engineer(Site site, ServerPlayer player) {
        return site.station().canBuild(player.getUUID());
    }

    static boolean crew(Site site, ServerPlayer player) {
        return engineer(site, player) || site.station().dock(player.getUUID());
    }
}
