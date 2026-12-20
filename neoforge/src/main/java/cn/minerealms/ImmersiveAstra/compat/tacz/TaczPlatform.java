package cn.minerealms.ImmersiveAstra.compat.tacz;

import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.event.entity.living.LivingSwapItemsEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

public final class TaczPlatform {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    private static final ModConfigSpec.BooleanValue ENABLED = BUILDER
            .comment("Enable IA gun and ammo data, recipes and TaCZ compatibility. Restart after changing.")
            .define("enabled", true);
    private static final ModConfigSpec.BooleanValue RECOIL = BUILDER
            .comment("Replace native shooter push in reduced gravity. Never stacks with the original push.")
            .define("spaceRecoil", true);
    private static final ModConfigSpec.BooleanValue RETROFIT = BUILDER
            .comment("Enable the optional GT assembler space retrofit and its recoil bonus.")
            .define("gregtechRetrofit", false);
    private static final ModConfigSpec SPEC = BUILDER.build();

    private TaczPlatform() {}

    public static void register(IEventBus bus) {
        TaczRetrofit.register(bus);
        bus.addListener(TaczPlatform::setup);
        if (!ModList.get().isLoaded("tacz")) return;
        ModList.get().getModContainerById("immersiveastra").orElseThrow()
                .registerConfig(ModConfig.Type.COMMON, SPEC, "immersiveastra-tacz.toml");
        TaczIntegration.load();
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(TaczPlatform::swap);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(TaczPlatform::tooltip);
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
    static boolean retrofit() { return RETROFIT.get(); }

    static double gravity(ServerPlayer p) {
        if (cn.minerealms.ImmersiveAstra.space.SpaceRuntime.hasGravityField(p)) return 1;
        if (PlanetRegistry.zeroGravity(p.level())) return 0;
        var env = PlanetRegistry.environment(p.level().dimension());
        return env == null ? cn.minerealms.ImmersiveAstra.dimension.FlightGravity.expeditionScale(p.level().dimension().location()) : env.gravity() / 9.806;
    }
}
