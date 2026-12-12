package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.client.flight.ClientFlightState;
import cn.minerealms.ImmersiveAstra.core.body.DimensionBinding;
import cn.minerealms.ImmersiveAstra.platform.neo.IntegrationService;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** Earth has one visual altitude coordinate across both optional orbit implementations. */
public final class EarthOrbitVisuals {
    private EarthOrbitVisuals() {}

    public static boolean orbit(ResourceKey<Level> dimension) {
        DimensionBinding binding = binding(dimension);
        return binding != null && !binding.surface();
    }

    public static boolean supported(ResourceKey<Level> dimension) {
        return binding(dimension) != null;
    }

    public static boolean handoff(ResourceKey<Level> source, ResourceKey<Level> target) {
        DimensionBinding from = binding(source), to = binding(target);
        return from != null && to != null && from.surface() != to.surface();
    }

    public static double altitude(double physicalY, ResourceKey<Level> dimension) {
        var player = net.minecraft.client.Minecraft.getInstance().player;
        if (player != null && player.level().dimension().equals(dimension)
                && player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.hv.FlightRocket rocket)
            return rocket.flightAltitude();
        double threshold = ClientFlightState.transitionAltitude();
        DimensionBinding binding = binding(dimension);
        return binding != null && !binding.surface() ? physicalY - binding.orbitEntryY() + threshold : physicalY;
    }

    private static DimensionBinding binding(ResourceKey<Level> dimension) {
        if (!IntegrationService.clientEarthVisuals()) return null;
        DimensionBinding binding = IntegrationService.clientCatalog().binding(dimension);
        return binding != null && binding.earthVisuals() ? binding : null;
    }
}
