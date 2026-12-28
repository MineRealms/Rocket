package cn.minerealms.ImmersiveAstra.platform.neo;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.environment.industry.IndustrialLoad.Mode;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.config.ModConfigEvent;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class IntegrationConfig {
    public enum Backend { AUTO, BUILTIN, GCYR }
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    private static final ModConfigSpec.EnumValue<Backend> BACKEND = BUILDER
            .comment("AUTO keeps the world's first successful provider choice. Ad Astra is not implemented yet.")
            .defineEnum("planetBackend", Backend.AUTO);
    private static final ModConfigSpec.BooleanValue REPLACE_ROCKETS = BUILDER
            .comment("Replace GCYR assembly/launch/travel with Immersive Astra when the GCYR backend is active.")
            .define("replaceGcyrRockets", false);
    private static final ModConfigSpec.BooleanValue CABIN = BUILDER
            .comment("Use the spacecraft cabin for GCYR oxygen and temperature protection.")
            .define("adaptGcyrCabin", true);
    private static final ModConfigSpec.BooleanValue VISUALS = BUILDER
            .comment("Enable continuous Earth atmosphere and orbital visuals for the selected provider.")
            .define("earthOrbitVisuals", true);
    private static final ModConfigSpec.EnumValue<Mode> INDUSTRY = BUILDER
            .comment("Industrial consequences: monitoring only, reversible losses, or stronger wear.")
            .defineEnum("industrialEnvironment", Mode.INDUSTRIAL);
    private static final ModConfigSpec.BooleanValue PATROLS = BUILDER
            .comment("Existing hostile garrisons may investigate industrial pressure. Respects peaceful and spawn rules.")
            .define("industrialPatrols", true);
    public static volatile Mode industry = Mode.INDUSTRIAL;
    public static volatile boolean industrialPatrols = true;
    public static final ModConfigSpec SPEC = BUILDER.build();
    public static volatile Backend backend = Backend.AUTO;
    public static volatile boolean replaceRockets = false, cabin = true, visuals = true;
    public static volatile long revision;

    private IntegrationConfig() {}

    @SubscribeEvent public static void load(ModConfigEvent event) {
        if (event.getConfig().getSpec() != SPEC || event instanceof ModConfigEvent.Unloading) return;
        backend = BACKEND.get();
        replaceRockets = REPLACE_ROCKETS.get();
        cabin = CABIN.get();
        visuals = VISUALS.get();
        industry = INDUSTRY.get();
        industrialPatrols = PATROLS.get();
        revision++;
    }
}
