package cn.minerealms.ImmersiveAstra.dimension;

import cn.minerealms.ImmersiveAstra.Config;
import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.platform.forge.IntegrationService;
import cn.minerealms.ImmersiveAstra.space.SpaceFields;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

public final class PlanetRegistry {
    public static final ResourceKey<Level> LUNAR_SURFACE = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath("gcyr", "luna"));
    public static final double LUNAR_GRAVITY_SCALE = 1.0 / 6.0;
    public static final TagKey<EntityType<?>> GRAVITY_ANCHORED = TagKey.create(Registries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath(IA.MODID, "gravity_anchored"));

    private PlanetRegistry() {}

    public static FlightRoute route(ResourceKey<Level> dimension) {
        return IntegrationService.serverCatalog().route(dimension, Config.flightTransitionAltitude);
    }

    public static FlightRoute route(ResourceKey<Level> source, ResourceKey<Level> requestedTarget) {
        return IntegrationService.serverCatalog().route(source, requestedTarget, Config.flightTransitionAltitude);
    }

    public static FlightEnvironment environment(ResourceKey<Level> dimension) {
        return IntegrationService.serverCatalog().environment(dimension);
    }

    public static FlightRoute clientRoute(ResourceKey<Level> dimension, double threshold) {
        return IntegrationService.clientCatalog().route(dimension, threshold);
    }

    public static FlightEnvironment clientEnvironment(ResourceKey<Level> dimension) {
        return IntegrationService.clientCatalog().environment(dimension);
    }

    public static boolean vacuum(Level level) {
        var environment = level.isClientSide ? clientEnvironment(level.dimension()) : environment(level.dimension());
        return environment != null && !environment.atmosphere();
    }

    public static boolean weightless(Entity entity) {
        return zeroGravity(entity.level()) && !entity.getType().is(GRAVITY_ANCHORED)
                && !SpaceFields.gravity(entity.level(), entity.blockPosition());
    }

    public static double gravityScale(Entity entity) {
        Level level = entity.level();
        double ambient = gravityScale(level);
        if (entity.getType().is(GRAVITY_ANCHORED)) return ambient == 0 ? 1.0 : ambient;
        if (ambient != 0 && !weightless(level)) return ambient;
        int percent = SpaceFields.gravityPercent(level, entity.blockPosition());
        return percent == 0 ? 1.0 : percent / 100.0;
    }

    public static double gravityScale(Level level) {
        return LUNAR_SURFACE.equals(level.dimension()) ? LUNAR_GRAVITY_SCALE
                : FlightGravity.expeditionScale(level.dimension().location());
    }

    public static boolean zeroGravity(Level level) {
        return gravityScale(level) == 0 || weightless(level);
    }

    public static boolean weightless(Level level) {
        var environment = level.isClientSide ? clientEnvironment(level.dimension()) : environment(level.dimension());
        return environment != null && environment.orbitLike() && environment.gravity() == 0;
    }
}
