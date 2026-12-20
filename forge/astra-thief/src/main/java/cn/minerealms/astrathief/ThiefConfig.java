package cn.minerealms.astrathief;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

final class ThiefConfig {
    static final int DEFAULT_CHEST_RADIUS = 64;
    private static final int LEGACY_CHEST_RADIUS = 42;
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    private static final ForgeConfigSpec.IntValue CHEST_RADIUS = BUILDER
            .comment("Distance on each axis from the thief when sensing storage in loaded chunks, even behind walls.",
                    "Previous defaults of 42 and 62 use the current default.")
            .defineInRange("chestDetectionRadius", DEFAULT_CHEST_RADIUS, 4, DEFAULT_CHEST_RADIUS);
    static final ForgeConfigSpec.ConfigValue<List<? extends String>> VALUABLE = BUILDER
            .comment("Additional valuable item registry IDs. The blacklist takes precedence.")
            .defineListAllowEmpty(List.of("valuableItems"), List.of(), ThiefConfig::registryId);
    static final ForgeConfigSpec.ConfigValue<List<? extends String>> BLACKLIST = BUILDER
            .comment("Item registry IDs that thieves always leave alone.")
            .defineListAllowEmpty(List.of("blockedItems"), List.of(), ThiefConfig::registryId);
    static final ForgeConfigSpec.ConfigValue<List<? extends String>> PROTECTED_CONTAINERS = BUILDER
            .comment("Block registry IDs that thieves cannot open or excavate.")
            .defineListAllowEmpty(List.of("protectedBlocks"), List.of(), ThiefConfig::registryId);
    static final ForgeConfigSpec SPEC = BUILDER.build();

    static int chestRadius() {
        int configured = CHEST_RADIUS.get();
        return configured == LEGACY_CHEST_RADIUS || configured == 62 ? DEFAULT_CHEST_RADIUS : configured;
    }

    private static boolean registryId(Object value) {
        return value instanceof String name && ResourceLocation.tryParse(name) != null;
    }

    private ThiefConfig() {}
}
