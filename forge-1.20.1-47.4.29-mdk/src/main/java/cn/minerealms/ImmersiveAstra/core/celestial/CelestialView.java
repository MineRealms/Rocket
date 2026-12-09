package cn.minerealms.ImmersiveAstra.core.celestial;

import org.hipparchus.geometry.euclidean.threed.Vector3D;

/** Apparent body centers in units of each body's radius, in the observer's east/up/south frame. */
public record CelestialView(CelestialObservation light, Vector3D earth, Vector3D moon) {
    public CelestialView {
        if (light == null || earth == null || moon == null || earth.isNaN() || earth.isInfinite()
                || moon.isNaN() || moon.isInfinite() || earth.getNorm() < 1 || moon.getNorm() < 1)
            throw new IllegalArgumentException("Invalid celestial view");
    }
}
