package cn.minerealms.ImmersiveAstra.compat.tacz;

import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.event.entity.living.LivingSwapItemsEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

public final class TaczPlatform {
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    private static final ForgeConfigSpec.BooleanValue ENABLED = BUILDER
            .comment("Enable IA gun and ammo data, recipes and TaCZ compatibility. Restart after changing.")
            .define("enabled", true);
    private static final ForgeConfigSpec.BooleanValue RECOIL = BUILDER
            .comment("Replace native shooter push in reduced gravity. Never stacks with the original push.")
            .define("spaceRecoil", true);
    private static final ForgeConfigSpec.BooleanValue RETROFIT = BUILDER
            .comment("Enable the optional GT assembler space retrofit and its recoil bonus.")
            .define("gregtechRetrofit", false);
    private static final ForgeConfigSpec SPEC = BUILDER.build();

    private TaczPlatform() {}

    public static void register(IEventBus bus, net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext context) {
        // The saved retrofit ingredient is needed with GT even when TaCZ is absent.
        // Resolving TaczRetrofit without GT also resolves GT's recipe capability classes.
        if (ModList.get().isLoaded("gtceu")) bus.addListener(TaczPlatform::setup);
        if (!ModList.get().isLoaded("tacz")) return;
        context
                .registerConfig(ModConfig.Type.COMMON, SPEC, "immersiveastra-tacz.toml");
        TaczIntegration.load();
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(TaczPlatform::swap);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(TaczPlatform::tooltip);
    }

    private static void setup(FMLCommonSetupEvent event) { event.enqueueWork(TaczRetrofit::init); }

    private static void tooltip(ItemTooltipEvent event) {
        if (TaczIntegration.retrofitEnabled() && TaczRetrofit.isRetrofitted(event.getItemStack())) {
            event.getToolTip().add(net.minecraft.network.chat.Component.translatable("immersiveastra.tacz.retrofit")
                    .withStyle(net.minecraft.ChatFormatting.AQUA));
        }
    }

    private static void swap(LivingSwapItemsEvent.Hands event) {
        if (event.getEntity() instanceof ServerPlayer player && TaczIntegration.changeAmmo(player))
            event.setCanceled(true);
    }

    static boolean enabled() { return ENABLED.get(); }
    static boolean recoil() { return RECOIL.get(); }
    static boolean retrofit() { return ModList.get().isLoaded("gtceu") && RETROFIT.get(); }

    static double gravity(ServerPlayer p) {
        if (cn.minerealms.ImmersiveAstra.station.StationGravity.hasField(p)) return 1;
        if (PlanetRegistry.zeroGravity(p.level())) return PlanetRegistry.weightless(p) ? 0 : 1;
        var env = PlanetRegistry.environment(p.level().dimension());
        return env == null ? PlanetRegistry.gravityScale(p.level()) : env.gravity() / 9.806;
    }
}
