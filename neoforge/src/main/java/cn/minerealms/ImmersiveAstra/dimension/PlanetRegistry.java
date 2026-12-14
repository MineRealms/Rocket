package cn.minerealms.ImmersiveAstra.dimension;

import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import cn.minerealms.ImmersiveAstra.platform.neo.IntegrationService;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

public final class PlanetRegistry {
    private PlanetRegistry() {}

    public static FlightRoute route(ResourceKey<Level> dimension) {
        return IntegrationService.serverCatalog().route(dimension, SpaceRuntime.transitionAltitude());
    }

    public static FlightRoute route(ResourceKey<Level> source, ResourceKey<Level> requestedTarget) {
        return IntegrationService.serverCatalog().route(source, requestedTarget, SpaceRuntime.transitionAltitude());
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

    public static boolean weightless(Level level) {
        var environment = level.isClientSide ? clientEnvironment(level.dimension()) : environment(level.dimension());
        return environment != null && environment.orbitLike() && environment.gravity() == 0;
    }

    public static boolean zeroGravity(Level level) {
        return SpaceRuntime.inSpace(level) || weightless(level) || FlightGravity.expeditionScale(level.dimension().location()) == 0;
    }
}
