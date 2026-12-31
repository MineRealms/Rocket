package cn.minerealms.astrathief;

import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;


public final class LootEvidence {
    public static boolean hasPendingLoot(RandomizableContainerBlockEntity container) {
        return container.getLootTable() != null;
    }

    static boolean locked(BaseContainerBlockEntity container) {
        var level = container.getLevel();
        return level == null || !container.saveWithoutMetadata(level.registryAccess()).getString("Lock").isEmpty();
    }

    private LootEvidence() {}
}
