package cn.minerealms.ImmersiveAstra.compat.tacz;

import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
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
    private static final ForgeConfigSpec.BooleanValue VACUUM_BALLISTICS = BUILDER
            .comment("Bullets fired in vacuum keep their speed, and do not drop in weightlessness.")
            .define("vacuumBallistics", true);
    private static final ForgeConfigSpec.BooleanValue VACUUM_HEAT = BUILDER
            .comment("Guns fired in vacuum build up heat and lock until they have cooled.")
            .define("vacuumHeat", true);
    private static final ForgeConfigSpec.BooleanValue VACUUM_SEAL = BUILDER
            .comment("Guns need the HV assembler vacuum seal before they fire in vacuum. Ignored without GregTech.")
            .define("vacuumSeal", true);
    private static final ForgeConfigSpec SPEC = BUILDER.build();

    private static final String VACUUM = "immersiveastra:vacuum";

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
        vacuum();
    }

    private static void vacuum() {
        try {
            listen("GunShootEvent", false);
            listen("GunFireEvent", true);
        } catch (ReflectiveOperationException | LinkageError ex) {
            com.mojang.logging.LogUtils.getLogger().warn("IA could not read TaCZ shots. Vacuum gun rules are off.", ex);
            return;
        }
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST, (net.minecraftforge.event.entity.EntityJoinLevelEvent event) -> {
            if (!event.getLevel().isClientSide && !event.loadedFromDisk() && event.getEntity() instanceof Projectile bullet)
                VacuumFire.spawned(bullet);
        });
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.TickEvent.PlayerTickEvent event) -> {
            if (event.phase == net.minecraftforge.event.TickEvent.Phase.END && event.player instanceof ServerPlayer player)
                VacuumFire.held(player);
        });
    }

    private static void listen(String name, boolean discharge) throws ReflectiveOperationException {
        var type = Class.forName("com.tacz.guns.api.event.common." + name).asSubclass(net.minecraftforge.eventbus.api.Event.class);
        listen(type, type.getMethod("getShooter"), type.getMethod("getGunItemStack"), discharge);
    }

    private static <T extends net.minecraftforge.eventbus.api.Event> void listen(Class<T> type, java.lang.reflect.Method shooter,
                                                                  java.lang.reflect.Method gun, boolean discharge) {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.HIGH, false, type, event -> {
            try {
                if (TaczIntegration.enabled() && VacuumFire.blocks((LivingEntity) shooter.invoke(event),
                        (ItemStack) gun.invoke(event), discharge)) event.setCanceled(true);
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException("Cannot read a TaCZ shot", ex);
            }
        });
    }

    private static void setup(FMLCommonSetupEvent event) { event.enqueueWork(TaczRetrofit::init); }

    private static void tooltip(ItemTooltipEvent event) {
        if (TaczIntegration.retrofitEnabled() && TaczRetrofit.isRetrofitted(event.getItemStack())) {
            event.getToolTip().add(net.minecraft.network.chat.Component.translatable("immersiveastra.tacz.retrofit")
                    .withStyle(net.minecraft.ChatFormatting.AQUA));
        }
        var viewer = event.getEntity();
        VacuumFire.tooltip(event.getItemStack(), event.getToolTip(), viewer == null ? 0 : viewer.level().getGameTime());
    }

    private static void swap(LivingSwapItemsEvent.Hands event) {
        if (event.getEntity() instanceof ServerPlayer player && TaczIntegration.changeAmmo(player))
            event.setCanceled(true);
    }

    static boolean enabled() { return ENABLED.get(); }
    static boolean recoil() { return RECOIL.get(); }
    static boolean retrofit() { return ModList.get().isLoaded("gtceu") && RETROFIT.get(); }
    static boolean vacuumBallistics() { return VACUUM_BALLISTICS.get(); }
    static boolean vacuumHeat() { return VACUUM_HEAT.get(); }
    static boolean vacuumSeal() { return ModList.get().isLoaded("gtceu") && VACUUM_SEAL.get(); }

    static boolean inCabin(LivingEntity entity) {
        var craft = entity.getVehicle();
        return craft instanceof cn.minerealms.ImmersiveAstra.rocket.RocketEntity rocket && rocket.habitableCabin()
                || craft instanceof cn.minerealms.ImmersiveAstra.hv.HvRocketEntity capsule && capsule.habitableCabin()
                || craft instanceof cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity lander && lander.habitableCabin();
    }

    static boolean weightless(LivingEntity entity) {
        return PlanetRegistry.weightless(entity) && !cn.minerealms.ImmersiveAstra.station.StationGravity.hasField(entity);
    }

    static CompoundTag vacuumData(ItemStack gun) {
        return gun.hasTag() ? gun.getTag().getCompound(VACUUM) : new CompoundTag();
    }

    static void editVacuumData(ItemStack gun, java.util.function.Consumer<CompoundTag> change) {
        var tag = vacuumData(gun).copy();
        change.accept(tag);
        gun.getOrCreateTag().put(VACUUM, tag);
    }

    static double gravity(ServerPlayer p) {
        if (cn.minerealms.ImmersiveAstra.station.StationGravity.hasField(p)) return 1;
        if (PlanetRegistry.zeroGravity(p.level())) return PlanetRegistry.weightless(p) ? 0 : 1;
        var env = PlanetRegistry.environment(p.level().dimension());
        return env == null ? PlanetRegistry.gravityScale(p.level()) : env.gravity() / 9.806;
    }
}
