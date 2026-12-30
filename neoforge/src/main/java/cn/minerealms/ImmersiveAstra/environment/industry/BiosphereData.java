package cn.minerealms.ImmersiveAstra.environment.industry;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

final class BiosphereData extends BiosphereStore {
    static BiosphereData of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(BiosphereData::new, (tag, provider) -> load(tag)), "ia_biosphere");
    }

    private static BiosphereData load(CompoundTag tag) {
        var data = new BiosphereData();
        data.read(tag);
        return data;
    }

    @Override public CompoundTag save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider provider) {
        return write(tag);
    }
}
