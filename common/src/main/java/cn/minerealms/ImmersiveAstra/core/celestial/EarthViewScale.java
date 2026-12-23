package cn.minerealms.ImmersiveAstra.core.celestial;

/** Converts compressed travel coordinates to observer heights above the reference sphere, in metres. */
public final class EarthViewScale {
    public static final double EARTH_RADIUS_METRES = 6_371_000;
    public static final double ISS_ALTITUDE_METRES = 400_000;
    public static final double GEO_ALTITUDE_METRES = 35_786_000;
    private static final double SEA_LEVEL = 64;

    private EarthViewScale() {}

    public static double ascentAltitudeMetres(double altitude, double threshold) {
        if (!Double.isFinite(altitude) || !Double.isFinite(threshold) || threshold <= SEA_LEVEL) return 0;
        if (altitude >= threshold) return ISS_ALTITUDE_METRES + altitude - threshold;
        double span = threshold - SEA_LEVEL;
        double progress = Math.max(0, (altitude - SEA_LEVEL) / span);
        if (progress <= .8) return ISS_ALTITUDE_METRES * Math.pow(progress, 2.05);
        // Join the compressed climb to one metre per orbital block with matching slopes.
        double t = (progress - .8) / .2, t2 = t * t, t3 = t2 * t;
        double start = Math.pow(.8, 2.05), tangent = .2 * 2.05 * Math.pow(.8, 1.05);
        double endTangent = .2 * span / ISS_ALTITUDE_METRES;
        return ISS_ALTITUDE_METRES * ((2*t3 - 3*t2 + 1)*start + (t3 - 2*t2 + t)*tangent
                + (-2*t3 + 3*t2) + (t3 - t2)*endTangent);
    }

    public static double elevatorAltitudeMetres(double distance, double length) {
        if (!Double.isFinite(distance) || !Double.isFinite(length) || length <= 0) return 0;
        double progress = Math.max(0, Math.min(1, distance / length));
        return GEO_ALTITUDE_METRES * Math.pow(progress, 2.05);
    }

    /** Reuses the ascent's atmosphere/fog/terrain fades at the same physical observer height. */
    public static double ascentCoordinate(double altitudeMetres, double threshold) {
        if (!Double.isFinite(altitudeMetres) || !Double.isFinite(threshold) || threshold <= SEA_LEVEL) return SEA_LEVEL;
        if (altitudeMetres >= ISS_ALTITUDE_METRES) return threshold + altitudeMetres - ISS_ALTITUDE_METRES;
        double progress = Math.pow(Math.max(0, altitudeMetres) / ISS_ALTITUDE_METRES, 1 / 2.05);
        if (progress <= .8) return SEA_LEVEL + (threshold - SEA_LEVEL) * progress;
        double low = SEA_LEVEL + .8 * (threshold - SEA_LEVEL), high = threshold;
        for (int i = 0; i < 40; i++) {
            double middle = (low + high) / 2;
            if (ascentAltitudeMetres(middle, threshold) < altitudeMetres) low = middle;
            else high = middle;
        }
        return (low + high) / 2;
    }

    public static double earthDistanceRadii(double altitudeMetres) {
        return 1 + Math.max(1, altitudeMetres) / EARTH_RADIUS_METRES;
    }
}
