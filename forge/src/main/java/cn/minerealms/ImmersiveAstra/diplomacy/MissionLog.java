package cn.minerealms.ImmersiveAstra.diplomacy;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

final class MissionLog extends SavedData {
    private static final String FILE = "immersiveastra_delegations";
    final MissionBook book = new MissionBook(this::setDirty);
    static MissionBook book(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(MissionLog::load, MissionLog::new, FILE).book;
    }

    static java.util.UUID station(ServerLevel world, net.minecraft.core.BlockPos pos, java.util.UUID actor) {
        var site = cn.minerealms.ImmersiveAstra.station.StationData.get(world.getServer()).at(pos.getX(),pos.getZ());
        return site != null && site.contains(pos.getX(),pos.getZ()) && site.canVisit() && site.canDock(actor) && site.canAccessCargo(actor)
                && site.canBuild(actor) ? site.id : null;
    }

    static boolean orbital(ServerLevel world) {
        return world.dimension().equals(cn.minerealms.ImmersiveAstra.station.StationService.host(world.getServer()));
    }

    private static MissionLog load(CompoundTag tag) {
        MissionLog log = new MissionLog();
        log.book.read(tag);
        return log;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        return book.write(tag);
    }
}
