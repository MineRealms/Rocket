package cn.minerealms.ImmersiveAstra.belt.ruins;

import cn.minerealms.ImmersiveAstra.IA;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

public final class RuinPlatform extends RuinLedger {
    private static final String FILE = "immersiveastra_belt_salvage_sites";

    public static void register() {
        registerParts(IA.BLOCKS::register, IA.ITEMS::register);
    }

    static boolean loaded(String id) {
        return net.minecraftforge.fml.ModList.get().isLoaded(id);
    }

    static RuinLedger ledger(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(RuinPlatform::read, RuinPlatform::new, FILE);
    }

    private static RuinPlatform read(CompoundTag tag) {
        var result = new RuinPlatform();
        result.restore(tag);
        return result;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        return persist(tag);
    }
}
