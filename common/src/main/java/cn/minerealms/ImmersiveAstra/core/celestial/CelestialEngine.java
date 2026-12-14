package cn.minerealms.ImmersiveAstra.core.celestial;

import org.hipparchus.geometry.euclidean.threed.Rotation;
import org.hipparchus.geometry.euclidean.threed.RotationConvention;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.orekit.bodies.CelestialBody;
import org.orekit.bodies.OneAxisEllipsoid;
import org.orekit.data.ClasspathCrawler;
import org.orekit.data.LazyLoadedDataContext;
import org.orekit.forces.radiation.IsotropicRadiationSingleCoefficient;
import org.orekit.forces.radiation.SolarRadiationPressure;
import org.orekit.frames.Frame;
import org.orekit.frames.Transform;
import org.orekit.orbits.CartesianOrbit;
import org.orekit.orbits.KeplerianOrbit;
import org.orekit.orbits.PositionAngleType;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.analytical.KeplerianPropagator;
import org.orekit.time.AbsoluteDate;
import org.orekit.utils.AbsolutePVCoordinates;
import org.orekit.utils.PVCoordinates;

import java.io.IOException;
import java.io.InputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/** Offline DE430/IAU observations. Its data context never mutates Orekit's global defaults. */
public final class CelestialEngine {
    private record Epoch(double seconds, AbsoluteDate date, Vector3D sun, Map<String, PVCoordinates> positions,
                         Map<String, Rotation> rotations) {}

    private final CelestialDefinitions definitions;
    private final LazyLoadedDataContext context = new LazyLoadedDataContext();
    private final Map<String, CelestialBody> solarBodies = new LinkedHashMap<>();
    private final Map<String, SolarRadiationPressure> eclipses = new HashMap<>();
    private final Frame inertial;
    private final Frame assumedFrame = new Frame(Frame.getRoot(), Transform.IDENTITY, "Astra-Proxima-centered", true);
    private final CelestialBody sun;
    private final Map<String, Rotation> referencePoles;
    private Epoch cached;

    public CelestialEngine(CelestialDefinitions definitions) throws IOException {
        this.definitions = definitions;
        verifyEphemeris();
        context.getDataProvidersManager().addProvider(new ClasspathCrawler(CelestialEngine.class.getClassLoader(),
                definitions.ephemeris().resource()));
        sun = context.getCelestialBodies().getSun();
        inertial = context.getFrames().getICRF();
        for (var body : definitions.bodies()) if (!body.orekitName().isEmpty())
            solarBodies.put(body.id(), context.getCelestialBodies().getBody(body.orekitName()));
        for (var body : definitions.bodies()) {
            CelestialBody nativeBody = solarBodies.get(body.id());
            if (nativeBody == null) continue;
            var eclipse = new SolarRadiationPressure(sun,
                    new OneAxisEllipsoid(body.radius(), 0, nativeBody.getBodyOrientedFrame()),
                    new IsotropicRadiationSingleCoefficient(1, 1));
            for (var other : definitions.bodies()) {
                CelestialBody occultor = solarBodies.get(other.id());
                if (occultor != null && occultor != nativeBody) eclipse.addOccultingBody(occultor, other.radius());
            }
            eclipses.put(body.id(), eclipse);
        }
        referencePoles = at(0).rotations();
    }

    public static CelestialEngine bundled() throws IOException { return new CelestialEngine(CelestialDefinitions.bundled()); }
    public CelestialDefinitions definitions() { return definitions; }

    // Keep the legacy body catalog/hash stable. Giant planets anchor externally described sites.
    private final Map<String,CelestialBody> anchors = new HashMap<>();
    private final Map<String,Vector3D> centers = new HashMap<>();
    private double anchorEpoch = Double.NaN;

    synchronized Vector3D solarCenter(String name, double seconds) {
        Epoch epoch = at(seconds);
        if (seconds != anchorEpoch) { centers.clear(); anchorEpoch = seconds; }
        if (name.equals("Sun")) return Vector3D.ZERO;
        return centers.computeIfAbsent(name, k -> {
            CelestialBody body = anchors.computeIfAbsent(k, id -> context.getCelestialBodies().getBody(id));
            return body.getPosition(epoch.date(), inertial).subtract(epoch.sun());
        });
    }

    public double mu(String bodyId) {
        var body = definitions.body(bodyId);
        CelestialBody nativeBody = solarBodies.get(body.id());
        return nativeBody == null ? body.assumedMu() : nativeBody.getGM();
    }

    public Vector3D position(String bodyId, double seconds) {
        return at(seconds).positions().get(definitions.body(bodyId).id()).getPosition();
    }

    public Rotation bodyFixedToInertial(String bodyId, double seconds) {
        return at(seconds).rotations().get(definitions.body(bodyId).id());
    }

    public ObserverFrame surfaceObserver(String bodyId, double seconds, double latitude, double longitude, double altitude) {
        var body = definitions.body(bodyId);
        if (!Double.isFinite(latitude) || Math.abs(latitude) > Math.PI / 2 || !Double.isFinite(longitude)
                || !Double.isFinite(altitude) || altitude < 0 || altitude > 1e9)
            throw new IllegalArgumentException("Invalid geographic observer");
        Rotation toInertial = bodyFixedToInertial(bodyId, seconds);
        double c = Math.cos(latitude), s = Math.sin(latitude), cl = Math.cos(longitude), sl = Math.sin(longitude);
        Vector3D up = toInertial.applyTo(new Vector3D(c * cl, c * sl, s));
        Vector3D east = toInertial.applyTo(new Vector3D(-sl, cl, 0));
        Vector3D south = Vector3D.crossProduct(east, up).normalize();
        // The one metre floor prevents a surface point being classified as inside a spherical occultor.
        return new ObserverFrame(body.id(), up.scalarMultiply(body.radius() + Math.max(1, altitude)),
                ObserverFrame.basis(east, up, south));
    }

    /** A diagnostic circular orbit, not a replacement for a vessel's saved physical state. */
    public ObserverFrame referenceOrbit(String bodyId, double seconds, double altitude, double inclination) {
        var body = definitions.body(bodyId);
        definitions.ephemeris().requireDate(seconds);
        if (!Double.isFinite(altitude) || altitude < 1000 || altitude > 1e9
                || !Double.isFinite(inclination) || inclination < 0 || inclination > Math.PI)
            throw new IllegalArgumentException("Invalid reference orbit");
        double radius = body.radius() + altitude;
        Rotation pole = referencePoles.get(body.id());
        Vector3D initialPosition = pole.applyTo(new Vector3D(radius, 0, 0));
        Vector3D initialVelocity = pole.applyTo(new Vector3D(0, Math.cos(inclination), Math.sin(inclination))
                .scalarMultiply(Math.sqrt(mu(body.id()) / radius)));
        var orbit = new CartesianOrbit(new PVCoordinates(initialPosition, initialVelocity), inertial,
                AbsoluteDate.J2000_EPOCH, mu(body.id()));
        PVCoordinates state = new KeplerianPropagator(orbit).propagate(AbsoluteDate.J2000_EPOCH.shiftedBy(seconds))
                .getPVCoordinates();
        return ObserverFrame.radial(body.id(), state.getPosition(), state.getVelocity());
    }

    public CelestialObservation observe(double seconds, ObserverFrame observer) {
        var body = definitions.body(observer.bodyId());
        var star = definitions.star(body.star());
        Epoch epoch = at(seconds);
        Vector3D relative = observer.position();
        double radius = relative.getNorm();
        if (radius < body.radius()) throw new IllegalArgumentException("Observer below reference sphere");
        Vector3D center = epoch.positions().get(body.id()).getPosition();
        Vector3D global = center.add(relative);
        Vector3D starPosition = solarBodies.containsKey(body.id()) ? epoch.sun() : Vector3D.ZERO;
        Vector3D offset = starPosition.subtract(global);
        double distance = offset.getNorm();
        if (distance <= star.radius()) throw new IllegalArgumentException("Observer inside star");
        Vector3D localDirection = observer.inertialToLocal().applyTo(offset.normalize());
        double angularRadius = Math.asin(star.radius() / distance);
        double visible;
        SolarRadiationPressure eclipse = eclipses.get(body.id());
        if (eclipse != null) {
            // Orekit deliberately skips occultation in a Sun/barycenter-centered spacecraft frame.
            Frame localInertial = solarBodies.get(body.id()).getInertiallyOrientedFrame();
            Vector3D localPosition = inertial.getStaticTransformTo(localInertial, epoch.date()).transformPosition(global);
            var absolute = new AbsolutePVCoordinates(localInertial, epoch.date(), localPosition, Vector3D.ZERO);
            visible = eclipse.getLightingRatio(new SpacecraftState(absolute));
        } else {
            double separation = Vector3D.angle(offset, relative.negate());
            visible = visibleDiscFraction(angularRadius, Math.asin(body.radius() / radius), separation);
        }
        return new CelestialObservation(body.id(), star.id(), seconds, localDirection.normalize(), distance,
                angularRadius, star.luminosity() / (4 * Math.PI * distance * distance),
                Math.max(0, Math.min(1, visible)), Math.asin(body.radius() / radius), body.estimated() || star.estimated());
    }

    public CelestialView view(double seconds, ObserverFrame observer) {
        Vector3D global = position(observer.bodyId(), seconds).add(observer.position());
        Vector3D earth = observer.inertialToLocal().applyTo(position("immersiveastra:earth", seconds).subtract(global))
                .scalarMultiply(1 / definitions.body("immersiveastra:earth").radius());
        Vector3D moon = observer.inertialToLocal().applyTo(position("immersiveastra:moon", seconds).subtract(global))
                .scalarMultiply(1 / definitions.body("immersiveastra:moon").radius());
        double localRadius = definitions.body(observer.bodyId()).radius();
        Vector3D localBody = observer.inertialToLocal().applyTo(observer.position().negate()).scalarMultiply(1 / localRadius);
        return new CelestialView(observe(seconds, observer), earth, moon, localBody, localRadius);
    }

    /** A compressed visual transfer, not a dynamical trajectory or a launch-window solution. */
    public ObserverFrame transferObserver(String from, String to, double seconds, double fraction) {
        from = definitions.body(from).id();
        to = definitions.body(to).id();
        if (!Double.isFinite(fraction) || fraction < 0 || fraction > 1 || from.equals(to))
            throw new IllegalArgumentException("Invalid visual transfer");
        ObserverFrame a = referenceOrbit(from, seconds, from.endsWith(":earth") ? 400_000 : 100_000, Math.toRadians(51.6));
        ObserverFrame b = referenceOrbit(to, seconds, to.endsWith(":earth") ? 400_000 : 100_000, Math.toRadians(51.6));
        if (fraction == 0) return a;
        if (fraction == 1) return b;
        boolean earth=from.endsWith(":earth");
        if(earth && to.endsWith(":moon") || from.endsWith(":moon") && to.endsWith(":earth"))
            fraction=TransitPlan.lunarPhase(fraction,earth);
        Vector3D ca = position(from, seconds), cb = position(to, seconds);
        Vector3D pa = ca.add(a.position()), pb = cb.add(b.position());
        double distance = Vector3D.distance(pa, pb), u = 1 - fraction;
        Vector3D controlA = pa.add(a.position().normalize().scalarMultiply(distance * .45));
        Vector3D controlB = pb.add(b.position().normalize().scalarMultiply(distance * .45));
        Vector3D global = new Vector3D(u*u*u, pa, 3*u*u*fraction, controlA,
                3*u*fraction*fraction, controlB, fraction*fraction*fraction, pb);
        for (String id : new String[]{from, to}) {
            Vector3D center = position(id, seconds), relative = global.subtract(center);
            double minimum = definitions.body(id).radius() + 100_000;
            if (relative.getNorm() < minimum) global = center.add(relative.normalize().scalarMultiply(minimum));
        }
        Rotation ra = a.inertialToLocal(), rb = b.inertialToLocal();
        double[] qa = {ra.getQ0(), ra.getQ1(), ra.getQ2(), ra.getQ3()};
        double[] qb = {rb.getQ0(), rb.getQ1(), rb.getQ2(), rb.getQ3()};
        double dot = 0;
        for (int i = 0; i < 4; i++) dot += qa[i] * qb[i];
        if (dot < 0) { for (int i = 0; i < 4; i++) qb[i] = -qb[i]; dot = -dot; }
        double angle = Math.acos(Math.max(-1, Math.min(1, dot)));
        double wa = angle < 1e-8 ? u : Math.sin(u * angle) / Math.sin(angle);
        double wb = angle < 1e-8 ? fraction : Math.sin(fraction * angle) / Math.sin(angle);
        Rotation attitude = new Rotation(qa[0]*wa+qb[0]*wb, qa[1]*wa+qb[1]*wb,
                qa[2]*wa+qb[2]*wb, qa[3]*wa+qb[3]*wb, true);
        return new ObserverFrame(from, global.subtract(ca), attitude);
    }

    private synchronized Epoch at(double seconds) {
        definitions.ephemeris().requireDate(seconds);
        if (cached != null && cached.seconds() == seconds) return cached;
        AbsoluteDate date = AbsoluteDate.J2000_EPOCH.shiftedBy(seconds);
        var positions = new HashMap<String, PVCoordinates>();
        var rotations = new HashMap<String, Rotation>();
        for (var body : definitions.bodies()) {
            CelestialBody nativeBody = solarBodies.get(body.id());
            if (nativeBody != null) {
                positions.put(body.id(), nativeBody.getPVCoordinates(date, inertial));
                rotations.put(body.id(), nativeBody.getBodyOrientedFrame().getStaticTransformTo(inertial, date).getRotation());
            } else {
                var o = body.assumedOrbit();
                var orbit = new KeplerianOrbit(o.semiMajorAxis(), o.eccentricity(), o.inclination(), o.argument(), o.node(),
                        o.meanAnomaly(), PositionAngleType.MEAN, assumedFrame, AbsoluteDate.J2000_EPOCH, o.centralMu());
                positions.put(body.id(), new KeplerianPropagator(orbit).propagate(date).getPVCoordinates());
                rotations.put(body.id(), new Rotation(Vector3D.PLUS_K,
                        2 * Math.PI * seconds / o.rotationPeriod(), RotationConvention.VECTOR_OPERATOR));
            }
        }
        cached = new Epoch(seconds, date, sun.getPosition(date, inertial), Map.copyOf(positions), Map.copyOf(rotations));
        return cached;
    }

    private void verifyEphemeris() throws IOException {
        String resource = definitions.ephemeris().resource();
        try (InputStream input = CelestialEngine.class.getClassLoader().getResourceAsStream(resource)) {
            if (input == null) throw new IOException("Missing offline ephemeris " + resource);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            var stream = new DigestInputStream(input, digest);
            long size = stream.transferTo(java.io.OutputStream.nullOutputStream());
            if (size > 32 * 1024 * 1024 || !HexFormat.of().formatHex(digest.digest()).equals(definitions.ephemeris().sha256()))
                throw new IOException("Ephemeris hash/size mismatch: " + resource);
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    /** Angular disc intersection for the explicitly assumed non-solar star. */
    static double visibleDiscFraction(double star, double body, double separation) {
        if (separation >= star + body) return 1;
        if (body >= star + separation) return 0;
        if (star >= body + separation) return 1 - body * body / (star * star);
        double a = Math.acos(clamp((separation * separation + star * star - body * body) / (2 * separation * star)));
        double b = Math.acos(clamp((separation * separation + body * body - star * star) / (2 * separation * body)));
        double lens = star * star * a + body * body * b - .5 * Math.sqrt(Math.max(0,
                (-separation + star + body) * (separation + star - body)
                        * (separation - star + body) * (separation + star + body)));
        return Math.max(0, Math.min(1, 1 - lens / (Math.PI * star * star)));
    }
    private static double clamp(double x) { return Math.max(-1, Math.min(1, x)); }
}
