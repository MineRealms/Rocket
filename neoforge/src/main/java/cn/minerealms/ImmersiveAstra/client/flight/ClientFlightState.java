package cn.minerealms.ImmersiveAstra.client.flight;

import cn.minerealms.ImmersiveAstra.dimension.*;
import cn.minerealms.ImmersiveAstra.flight.*;
import cn.minerealms.ImmersiveAstra.platform.neo.IntegrationService;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

public final class ClientFlightState {
    public static double transitionAltitude() {
        var state = IntegrationService.clientSnapshot();
        return state == null ? AscentProfile.DEFAULT_TRANSITION_ALTITUDE : state.threshold();
    }
    public static double altitude(float partialTick) {
        var player = Minecraft.getInstance().player;
        if (player == null) return 0;
        if (player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.hv.FlightRocket rocket)
            return rocket.flightAltitude();
        return altitude(player.getPosition(partialTick).y, player.level().dimension());
    }
    private static double altitude(double physicalY, ResourceKey<Level> dimension) {
        double threshold = transitionAltitude();
        FlightRoute route = PlanetRegistry.clientRoute(dimension, threshold);
        if (route == null) return physicalY;
        if (route.legacy()) return FlightMath.altitude(physicalY,
                dimension.equals(SpaceDimension.SPACE_DIMENSION), threshold);
        return route.altitude(physicalY, dimension.equals(route.target()));
    }

}
