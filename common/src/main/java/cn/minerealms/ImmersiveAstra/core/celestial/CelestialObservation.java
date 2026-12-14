package cn.minerealms.ImmersiveAstra.core.celestial;

import org.hipparchus.geometry.euclidean.threed.Vector3D;

/** Direct stellar irradiance is unoccluded W/m2; visibleFraction applies eclipses separately. */
public record CelestialObservation(String bodyId, String starId, double seconds, Vector3D starDirection,
                                    double starDistance, double starAngularRadius, double irradiance,
                                    double visibleFraction, double bodyAngularRadius, boolean estimated) {
    public CelestialObservation {
        if (bodyId == null || starId == null || !Double.isFinite(seconds) || starDirection == null
                || starDirection.isNaN() || starDirection.isInfinite() || Math.abs(starDirection.getNorm() - 1) > 1e-9
                || !Double.isFinite(visibleFraction) || visibleFraction < 0 || visibleFraction > 1
                || !Double.isFinite(bodyAngularRadius) || bodyAngularRadius <= 0 || bodyAngularRadius > Math.PI / 2
                || !Double.isFinite(starAngularRadius) || starAngularRadius <= 0 || starAngularRadius > Math.PI / 2)
            throw new IllegalArgumentException("Invalid celestial observation");
        CelestialDefinitions.positive(starDistance, "star distance");
        CelestialDefinitions.positive(irradiance, "irradiance");
    }
}
