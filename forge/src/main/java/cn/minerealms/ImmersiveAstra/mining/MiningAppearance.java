package cn.minerealms.ImmersiveAstra.mining;

import net.minecraftforge.common.ForgeConfigSpec;

public final class MiningAppearance {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ASSIMP;

    static {
        var config = new ForgeConfigSpec.Builder();
        ASSIMP = config.comment("Render the Blender assemblies on formed mining rigs when AssimpLoader is available.")
                .define("assimpMiningRigs", true);
        SPEC = config.build();
    }

    private MiningAppearance() {}
}
