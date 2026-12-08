package cn.minerealms.ImmersiveAstra.platform.forge;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class IntegrationConfig {
    public enum Backend { AUTO, BUILTIN, GCYR }
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    private static final ForgeConfigSpec.EnumValue<Backend> BACKEND = BUILDER
            .comment("AUTO keeps the world's first successful provider choice. Ad Astra is not implemented yet.")
            .defineEnum("planetBackend", Backend.AUTO);
    private static final ForgeConfigSpec.BooleanValue REPLACE_ROCKETS = BUILDER
            .comment("Replace GCYR assembly/launch/travel with Immersive Astra when the GCYR backend is active.")
            .define("replaceGcyrRockets", true);
    private static final ForgeConfigSpec.BooleanValue CABIN = BUILDER
            .comment("Use the spacecraft cabin for GCYR oxygen and temperature protection.")
            .define("adaptGcyrCabin", true);
    private static final ForgeConfigSpec.BooleanValue VISUALS = BUILDER
            .comment("Enable continuous Earth atmosphere and orbital visuals for the selected provider.")
            .define("earthOrbitVisuals", true);
    public static final ForgeConfigSpec SPEC = BUILDER.build();
    public static volatile Backend backend = Backend.AUTO;
    public static volatile boolean replaceRockets = true, cabin = true, visuals = true;
    public static volatile long revision;

    private IntegrationConfig() {}

    @SubscribeEvent public static void load(ModConfigEvent event) {
        if (event.getConfig().getSpec() != SPEC || event instanceof ModConfigEvent.Unloading) return;
        backend = BACKEND.get();
        replaceRockets = REPLACE_ROCKETS.get();
        cabin = CABIN.get();
        visuals = VISUALS.get();
        revision++;
    }
}
