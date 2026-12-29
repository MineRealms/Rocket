package cn.minerealms.ImmersiveAstra.frontier.proxima;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

final class HabitatData extends Habitat {
    private final ServerLevel level;

    HabitatData(ServerLevel level) {
        this.level = level;
    }

    static HabitatData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(() -> new HabitatData(level), (tag, registries) -> load(level, tag)),
                "immersiveastra_proxima_habitat");
    }

    private static HabitatData load(ServerLevel level, CompoundTag tag) {
        var data = new HabitatData(level);
        data.read(tag);
        return data;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return write(tag, level.getGameTime());
    }

    static boolean powered(ItemStack battery) {
        return ModList.get().isLoaded("gtceu") && CultivationPower.discharge(battery);
    }
}
