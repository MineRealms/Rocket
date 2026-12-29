package cn.minerealms.ImmersiveAstra.core.celestial;

import org.hipparchus.geometry.euclidean.threed.Vector3D;

/** Interpolates apparent centres without taking a chord through the observer or a body. */
public final class SkyInterpolation {
    private static final Vector3D DOCK_SUN = new Vector3D(.53, .46, .71).normalize();

    private SkyInterpolation() {}

    /** The port and belt can be in opposition. A normalized chord would flip at mid-blend. */
    public static Vector3D cabinSun(double x, double y, double z, double progress) {
        double norm = x*x + y*y + z*z;
        if (!Double.isFinite(norm) || norm < 1e-6 || !Double.isFinite(progress) || progress <= 0) return DOCK_SUN;
        Vector3D belt = new Vector3D(x, y, z).normalize();
        if (progress >= .5) return belt;
        double t = 2 * progress;
        return body(DOCK_SUN, belt, t*t*(3-2*t)).normalize();
    }

    public static Vector3D body(Vector3D from, Vector3D to, double fraction) {
        if (fraction <= 0) return from;
        if (fraction >= 1) return to;
        double a = from.getNorm(), b = to.getNorm();
        Vector3D x = from.scalarMultiply(1 / a), y = to.scalarMultiply(1 / b);
        double cosine = Math.max(-1, Math.min(1, x.dotProduct(y)));
        Vector3D direction;
        if (cosine < -1 + 1e-10) {
            // Symmetric under endpoint reversal, including exactly opposing directions.
            Vector3D axis = x.subtract(y).normalize();
            Vector3D pole = Math.abs(axis.getY()) < .9 ? Vector3D.PLUS_J : Vector3D.PLUS_I;
            Vector3D tangent = pole.subtract(axis.scalarMultiply(pole.dotProduct(axis))).normalize();
            direction = new Vector3D(Math.cos(Math.PI*fraction), x,
                    Math.sin(Math.PI*fraction), tangent).normalize();
        } else if (cosine > .9995) {
            direction = new Vector3D(1-fraction, x, fraction, y).normalize();
        } else {
            double angle = Math.acos(cosine), sine = Math.sin(angle);
            direction = new Vector3D(Math.sin((1-fraction)*angle)/sine, x,
                    Math.sin(fraction*angle)/sine, y).normalize();
        }
        double range = Math.exp((1-fraction)*Math.log(a) + fraction*Math.log(b));
        return direction.scalarMultiply(range);
    }
}
