package cn.minerealms.ImmersiveAstra.flight;

public final class AscentProfile {
    public static final double DEFAULT_TRANSITION_ALTITUDE = 8000;
    public static final double SEA_LEVEL = 64;
    private static final double REFERENCE_SPAN = 1536;

    private AscentProfile() {}

    public static double progress(double altitude, double threshold) {
        if (!Double.isFinite(altitude) || !Double.isFinite(threshold) || threshold <= SEA_LEVEL) return 0;
        return Math.max(0, Math.min(1, (altitude - SEA_LEVEL) / (threshold - SEA_LEVEL)));
    }

    /** Retains the validated near-orbit optical scale while moving the physical boundary. */
    public static double referenceHeight(double altitude, double threshold) {
        return SEA_LEVEL + REFERENCE_SPAN * progress(altitude, threshold);
    }

    public static float orbitalLight(double altitude, double threshold) {
        return FlightMath.smoothRange(referenceHeight(altitude, threshold), 1240, 1400);
    }

    public static float clouds(double altitude) {
        return 1 - FlightMath.smoothRange(altitude, 320, 1800);
    }

    public static double terrainHeight(double altitude, double threshold) {
        double reference = referenceHeight(altitude, threshold);
        double physical = Math.max(1, Math.min(altitude, threshold) - SEA_LEVEL);
        double optical = Math.max(1, reference - SEA_LEVEL);
        float compression = FlightMath.smoothRange(reference, 900, 1400);
        return physical + (optical - physical) * compression;
    }
}
