package cn.minerealms.ImmersiveAstra.belt.ruins;

import cn.minerealms.ImmersiveAstra.Astra;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.HolderLookup;

public final class RuinPlatform extends RuinLedger {
    private static final String FILE = "immersiveastra_belt_salvage_sites";

    public static void register() {
        registerParts(Astra.BLOCKS::register, Astra.ITEMS::register);
    }

    static boolean loaded(String id) {
        return net.neoforged.fml.ModList.get().isLoaded(id);
    }

    static RuinLedger ledger(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(RuinPlatform::new, RuinPlatform::read), FILE);
    }

    private static RuinPlatform read(CompoundTag tag, HolderLookup.Provider registries) {
        var result = new RuinPlatform();
        result.restore(tag);
        return result;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return persist(tag);
    }
}
