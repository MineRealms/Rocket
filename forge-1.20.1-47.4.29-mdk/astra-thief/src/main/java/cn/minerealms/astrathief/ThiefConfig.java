package cn.minerealms.astrathief;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

final class ThiefConfig {
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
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

    private static boolean registryId(Object value) {
        return value instanceof String name && ResourceLocation.tryParse(name) != null;
    }

    private ThiefConfig() {}
}
