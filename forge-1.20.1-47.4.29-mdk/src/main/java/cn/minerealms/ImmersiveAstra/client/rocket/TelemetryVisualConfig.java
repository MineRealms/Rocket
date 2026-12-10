package cn.minerealms.ImmersiveAstra.client.rocket;

import net.minecraftforge.common.ForgeConfigSpec;

public final class TelemetryVisualConfig {
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    private static final ForgeConfigSpec.BooleanValue MODELS = BUILDER
            .comment("Render the telemetry center's Blender models when both Assimp scenes are available.")
            .define("telemetryCenterModels", true);
    public static final ForgeConfigSpec SPEC = BUILDER.build();

    private TelemetryVisualConfig() {}
    static boolean enabled() { return MODELS.get(); }
}
