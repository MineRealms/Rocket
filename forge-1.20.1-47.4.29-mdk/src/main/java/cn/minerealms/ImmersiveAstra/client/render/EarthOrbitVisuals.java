package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.client.flight.ClientFlightState;
import cn.minerealms.ImmersiveAstra.dimension.SpaceDimension;
import cn.minerealms.ImmersiveAstra.flight.FlightMath;
import cn.minerealms.ImmersiveAstra.gcyr.GcyrPlanets;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.Level;

/** Earth has one visual altitude coordinate across both optional orbit implementations. */
public final class EarthOrbitVisuals {
    public static final ResourceLocation GCYR_ORBIT_ID = ResourceLocation.fromNamespaceAndPath("gcyr", "overworld_orbit");
    public static final ResourceKey<Level> GCYR_ORBIT = ResourceKey.create(Registries.DIMENSION, GCYR_ORBIT_ID);

    private EarthOrbitVisuals() {}

    public static boolean orbit(ResourceKey<Level> dimension) {
        return dimension.equals(SpaceDimension.SPACE_DIMENSION) || dimension.equals(GCYR_ORBIT);
    }

    public static boolean supported(ResourceKey<Level> dimension) {
        return dimension.equals(Level.OVERWORLD) || orbit(dimension);
    }

    public static boolean handoff(ResourceKey<Level> source, ResourceKey<Level> target) {
        return source.equals(Level.OVERWORLD) && orbit(target)
                || orbit(source) && target.equals(Level.OVERWORLD);
    }

    public static double altitude(double physicalY, ResourceKey<Level> dimension) {
        double threshold = ClientFlightState.transitionAltitude();
        if (dimension.equals(GCYR_ORBIT)) return physicalY - GcyrPlanets.ORBIT_ARRIVAL_Y + threshold;
        return FlightMath.altitude(physicalY, dimension.equals(SpaceDimension.SPACE_DIMENSION), threshold);
    }
}
