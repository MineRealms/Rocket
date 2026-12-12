package cn.minerealms.ImmersiveAstra.core.celestial;

import org.hipparchus.geometry.euclidean.threed.Vector3D;

/** Pure query: consumes no fluid, energy or GT recipe state. */
public final class SolarPower {
    private SolarPower() {}

    public static double watts(CelestialObservation sky, Vector3D normal, double area, double efficiency,
                               double localVisibility) {
        if (sky == null || normal == null || normal.isNaN() || normal.isInfinite() || normal.getNormSq() == 0
                || !Double.isFinite(area) || area < 0 || !Double.isFinite(efficiency) || efficiency < 0 || efficiency > 1
                || !Double.isFinite(localVisibility) || localVisibility < 0 || localVisibility > 1)
            throw new IllegalArgumentException("Invalid solar array input");
        double incidence = Math.max(0, Vector3D.dotProduct(normal.normalize(), sky.starDirection()));
        double output = area * efficiency * sky.irradiance() * incidence * sky.visibleFraction() * localVisibility;
        if (!Double.isFinite(output)) throw new IllegalArgumentException("Solar output overflow");
        return output;
    }
}
