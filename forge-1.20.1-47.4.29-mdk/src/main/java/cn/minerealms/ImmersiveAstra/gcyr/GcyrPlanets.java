package cn.minerealms.ImmersiveAstra.gcyr;

import cn.minerealms.ImmersiveAstra.Config;
import cn.minerealms.ImmersiveAstra.dimension.FlightEnvironment;
import cn.minerealms.ImmersiveAstra.dimension.FlightRoute;
import argent_matter.gcyr.api.space.planet.Planet;
import argent_matter.gcyr.data.loader.PlanetData;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Optional;

/** Resolves GCYR datapack planets into flight routes. Only called when GCYR is loaded. */
public final class GcyrPlanets {
    public static final String CURRENT_PLANET_KEY = "gcyr:current_planet";
    /** Mirrors GCYR's private RocketEntity.ORBIT_ALTITUDE. */
    public static final double ORBIT_ARRIVAL_Y = 600.0D;

    private GcyrPlanets() {}

    public static FlightRoute route(ResourceKey<Level> dimension) {
        if (!GcyrBridge.isLoaded()) return null;

        Optional<Planet> surface = PlanetData.getPlanetFromLevel(dimension);
        if (surface.isPresent()) return surfaceToOrbit(surface.get());

        Optional<Planet> orbit = PlanetData.getPlanetFromOrbit(dimension);
        if (orbit.isPresent()) return orbitToSurface(orbit.get());
        return null;
    }

    public static FlightRoute routeTo(ResourceKey<Level> source, ResourceKey<Level> target) {
        if (!GcyrBridge.isLoaded() || source == null) return null;
        if (target == null || target.equals(source)) return route(source);

        FlightEnvironment sourceEnv = environment(source);
        FlightEnvironment targetEnv = environment(target);
        if (sourceEnv == null || targetEnv == null) return null;
        // A planetary launch first arrives in the selected planet's orbit. Its
        // own orbit-to-surface route then handles the deliberate return burn.
        if(sourceEnv.solidSurface()&&targetEnv.solidSurface()) {
            Planet planet=PlanetData.getPlanetFromLevel(target).orElse(null);
            if(planet==null)return null;
            target=planet.orbitDimension();targetEnv=orbit(target);
        }
        double sourceBoundary = sourceEnv.solidSurface()
                ? Math.max(ORBIT_ARRIVAL_Y, Config.flightTransitionAltitude) : ORBIT_ARRIVAL_Y;
        boolean ascending = sourceEnv.solidSurface()||targetEnv.orbitLike();
        return new FlightRoute(source, target, sourceBoundary, ORBIT_ARRIVAL_Y,
                sourceEnv, targetEnv, ascending, false);
    }

    public static FlightEnvironment environment(ResourceKey<Level> dimension) {
        if (!GcyrBridge.isLoaded()) return null;

        Optional<Planet> surface = PlanetData.getPlanetFromLevel(dimension);
        if (surface.isPresent()) return surface(surface.get());

        Optional<Planet> orbit = PlanetData.getPlanetFromOrbit(dimension);
        if (orbit.isPresent()) return orbit(orbit.get().orbitDimension());
        return null;
    }

    public static ResourceKey<Level> destinationFrom(ItemStack stack) {
        if (!GcyrBridge.isLoaded() || stack.isEmpty()
                || !ForgeRegistries.ITEMS.getKey(stack.getItem())
                    .equals(ResourceLocation.fromNamespaceAndPath(GcyrBridge.MOD_ID, "id_chip")))
            return null;
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(CURRENT_PLANET_KEY)) return null;
        ResourceLocation location = ResourceLocation.tryParse(tag.getString(CURRENT_PLANET_KEY));
        if (location == null) return null;
        return ResourceKey.create(Registries.DIMENSION, location);
    }

    private static FlightRoute surfaceToOrbit(Planet planet) {
        return new FlightRoute(planet.dimension(), planet.orbitDimension(),
                Math.max(ORBIT_ARRIVAL_Y, Config.flightTransitionAltitude), ORBIT_ARRIVAL_Y,
                surface(planet), orbit(planet.orbitDimension()), true, false);
    }

    private static FlightRoute orbitToSurface(Planet planet) {
        return new FlightRoute(planet.orbitDimension(), planet.dimension(),
                ORBIT_ARRIVAL_Y, ORBIT_ARRIVAL_Y,
                orbit(planet.orbitDimension()), surface(planet), false, false);
    }

    private static FlightEnvironment surface(Planet planet) {
        return new FlightEnvironment(planet.dimension(), true, false, planet.gravity(),
                FlightEnvironment.EARTH_RADIUS, FlightEnvironment.EARTH_MU,
                planet.hasAtmosphere(), planet.dimension().location());
    }

    private static FlightEnvironment orbit(ResourceKey<Level> dimension) {
        return new FlightEnvironment(dimension, false, true, 0.0D,
                FlightEnvironment.EARTH_RADIUS, FlightEnvironment.EARTH_MU,
                false, dimension.location());
    }
}
