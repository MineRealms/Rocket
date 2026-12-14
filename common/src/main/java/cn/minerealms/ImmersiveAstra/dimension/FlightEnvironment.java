package cn.minerealms.ImmersiveAstra.dimension;

import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

public record FlightEnvironment(
        ResourceKey<Level> dimension,
        boolean solidSurface,
        boolean orbitLike,
        double gravity,
        double radius,
        double mu,
        boolean atmosphere,
        ResourceLocation skyEffects) {

    public static final double EARTH_RADIUS = 6_371_000.0;
    public static final double EARTH_MU = 3.986004418E14;

    public static FlightEnvironment overworld() {
        return new FlightEnvironment(Level.OVERWORLD, true, false, 9.806D,
                EARTH_RADIUS, EARTH_MU, true, Level.OVERWORLD.location());
    }

    public static FlightEnvironment legacySpace() {
        return new FlightEnvironment(SpaceDimension.SPACE_DIMENSION, false, true, 0.0D,
                EARTH_RADIUS, EARTH_MU, false, SpaceDimension.SPACE_DIMENSION.location());
    }
}
