package cn.minerealms.ImmersiveAstra.gcyr;

import cn.minerealms.ImmersiveAstra.Config;
import cn.minerealms.ImmersiveAstra.core.body.DestinationResolver;
import cn.minerealms.ImmersiveAstra.dimension.FlightEnvironment;
import cn.minerealms.ImmersiveAstra.dimension.FlightRoute;
import cn.minerealms.ImmersiveAstra.platform.forge.IntegrationService;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Legacy server API shim. New consumers use PlanetRegistry and DestinationResolver. */
@Deprecated
public final class GcyrPlanets {
    public static final String CURRENT_PLANET_KEY = "gcyr:current_planet";
    public static final double ORBIT_ARRIVAL_Y = 600.0D;

    private GcyrPlanets() {}

    public static FlightRoute route(ResourceKey<Level> dimension) {
        var catalog = IntegrationService.serverCatalog();
        var from = catalog.binding(dimension, "gcyr");
        return from == null ? null : catalog.route(dimension, from.counterpart(), Config.flightTransitionAltitude);
    }

    public static FlightRoute routeTo(ResourceKey<Level> source, ResourceKey<Level> target) {
        return target == null || target.equals(source) ? route(source)
                : IntegrationService.serverCatalog().route(source, target, Config.flightTransitionAltitude);
    }

    public static FlightEnvironment environment(ResourceKey<Level> dimension) {
        var entry = IntegrationService.serverCatalog().binding(dimension, "gcyr");
        return entry == null ? null : entry.environment();
    }

    public static ResourceKey<Level> destinationFrom(ItemStack stack) {
        return DestinationResolver.fromItem(stack);
    }
}
