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

    public static void main(String[] args) throws Exception {
        var engine = CelestialEngine.bundled();
        var defs = engine.definitions();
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
