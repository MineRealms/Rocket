package cn.minerealms.ImmersiveAstra.dimension;

import cn.minerealms.ImmersiveAstra.Config;
import cn.minerealms.ImmersiveAstra.gcyr.GcyrPlanets;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

public final class PlanetRegistry {
    private PlanetRegistry() {}

    public static FlightRoute route(ResourceKey<Level> dimension) {
        if (dimension.equals(Level.OVERWORLD) || dimension.equals(SpaceDimension.SPACE_DIMENSION)) {
            return FlightRoute.legacy(Config.flightTransitionAltitude, dimension);
        }
        return GcyrPlanets.route(dimension);
    }

    public static FlightRoute route(ResourceKey<Level> source, ResourceKey<Level> requestedTarget) {
        if (requestedTarget != null && !requestedTarget.equals(source)) {
            return GcyrPlanets.routeTo(source, requestedTarget);
        }
        return route(source);
    }

    public static FlightEnvironment environment(ResourceKey<Level> dimension) {
        if (dimension.equals(Level.OVERWORLD)) return FlightEnvironment.overworld();
        if (dimension.equals(SpaceDimension.SPACE_DIMENSION)) return FlightEnvironment.legacySpace();
        return GcyrPlanets.environment(dimension);
    }
}
