package cn.minerealms.ImmersiveAstra.dimension;

import cn.minerealms.ImmersiveAstra.Config;
import cn.minerealms.ImmersiveAstra.platform.forge.IntegrationService;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

public final class PlanetRegistry {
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
}
