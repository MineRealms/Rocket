package cn.minerealms.ImmersiveAstra.core.celestial;

import org.hipparchus.geometry.euclidean.threed.Vector3D;

/** A finite handoff from the displayed Sun to a newly available observation. */
public final class SunObservationBlend {
    private Vector3D from, target;
    private double started, finish;

    public boolean active() { return target != null; }
    public void clear() { from = target = null; }

    public void observe(Vector3D initial, Vector3D next, double time, boolean handoff) {
        next = next.normalize();
        if (!handoff && active() && Vector3D.angle(target, next) < 1e-10) return;
        from = active() ? sample(time) : initial.normalize();
        finish = !active() || handoff ? time + 150 : Math.max(finish, time + 20);
        started = time;
        target = next;
    }

    public Vector3D sample(double time) {
        if (!active()) throw new IllegalStateException("No Sun observation");
        double t = Math.max(0, Math.min(1, (time - started) / (finish - started)));
        return SkyInterpolation.body(from, target, t*t*(3-2*t)).normalize();
    }
}
