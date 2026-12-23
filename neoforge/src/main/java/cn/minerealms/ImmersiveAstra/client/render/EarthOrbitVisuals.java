package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.client.flight.ClientFlightState;
import cn.minerealms.ImmersiveAstra.core.body.DimensionBinding;
import cn.minerealms.ImmersiveAstra.core.celestial.EarthViewScale;
import net.minecraft.client.Minecraft;
import org.joml.Vector3f;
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

    private static double altitudeMetres(double altitude) {
        var client = Minecraft.getInstance();
        if (client.player != null && client.player.getVehicle()
                instanceof cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity cabin) {
            double height = EarthViewScale.elevatorAltitudeMetres(
                    cabin.distanceUp(client.gameRenderer.getMainCamera().getPosition().y),
                    cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity.LENGTH);
            return height;
        }
        return EarthViewScale.ascentAltitudeMetres(altitude, ClientFlightState.transitionAltitude());
    }

    public static Vector3f earth(double altitude) {
        var player = Minecraft.getInstance().player;
        boolean elevator = player != null && player.getVehicle()
                instanceof cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity;
        if (!elevator && ClientStationScene.active()) return ClientStationScene.earth();
        return new Vector3f(0, -(float) EarthViewScale.earthDistanceRadii(altitudeMetres(altitude)), 0);
    }

    public static float altitudeKm(double altitude) {
        return (float) Math.max(.001, altitudeMetres(altitude) / 1000);
    }

    public static double elevatorAscentCoordinate() {
        return EarthViewScale.ascentCoordinate(altitudeMetres(0), ClientFlightState.transitionAltitude());
    }

    public static double weatherAltitude(double physicalY) {
        var player = Minecraft.getInstance().player;
        return player != null && player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity
                ? elevatorAscentCoordinate() : physicalY;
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
