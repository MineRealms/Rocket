package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.platform.forge.IntegrationConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

final class IndustryData extends SavedData {
    final EcoGrid grid = new EcoGrid();
    final IndustryMap map = new IndustryMap();
    static IndustryData of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(IndustryData::load, IndustryData::new, "ia_industry");
    }
    static IndustrialLoad.Mode mode() {return IntegrationConfig.industry;}
    static boolean patrols() {return IntegrationConfig.industrialPatrols;}
    private static IndustryData load(CompoundTag tag) {
        IndustryData data = new IndustryData();
        data.map.load(tag);
        data.grid.load(tag);
        return data;
    }
    @Override public CompoundTag save(CompoundTag tag) { grid.save(tag); return map.save(tag); }
}
