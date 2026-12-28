package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.client.flight.ClientFlightState;
import cn.minerealms.ImmersiveAstra.core.body.DimensionBinding;
import cn.minerealms.ImmersiveAstra.core.celestial.EarthViewScale;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity;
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

    public static boolean ridingElevator() {
        var player = Minecraft.getInstance().player;
        return (player != null && player.getVehicle() instanceof ElevatorCabinEntity)
                || Double.isFinite(FlightSky.elevatorHeight());
    }

    private static double altitudeMetres(double altitude) {
        var client = Minecraft.getInstance();
        if (client.player != null && client.player.getVehicle() instanceof ElevatorCabinEntity cabin) {
            return EarthViewScale.elevatorAltitudeMetres(
                    cabin.distanceUp(client.gameRenderer.getMainCamera().getPosition().y), ElevatorCabinEntity.LENGTH);
        }
        double retained = FlightSky.elevatorHeight();
        return EarthViewScale.ascentAltitudeMetres(Double.isFinite(retained) ? retained : altitude,
                ClientFlightState.transitionAltitude());
    }

    public static Vector3f earth(double altitude) {
        if (!ridingElevator() && ClientStationScene.active()) return ClientStationScene.earth();
        var fallback = new Vector3f(0, -(float) EarthViewScale.earthDistanceRadii(altitudeMetres(altitude)), 0);
        return ClientStationScene.transitionalEarth(fallback);
    }

    public static float altitudeKm(double altitude) {
        return (float) Math.max(.001, altitudeMetres(altitude) / 1000);
    }

    public static double elevatorAscentCoordinate() {
        return EarthViewScale.ascentCoordinate(altitudeMetres(0), ClientFlightState.transitionAltitude());
    }

    public static double weatherAltitude(double physicalY) {
        return ridingElevator() ? elevatorAscentCoordinate() : physicalY;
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
