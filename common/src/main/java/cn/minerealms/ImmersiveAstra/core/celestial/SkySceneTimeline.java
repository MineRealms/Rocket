package cn.minerealms.ImmersiveAstra.core.celestial;

import java.util.Objects;
import java.util.UUID;
import org.hipparchus.geometry.euclidean.threed.Vector3D;

/** Connection-local interpolation in client ticks. No world, renderer or packet references. */
public final class SkySceneTimeline {
    public static final int TIMEOUT = 80;
    private static final int PERIOD = 20, HANDOFF = 150;

    public record Scope(String dimension, UUID station, String body, boolean surface, boolean shuttle, boolean elevator) {
        public boolean earthOrbit() { return "earth".equals(body) && !surface; }

        boolean follows(Scope old) {
            if (old == null || !dimension.equals(old.dimension) || surface != old.surface) return false;
            // A ferry changes its local reference body and its station halfway through a leg.
            if (shuttle && old.shuttle) return true;
            // A travelling station keeps its identity when its destination becomes the local body.
            if (station != null && station.equals(old.station)) return true;
            return body.equals(old.body) && (Objects.equals(station, old.station) || elevator && old.elevator);
        }
    }

    public record View(Vector3D sun, Vector3D earth, Vector3D moon, double sunRadius,
                       Vector3D localBody, double localRadius, Vector3D localColor, double groundLight) {
        public static View ascent(Vector3D sun, Vector3D earth) {
            // Same direction and angular size as the moon in orbit_sky's atmospheric pass.
            return new View(sun, earth, sun.scalarMultiply(-1 / .009), .00465, earth, 0, Vector3D.ZERO, .88);
        }

        public View blend(View next, double amount) {
            if (amount <= 0 || this == next) return this;
            if (amount >= 1) return next;
            Vector3D a = localBody, b = next.localBody;
            // A newly visible planet starts at subpixel size. Never slide a dummy sphere through the camera.
            if (localRadius == 0 && next.localRadius > 0) a = b.normalize().scalarMultiply(1e6);
            if (next.localRadius == 0 && localRadius > 0) b = a.normalize().scalarMultiply(1e6);
            Vector3D color = localRadius == 0 ? next.localColor : next.localRadius == 0 ? localColor
                    : new Vector3D(1-amount, localColor, amount, next.localColor);
            return new View(SkyInterpolation.body(sun, next.sun, amount).normalize(),
                    SkyInterpolation.body(earth, next.earth, amount),
                    SkyInterpolation.body(moon, next.moon, amount),
                    mix(sunRadius, next.sunRadius, amount), SkyInterpolation.body(a, b, amount),
                    mix(localRadius, next.localRadius, amount), color, mix(groundLight, next.groundLight, amount));
        }
    }

    /** Photometry and apparent disks for the local planet's sky and lightmap. */
    public record Light(Vector3D sun, double brightness, double radius, double visibility,
                        Vector3D parent, double parentRadius) {
        Light blend(Light next, double amount) {
            if (amount <= 0 || this == next) return this;
            if (amount >= 1) return next;
            Vector3D direction = parentRadius == 0 ? next.parent : next.parentRadius == 0 ? parent
                    : SkyInterpolation.body(parent, next.parent, amount).normalize();
            return new Light(SkyInterpolation.body(sun, next.sun, amount).normalize(),
                    mix(brightness, next.brightness, amount), mix(radius, next.radius, amount),
                    mix(visibility, next.visibility, amount), direction, mix(parentRadius, next.parentRadius, amount));
        }
    }

    private Scope scope;
    private View from, target, handoff;
    private String destination;
    private View pending;
    private Light lightFrom, lightTarget;
    private double received, started;
    private long sequence;

    /** Sequence zero is reserved for older servers. The watermark survives a respawn. */
    public boolean acceptSequence(long next) {
        if (next < 0 || sequence != 0 && next <= sequence) return false;
        sequence = next;
        return true;
    }

    public Scope scope() { return scope; }
    public boolean observed() { return target != null; }
    public boolean fresh(double now) { return scope != null && now - received < TIMEOUT; }
    public boolean returning(double now) { return target == null && handoff != null && now - started < HANDOFF; }

    public void clear() {
        abort();
        scope = null;
        handoff = from = target = null;
        lightFrom = lightTarget = null;
    }

    public void disconnect() { clear(); sequence = 0; }

    public void begin(String destination, View displayed) {
        this.destination = Objects.requireNonNull(destination);
        pending = displayed;
    }

    public boolean awaiting() { return destination != null; }
    public void abort() { destination = null; pending = null; }

    /** The first accepted observation and the position packet can arrive in either order.
     * Only the first one replaces the old scene. An unrelated respawn drops the sample. */
    public boolean arrive(String dimension, double now) {
        if (!awaiting()) return false;
        release(destination.equals(dimension) ? pending : null, now);
        return true;
    }

    /** Keep the handoff envelope independent of observation cadence, including bursts within one tick. */
    public void observe(Scope next, View view, Light light, double now, View displayed) {
        boolean related = next.follows(scope) && fresh(now);
        boolean tracking = related && target != null && view != null;
        from = tracking ? tracked(now) : view;
        lightFrom = related && lightTarget != null && light != null ? light(now) : light;
        if (!tracking && !(view == null && returning(now) && (scope == null || related))) {
            handoff = displayed;
            started = now;
        }
        target = view;
        lightTarget = light;
        scope = next;
        received = now;
    }

    /** Release the old world but retain its last optical sample while the destination clock takes over. */
    public void release(View displayed, double now) {
        clear();
        handoff = displayed;
        started = now;
    }

    /** Losing the lighting lease during descent must not cancel or extend an existing return. */
    public void expire(double now, boolean visible) {
        if (returning(now)) {
            scope = null;
            lightFrom = lightTarget = null;
        } else {
            release(visible && observed() && scope.earthOrbit() ? sample(now, null) : null, now);
        }
    }

    private static double mix(double a, double b, double t) { return a + (b-a)*t; }

    private View tracked(double now) { return from.blend(target, (now-received)/PERIOD); }

    public Light light(double now) {
        return lightTarget == null ? null : lightFrom.blend(lightTarget, (now-received)/PERIOD);
    }

    public View sample(double now, View fallback) {
        View view = target == null ? fallback : tracked(now);
        if (handoff == null || now - started >= HANDOFF) return view;
        double t = Math.max(0, (now-started)/HANDOFF);
        return handoff.blend(view, t*t*(3-2*t));
    }
}
