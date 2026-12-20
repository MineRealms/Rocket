package cn.minerealms.ImmersiveAstra.dimension;

import cn.minerealms.ImmersiveAstra.flight.FlightMath;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

public record FlightRoute(
        ResourceKey<Level> source,
        ResourceKey<Level> target,
        double sourceBoundaryY,
        double targetBoundaryY,
        FlightEnvironment sourceEnv,
        FlightEnvironment targetEnv,
        boolean ascending,
        boolean legacy) {

    public double offset() {
        return targetBoundaryY - sourceBoundaryY;
    }

    public double altitude(double physicalY, boolean targetSide) {
        return targetSide ? physicalY - targetBoundaryY + sourceBoundaryY : physicalY;
    }

    public static FlightRoute legacy(double threshold, ResourceKey<Level> source) {
        boolean toSpace = source.equals(Level.OVERWORLD);
        ResourceKey<Level> target = toSpace ? SpaceDimension.SPACE_DIMENSION : Level.OVERWORLD;
        double sourceBoundary = toSpace ? threshold : FlightMath.SPACE_ENTRY_HEIGHT;
        double targetBoundary = toSpace ? FlightMath.SPACE_ENTRY_HEIGHT : threshold;
        FlightEnvironment sourceEnv = toSpace ? FlightEnvironment.overworld() : FlightEnvironment.legacySpace();
        FlightEnvironment targetEnv = toSpace ? FlightEnvironment.legacySpace() : FlightEnvironment.overworld();
        return new FlightRoute(source, target, sourceBoundary, targetBoundary, sourceEnv, targetEnv, toSpace, true);
    }
}
