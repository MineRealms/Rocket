package cn.minerealms.ImmersiveAstra.core.celestial;

import org.hipparchus.geometry.euclidean.threed.Vector3D;

/** Pure query: consumes no fluid, energy or GT recipe state. */
public final class SolarPower {
    private SolarPower() {}

    /** 1 J = 1 EU for IA ground arrays. Keep fractions below 1 EU/t, never buffer rejected energy. */
    public record Credit(long whole,double remainder) {}
    public static Credit credit(double watts,int ticks,double carry) {
        if (ticks<1 || ticks>20 || !(carry>=0 && carry<1)) throw new IllegalArgumentException("Invalid integration interval");
        if (!Double.isFinite(watts) || watts<=0) return new Credit(0,carry);
        double amount=Math.min(480,watts/20)*ticks+carry;
        long units=(long)Math.floor(amount);
        return new Credit(units,amount-units);
    }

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
