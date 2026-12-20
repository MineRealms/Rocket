package cn.minerealms.ImmersiveAstra.core.celestial;

import org.hipparchus.geometry.euclidean.threed.Vector3D;

/** Samples a station's logical orbit at the universe clock's epoch. */
public final class StationEphemeris {
    private static final Vector3D OUT_OF_SYSTEM = new Vector3D(0, 1e12, 0);
    private static final double ALTITUDE = 100_000;

    private StationEphemeris() {}

    public static CelestialView view(CelestialEngine engine, String body, String destination, double seconds,
                                     double fraction) {
        String from = qualified(body);
        String to = qualified(destination);
        if (from.equals(to)) {
            var profile = environment(from);
            if (profile != null && profile.anchor() != null) return estimated(engine, profile, seconds);
        }
        var observer = from.equals(to) ? engine.referenceOrbit(from, seconds,
                from.equals("immersiveastra:earth") ? 400_000 : ALTITUDE, Math.toRadians(51.6))
                : engine.transferObserver(from, to, seconds, Math.max(0, Math.min(1, fraction)));
        var view = engine.view(seconds, observer);
        if (view.light().starId().equals("sun")) return view;
        return new CelestialView(view.light(), OUT_OF_SYSTEM, OUT_OF_SYSTEM, view.localBody(), view.localRadius());
    }

    /**
     * The pilot is always in the nearer station's frame. At the handoff both callers
     * pass half=0.5 with exchanged endpoints. No interstellar barycentre is shared.
     */
    public static CelestialView passenger(CelestialEngine engine, String near, String far,
                                           double seconds, double half) {
        if (!Double.isFinite(half) || half < 0 || half > .5)
            throw new IllegalArgumentException("Outside local half of transfer");
        var start = view(engine, near, near, seconds, 0);
        if (half == 0 || near.equals(far)) return start;
        var end = view(engine, far, far, seconds, 0);
        var x = start.light();
        var y = end.light();
        if (x.bodyId().equals(y.bodyId())) return start;
        // Only integrate between bodies in the same reference system. Some moons
        // have a sampled orbit but no independent celestial-engine body.
        if (x.starId().equals(y.starId()) && !anchored(near) && !anchored(far)) {
            return view(engine, near, far, seconds, half);
        }

        double u = 1 - half;
        var local = start.localBody().scalarMultiply(1 + 10000 * half * half);
        var light = new CelestialObservation(x.bodyId(), x.starId(), seconds,
                bearing(x.starDirection(), y.starDirection(), half),
                u*x.starDistance() + half*y.starDistance(),
                u*x.starAngularRadius() + half*y.starAngularRadius(),
                u*x.irradiance() + half*y.irradiance(),
                u*x.visibleFraction() + half*y.visibleFraction(),
                Math.asin(1 / local.getNorm()), true);
        return new CelestialView(light, retreat(start.earth(), end.earth(), half),
                retreat(start.moon(), end.moon(), half), local, start.localRadius());
    }

    private static boolean anchored(String id) {
        var profile = environment(qualified(id));
        return profile != null && profile.anchor() != null;
    }

    // Logarithmic range keeps the 1e12 out-of-system sentinel from making the
    // entire Earth disappear as soon as the first nonzero flight sample arrives.
    private static Vector3D retreat(Vector3D a, Vector3D b, double t) {
        double range = Math.exp((1-t)*Math.log(a.getNorm()) + t*Math.log(b.getNorm()));
        return bearing(a.normalize(), b.normalize(), t).scalarMultiply(range * (1 + 200*t*t));
    }

    private static Vector3D bearing(Vector3D a, Vector3D b, double t) {
        var v = new Vector3D(1-t, a, t, b);
        // At opposition the bisector is undefined. Bend through the same
        // perpendicular from either side instead of normalizing a zero vector.
        if (a.dotProduct(b) < -.95) {
            var axis = a.subtract(b).normalize();
            var pole = Math.abs(axis.getY()) < .9 ? Vector3D.PLUS_J : Vector3D.PLUS_I;
            var tangent = pole.subtract(axis.scalarMultiply(pole.dotProduct(axis))).normalize();
            v = v.add(tangent.scalarMultiply(4*t*(1-t)));
        }
        return v.normalize();
    }

    private static String qualified(String body) {
        return body.indexOf(':') >= 0 ? body : "immersiveastra:" + body;
    }

    private static PlanetEnvironment.Profile environment(String body) {
        var profile = PlanetEnvironment.profile(body);
        if (profile != null || !body.startsWith("gcyr:")) return profile;
        return PlanetEnvironment.profile("immersiveastra:" + body.substring("gcyr:".length()));
    }

    private static CelestialView estimated(CelestialEngine engine, PlanetEnvironment.Profile profile, double seconds) {
        var alignment = PlanetEnvironment.align(engine, profile, seconds, 0, 0);
        double parentRadius = PlanetEnvironment.parentRadius(profile);
        double radius = profile.orbital() ? parentRadius : bodyRadius(profile.body());
        var offset = profile.orbital() ? Vector3D.ZERO : alignment.up().scalarMultiply(radius + ALTITUDE);
        var position = alignment.position().add(offset);
        var star = position.negate();
        double distance = star.getNorm();
        boolean solar = profile.system().equals("sun");
        double starRadius = Math.asin((solar ? 695_700_000 : 136_000_000) / distance);
        double luminosity = 3.828e26 * (solar ? 1 : .0035);
        var toBody = (profile.orbital() ? alignment.fromParent() : offset).negate();
        double angular = radius > 0 ? Math.asin(radius / toBody.getNorm()) : 1e-12;
        double visible = radius > 0 ? CelestialEngine.visibleDiscFraction(starRadius, angular,
                Vector3D.angle(star, toBody)) : 1;
        if (parentRadius > 0 && !profile.orbital()) {
            var toParent = alignment.fromParent().add(offset).negate();
            visible = Math.min(visible, CelestialEngine.visibleDiscFraction(starRadius,
                    Math.asin(parentRadius / toParent.getNorm()), Vector3D.angle(star, toParent)));
        }
        var light = new CelestialObservation("immersiveastra:" + profile.body(), profile.system(), seconds,
                alignment.basis().applyTo(star.normalize()).normalize(), distance, starRadius,
                luminosity / (4 * Math.PI * distance * distance), visible, angular, true);
        var earth = solar ? apparent(engine, alignment, position, "Earth", "immersiveastra:earth", seconds) : OUT_OF_SYSTEM;
        var moon = solar ? apparent(engine, alignment, position, "Moon", "immersiveastra:moon", seconds) : OUT_OF_SYSTEM;
        var local = radius > 0 ? alignment.basis().applyTo(toBody).scalarMultiply(1 / radius) : OUT_OF_SYSTEM;
        return new CelestialView(light, earth, moon, local, Math.max(1, radius));
    }

    private static Vector3D apparent(CelestialEngine engine, PlanetEnvironment.Alignment alignment,
                                     Vector3D position, String name, String id, double seconds) {
        return alignment.basis().applyTo(engine.solarCenter(name, seconds).subtract(position))
                .scalarMultiply(1 / engine.definitions().body(id).radius());
    }

    private static double bodyRadius(String body) {
        // Mean radii in metres from https://ssd.jpl.nasa.gov/sats/phys_par/
        // and https://ssd.jpl.nasa.gov/planets/phys_par.html.
        return switch (body) {
            case "ceres" -> 469_700;
            case "io" -> 1_821_490;
            case "europa" -> 1_560_800;
            case "ganymede" -> 2_631_200;
            case "enceladus" -> 252_100;
            case "titan" -> 2_574_760;
            case "pluto" -> 1_188_300;
            case "barnarda_c" -> 6_371_000; // Assumed radius for the game's Barnard station view.
            default -> throw new IllegalArgumentException("Unknown station reference radius: " + body);
        };
    }
}
