package cn.minerealms.ImmersiveAstra.belt.life;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

final class BeltLog extends SavedData {
    private static final String FILE = "immersiveastra_belt_contacts";
    final BeltEncounters.Sites sites = new BeltEncounters.Sites(this::setDirty);
    static BeltEncounters.Sites sites(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(BeltLog::new, BeltLog::load), FILE).sites;
    }

    private static BeltLog load(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        BeltLog log = new BeltLog();
        log.sites.read(tag);
        return log;
    }

    @Override public CompoundTag save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        return sites.write(tag);
    }
}
