package cn.minerealms.ImmersiveAstra.compat.tacz;

import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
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
    private static final ModConfigSpec.BooleanValue VACUUM_BALLISTICS = BUILDER
            .comment("Bullets fired in vacuum keep their speed, and do not drop in weightlessness.")
            .define("vacuumBallistics", true);
    private static final ModConfigSpec.BooleanValue VACUUM_HEAT = BUILDER
            .comment("Guns fired in vacuum build up heat and lock until they have cooled.")
            .define("vacuumHeat", true);
    private static final ModConfigSpec.BooleanValue VACUUM_SEAL = BUILDER
            .comment("Guns need the HV assembler vacuum seal before they fire in vacuum. Ignored without GregTech.")
            .define("vacuumSeal", true);
    private static final ModConfigSpec SPEC = BUILDER.build();

    private static final String VACUUM = "immersiveastra:vacuum";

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
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, (net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event) -> {
            if (!event.getLevel().isClientSide && !event.loadedFromDisk() && event.getEntity() instanceof Projectile bullet)
                VacuumFire.spawned(bullet);
        });
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) -> {
            if (event.getEntity() instanceof ServerPlayer player) VacuumFire.held(player);
        });
    }

    private static void listen(String name, boolean discharge) throws ReflectiveOperationException {
        var type = Class.forName("com.tacz.guns.api.event.common." + name).asSubclass(net.neoforged.bus.api.Event.class);
        listen(type, type.getMethod("getShooter"), type.getMethod("getGunItemStack"), discharge);
    }

    private static <T extends net.neoforged.bus.api.Event> void listen(Class<T> type, java.lang.reflect.Method shooter,
                                                                  java.lang.reflect.Method gun, boolean discharge) {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGH, false, type, event -> {
            try {
                if (TaczIntegration.enabled() && VacuumFire.blocks((LivingEntity) shooter.invoke(event),
                        (ItemStack) gun.invoke(event), discharge)) ((net.neoforged.bus.api.ICancellableEvent) event).setCanceled(true);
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
    static boolean retrofit() { return RETROFIT.get(); }
    static boolean vacuumBallistics() { return VACUUM_BALLISTICS.get(); }
    static boolean vacuumHeat() { return VACUUM_HEAT.get(); }
    static boolean vacuumSeal() { return ModList.get().isLoaded("gtceu") && VACUUM_SEAL.get(); }

    static boolean inCabin(LivingEntity entity) {
        var craft = entity.getVehicle();
        return craft instanceof cn.minerealms.ImmersiveAstra.hv.FlightRocket
                || craft instanceof cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity lander && lander.habitableCabin();
    }

    static boolean weightless(LivingEntity entity) {
        return PlanetRegistry.weightless(entity.level()) && !cn.minerealms.ImmersiveAstra.space.SpaceRuntime.hasGravityField(entity);
    }

    static CompoundTag vacuumData(ItemStack gun) {
        var data = gun.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        return data == null || !data.contains(VACUUM) ? new CompoundTag() : data.copyTag().getCompound(VACUUM);
    }

    static void editVacuumData(ItemStack gun, java.util.function.Consumer<CompoundTag> change) {
        var tag = vacuumData(gun);
        change.accept(tag);
        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, gun,
                root -> root.put(VACUUM, tag));
    }

    static double gravity(ServerPlayer p) {
        if (cn.minerealms.ImmersiveAstra.space.SpaceRuntime.hasGravityField(p)) return 1;
        if (PlanetRegistry.zeroGravity(p.level())) return 0;
        var env = PlanetRegistry.environment(p.level().dimension());
        return env == null ? cn.minerealms.ImmersiveAstra.dimension.FlightGravity.expeditionScale(p.level().dimension().location()) : env.gravity() / 9.806;
    }
}
