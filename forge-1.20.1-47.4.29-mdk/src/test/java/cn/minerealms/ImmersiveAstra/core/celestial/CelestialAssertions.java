package cn.minerealms.ImmersiveAstra.core.celestial;

import org.hipparchus.geometry.euclidean.threed.Rotation;
import org.hipparchus.geometry.euclidean.threed.Vector3D;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

/** Numerical contracts against DE430, geometric bounds and independent limiting cases. */
public final class CelestialAssertions {
    private static int checks;
    private static void check(boolean value, String description) {
        checks++;
        if (!value) throw new AssertionError(description);
    }
    private static void near(double actual, double expected, double tolerance, String description) {
        check(Math.abs(actual - expected) <= tolerance, description + ": " + actual + " expected " + expected);
    }
    private static void rejected(Runnable action, String description) {
        try { action.run(); } catch (IllegalArgumentException expected) { checks++; return; }
        throw new AssertionError(description);
    }

    private static Vector3D globalPosition(CelestialEngine engine, double seconds, ObserverFrame observer) {
        return engine.position(observer.bodyId(), seconds).add(observer.position());
    }

    private static void checkViewsAndTransfers(CelestialEngine engine) {
        String earthId = "immersiveastra:earth", moonId = "immersiveastra:moon";
        double earthRadius = engine.definitions().body(earthId).radius();
        double moonRadius = engine.definitions().body(moonId).radius();
        double inclination = Math.toRadians(51.6);
        for (double seconds : new double[]{0, 43200, 86400, 365.25 * 86400}) {
            var earthOrbit = engine.referenceOrbit(earthId, seconds, 400_000, inclination);
            var moonOrbit = engine.referenceOrbit(moonId, seconds, 100_000, inclination);
            var earthView = engine.view(seconds, earthOrbit);
            var moonView = engine.view(seconds, moonOrbit);
            near(Math.asin(1 / earthView.earth().getNorm()), Math.asin(earthRadius / (earthRadius + 400_000)),
                    1e-10, "Earth angular radius at 400 km");
            near(Math.asin(1 / moonView.moon().getNorm()), Math.asin(moonRadius / (moonRadius + 100_000)),
                    1e-10, "Moon angular radius at 100 km");
            near(earthView.earth().getNorm() * earthRadius, earthRadius + 400_000, .001,
                    "Earth view uses Earth radius units");
            near(moonView.moon().getNorm() * moonRadius, moonRadius + 100_000, .001,
                    "Moon view uses Moon radius units");
            for (var view : new CelestialView[]{earthView, moonView}) {
                near(view.light().starDirection().getNorm(), 1, 1e-12, "view local Sun normalized");
                double separation = Vector3D.distance(view.earth().scalarMultiply(earthRadius),
                        view.moon().scalarMultiply(moonRadius));
                near(separation, Vector3D.distance(engine.position(earthId, seconds), engine.position(moonId, seconds)),
                        .001, "view centers preserve Earth-Moon separation");
                check(separation > 350_000_000 && separation < 410_000_000, "realistic Earth-Moon center range");
            }
            check(earthView.moon().getNorm() * moonRadius > 340_000_000
                    && earthView.moon().getNorm() * moonRadius < 420_000_000, "Moon range from Earth orbit");
            check(moonView.earth().getNorm() * earthRadius > 340_000_000
                    && moonView.earth().getNorm() * earthRadius < 420_000_000, "Earth range from Moon orbit");
            for (String from : new String[]{earthId, moonId}) {
                String to = from.equals(earthId) ? moonId : earthId;
                ObserverFrame start = from.equals(earthId) ? earthOrbit : moonOrbit;
                ObserverFrame end = from.equals(earthId) ? moonOrbit : earthOrbit;
                for (int endpoint = 0; endpoint <= 1; endpoint++) {
                    var actual = engine.transferObserver(from, to, seconds, endpoint);
                    var expected = endpoint == 0 ? start : end;
                    check(actual.bodyId().equals(expected.bodyId()), "transfer endpoint reference body");
                    near(Vector3D.distance(actual.position(), expected.position()), 0, 1e-8,
                            "transfer endpoint reference orbit position");
                    near(Rotation.distance(actual.inertialToLocal(), expected.inertialToLocal()), 0, 1e-12,
                            "transfer endpoint reference orbit attitude");
                    var adjacent = engine.transferObserver(from, to, seconds, endpoint == 0 ? 1e-9 : 1 - 1e-9);
                    check(Vector3D.distance(globalPosition(engine, seconds, actual),
                            globalPosition(engine, seconds, adjacent)) < 2, "transfer position continuous at endpoint");
                    check(Rotation.distance(actual.inertialToLocal(), adjacent.inertialToLocal()) < 1e-7,
                            "transfer attitude continuous at endpoint");
                    var actualView = engine.view(seconds, actual);
                    var adjacentView = engine.view(seconds, adjacent);
                    check(Vector3D.distance(actualView.earth(), adjacentView.earth()) * earthRadius < 100,
                            "Earth local view continuous at endpoint");
                    check(Vector3D.distance(actualView.moon(), adjacentView.moon()) * moonRadius < 100,
                            "Moon local view continuous at endpoint");
                }
                // This cubic curve is a visual transition, not a physical trajectory or a flight-time prediction.
                for (int sample = 0; sample <= 40; sample++) {
                    var observer = engine.transferObserver(from, to, seconds, sample / 40.0);
                    Vector3D global = globalPosition(engine, seconds, observer);
                    check(!global.isNaN() && !global.isInfinite(), "finite visual transfer position");
                    check(Vector3D.distance(global, engine.position(earthId, seconds)) > earthRadius,
                            "visual transfer outside Earth sphere");
                    check(Vector3D.distance(global, engine.position(moonId, seconds)) > moonRadius,
                            "visual transfer outside Moon sphere");
                    var view = engine.view(seconds, observer);
                    check(!view.earth().isNaN() && !view.earth().isInfinite()
                            && !view.moon().isNaN() && !view.moon().isInfinite(), "finite transfer body centers");
                    near(view.light().starDirection().getNorm(), 1, 1e-12, "transfer local Sun normalized");
                }
            }
        }
        for (double fraction : new double[]{-.01, 1.01, Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY})
            rejected(() -> engine.transferObserver(earthId, moonId, 0, fraction), "invalid transfer fraction " + fraction);
        rejected(() -> engine.transferObserver(earthId, earthId, 0, .5), "same-body transfer");
        var light = engine.view(0, engine.referenceOrbit(earthId, 0, 400_000, inclination)).light();
        rejected(() -> new CelestialView(null, Vector3D.PLUS_I, Vector3D.PLUS_J, Vector3D.PLUS_K, earthRadius), "view requires light");
        rejected(() -> new CelestialView(light, null, Vector3D.PLUS_J, Vector3D.PLUS_K, earthRadius), "view requires Earth center");
        rejected(() -> new CelestialView(light, Vector3D.PLUS_I, null, Vector3D.PLUS_K, earthRadius), "view requires Moon center");
        for (Vector3D invalid : new Vector3D[]{Vector3D.ZERO, new Vector3D(.5, 0, 0),
                new Vector3D(Double.NaN, 0, 0), new Vector3D(Double.POSITIVE_INFINITY, 0, 0)}) {
            rejected(() -> new CelestialView(light, invalid, Vector3D.PLUS_J, Vector3D.PLUS_K, earthRadius), "invalid Earth center");
            rejected(() -> new CelestialView(light, Vector3D.PLUS_I, invalid, Vector3D.PLUS_K, earthRadius), "invalid Moon center");
            rejected(() -> new CelestialView(light, Vector3D.PLUS_I, Vector3D.PLUS_J, invalid, earthRadius), "invalid local body center");
        }
        for (var body : engine.definitions().bodies()) {
            var orbitalView = engine.view(0, engine.referenceOrbit(body.id(), 0, 100_000, inclination));
            near(orbitalView.localRadius(), body.radius(), 0, "local radius for " + body.id());
            near(orbitalView.localBody().getNorm(), 1 + 100_000 / body.radius(), 1e-12,
                    "reference orbit angular scale for " + body.id());
        }
    }

    public static void main(String[] args) throws Exception {
        var engine = CelestialEngine.bundled();
        var defs = engine.definitions();
        checkViewsAndTransfers(engine);
        check(defs.bodies().size() == 6, "six ordinary GCYR bodies");
        check(defs.body("gcyr:luna").id().equals("immersiveastra:moon"), "moon explicit alias");
        rejected(() -> defs.body("gcyr:black_hole_orbit"), "black hole must not become Earth");
        double earthSun = engine.observe(0, engine.surfaceObserver("immersiveastra:earth", 0, 0, 0, 1)).starDistance();
        near(earthSun, 1.471e11, 1e8, "J2000 Earth near perihelion");
        double moonDistance = Vector3D.distance(engine.position("immersiveastra:earth", 0), engine.position("immersiveastra:moon", 0));
        near(moonDistance, 402_448_000, 2_000_000, "Moon has geocentric offset, not EMB coincidence");
        near(engine.mu("immersiveastra:earth"), 3.986004418e14, 5e7, "DE430 Earth GM");
        near(engine.mu("gcyr:luna"), 4.9028e12, 2e8, "Moon GM distinct from Earth");
        for (double boundary : new double[]{defs.ephemeris().from(), defs.ephemeris().until() - 1}) {
            check(Double.isFinite(engine.observe(boundary, engine.surfaceObserver("gcyr:mars", boundary, 0, 0, 1))
                    .starDistance()), "binary supports declared date boundary");
        }

        for (var body : defs.bodies()) {
            for (double t : new double[]{0, 43200, 86400, 365.25 * 86400, -86400}) {
                var sky = engine.observe(t, engine.referenceOrbit(body.id(), t, 400_000, Math.toRadians(51.6)));
                near(sky.starDirection().getNorm(), 1, 1e-12, "normalised " + body.id());
                check(sky.visibleFraction() >= 0 && sky.visibleFraction() <= 1, "eclipse bounded");
                check(sky.irradiance() > 0 && Double.isFinite(sky.irradiance()), "finite irradiance");
                near(sky.starAngularRadius(), Math.asin(defs.star(body.star()).radius() / sky.starDistance()), 1e-14, "angular radius");
                near(sky.irradiance() * sky.starDistance() * sky.starDistance(),
                        defs.star(body.star()).luminosity() / (4 * Math.PI), 2e10, "inverse-square flux");
                near(engine.bodyFixedToInertial(body.id(), t).applyTo(Vector3D.PLUS_K).getNorm(), 1, 1e-12, "IAU pole rotation");
                check(sky.estimated() == body.estimated(), "assumption provenance");
            }
        }
        var earth = defs.body("immersiveastra:earth");
        var base = engine.surfaceObserver(earth.id(), 0, 0, 0, 1);
        var initial = engine.observe(0, base);
        Vector3D sunInertial = base.inertialToLocal().applyInverseTo(initial.starDirection());
        ObserverFrame day = new ObserverFrame(earth.id(), sunInertial.scalarMultiply(earth.radius() + 400_000), Rotation.IDENTITY);
        ObserverFrame night = new ObserverFrame(earth.id(), day.position().negate(), Rotation.IDENTITY);
        var daySky = engine.observe(0, day);
        var nightSky = engine.observe(0, night);
        near(daySky.visibleFraction(), 1, 1e-12, "day side fully lit");
        near(nightSky.visibleFraction(), 0, 1e-12, "night side eclipse");
        near(SolarPower.watts(daySky, daySky.starDirection(), 10, .2, 1), daySky.irradiance() * 2, 1e-9, "front-facing panel");
        near(SolarPower.watts(daySky, daySky.starDirection().negate(), 10, .2, 1), 0, 1e-12, "back-facing panel");
        near(SolarPower.watts(nightSky, nightSky.starDirection(), 10, .2, 1), 0, 1e-12, "eclipsed panel");
        near(SolarPower.watts(daySky, daySky.starDirection(), 10, .2, 0), 0, 1e-12, "local obstruction");
        var mercury = engine.observe(0, engine.referenceOrbit("gcyr:mercury", 0, 400_000, 0));
        var mars = engine.observe(0, engine.referenceOrbit("gcyr:mars", 0, 400_000, 0));
        check(mercury.starAngularRadius() > initial.starAngularRadius() && mars.starAngularRadius() < initial.starAngularRadius(),
                "planet-dependent sun sizes");
        // A 400 km circular Earth orbit crosses both sunlit and eclipsed arcs at zero inclination.
        boolean lit = false, dark = false, partial = false;
        for (int i = 0; i < 140; i++) {
            double t = i * 45.0;
            double visible = engine.observe(t, engine.referenceOrbit(earth.id(), t, 400_000, 0)).visibleFraction();
            lit |= visible > .999; dark |= visible < .001; partial |= visible > .001 && visible < .999;
        }
        check(lit && dark, "orbit eclipse cycle");
        // Disc overlap has continuous penumbra; a coarser orbit sampling need not hit its short duration.
        near(CelestialEngine.visibleDiscFraction(.005, .3, .3), .5017684, .002, "partial disc occultation");
        near(CelestialEngine.visibleDiscFraction(.005, .3, .1), 0, 0, "full occultation");
        near(CelestialEngine.visibleDiscFraction(.005, .3, .4), 1, 0, "no occultation");
        rejected(() -> engine.observe(Double.NaN, day), "NaN epoch");
        rejected(() -> engine.observe(3e9, day), "epoch beyond binary validity");
        rejected(() -> engine.surfaceObserver(earth.id(), 0, Math.PI, 0, 0), "invalid latitude");
        rejected(() -> SolarPower.watts(daySky, Vector3D.ZERO, 1, .2, 1), "zero panel normal");
        rejected(() -> SolarPower.watts(daySky, Vector3D.PLUS_I, 1, 1.01, 1), "impossible efficiency");
        rejected(() -> new ObserverFrame(earth.id(), new Vector3D(Double.NaN, 0, 0), Rotation.IDENTITY), "bad observer");
        String original;
        try (var input = CelestialAssertions.class.getClassLoader().getResourceAsStream(CelestialDefinitions.RESOURCE)) {
            original = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        var broken = original.replace("ba8eb46bc7ac6af0b9d1dd7b3f8f5ab072ad921d01e80d1f15ce2ec4c750f036", "0".repeat(64));
        try {
            new CelestialEngine(CelestialDefinitions.load(new ByteArrayInputStream(broken.getBytes(StandardCharsets.UTF_8))));
            throw new AssertionError("corrupt dataset must fail hash check");
        } catch (java.io.IOException expected) { checks++; }

        UniverseClock clock = new UniverseClock();
        for (int i = 0; i < 200; i++) clock.advanceTick();
        near(clock.seconds(), 10, 0, "20 TPS clock");
        clock.pause(true);
        for (int i = 0; i < 200; i++) clock.advanceTick();
        near(clock.seconds(), 10, 0, "pause clock");
        var restored = new UniverseClock(clock.snapshot());
        check(restored.snapshot().equals(clock.snapshot()), "restart snapshot identical");
        restored.setSeconds(12345.125); near(restored.seconds(), 12345.125, 0, "diagnostic time set");
        restored.pause(false); restored.advanceTick(); near(restored.seconds(), 12345.175, 1e-10, "resume clock");
        rejected(() -> restored.setSeconds(Double.POSITIVE_INFINITY), "bad clock time");
        System.out.println("CelestialAssertions: " + checks + " passed; DE430 sha=" + defs.ephemeris().sha256()
                + "; orbitPartialSample=" + partial);
    }
}
