package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.platform.neo.IntegrationConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

final class IndustryData extends SavedData {
    final EcoGrid grid = new EcoGrid();
    final IndustryMap map = new IndustryMap();
    static IndustryData of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(IndustryData::new, (tag,provider)->load(tag)), "ia_industry");
    }
    static IndustrialLoad.Mode mode() {return IntegrationConfig.industry;}
    static boolean patrols() {return IntegrationConfig.industrialPatrols;}
    private static IndustryData load(CompoundTag tag) {
        IndustryData data = new IndustryData();
        data.map.load(tag);
        data.grid.load(tag);
        return data;
    }
    @Override public CompoundTag save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider provider) { grid.save(tag); return map.save(tag); }
}
