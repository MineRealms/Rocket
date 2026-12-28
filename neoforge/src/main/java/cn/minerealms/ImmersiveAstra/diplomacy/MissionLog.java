package cn.minerealms.ImmersiveAstra.diplomacy;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

final class MissionLog extends SavedData {
    private static final String FILE = "immersiveastra_delegations";
    final MissionBook book = new MissionBook(this::setDirty);
    static MissionBook book(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(MissionLog::new, MissionLog::load), FILE).book;
    }

    static java.util.UUID station(ServerLevel world, net.minecraft.core.BlockPos pos, java.util.UUID actor) {
        var site = cn.minerealms.ImmersiveAstra.station.StationSystems.claimAt(world,pos);
        return site != null && site.ready() && site.dock(actor) && site.canAccessCargo(actor)
                && site.canBuild(actor) ? site.id : null;
    }

    static boolean orbital(ServerLevel world) {
        return cn.minerealms.ImmersiveAstra.space.SpaceRuntime.inSpace(world);
    }

    private static MissionLog load(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        MissionLog log = new MissionLog();
        log.book.read(tag);
        return log;
    }

    @Override public CompoundTag save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        return book.write(tag);
    }
}
