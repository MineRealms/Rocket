package cn.minerealms.ImmersiveAstra.core.celestial;

import cn.minerealms.ImmersiveAstra.client.render.SkyProjection;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Standalone numerical tests for the client sky's unit and interpolation contracts. */
public final class SkyGeometryAssertions {
    private static int checks;
    private static void check(boolean value, String message) {
        checks++;
        if (!value) throw new AssertionError(message);
    }
    private static void near(double actual, double expected, double tolerance, String message) {
        check(Math.abs(actual-expected) <= tolerance, message + ": " + actual + " expected " + expected);
    }

    public static void main(String[] args) {
        for (double threshold : new double[]{384, 1600, 8000, 16384}) {
            double previous = 0;
            for (int step = 0; step <= 2000; step++) {
                double altitude = 64 + (threshold-64)*step/2000;
                double height = EarthViewScale.ascentAltitudeMetres(altitude, threshold);
                check(height >= previous, "Ascent is monotonic at " + threshold);
                previous = height;
            }
            near(EarthViewScale.ascentAltitudeMetres(threshold,threshold),400_000,1e-9,"Boundary height");
            near(EarthViewScale.ascentAltitudeMetres(threshold+100,threshold),400_100,1e-9,"Unbounded orbit height");
            double delta = (threshold-64)*1e-7;
            double before = (400_000-EarthViewScale.ascentAltitudeMetres(threshold-delta,threshold))/delta;
            near(before,1,.02,"Derivative joins orbital metres per block");
            double join = 64 + .8*(threshold-64);
            double left = (EarthViewScale.ascentAltitudeMetres(join,threshold)
                    - EarthViewScale.ascentAltitudeMetres(join-delta,threshold))/delta;
            double right = (EarthViewScale.ascentAltitudeMetres(join+delta,threshold)
                    - EarthViewScale.ascentAltitudeMetres(join,threshold))/delta;
            near(left,right,.01,"Taper joins compressed ascent derivative");
        }
        near(EarthViewScale.elevatorAltitudeMetres(8192,8192),35_786_000,1e-9,"GEO dock");
        near(EarthViewScale.elevatorAltitudeMetres(0,8192),0,1e-9,"Ground dock");
        for (double threshold : new double[]{384,1600,8000,16384}) {
            for (double height : new double[]{0,1,1000,100_000,300_000,399_999,400_000,35_786_000}) {
                double coordinate = EarthViewScale.ascentCoordinate(height,threshold);
                near(EarthViewScale.ascentAltitudeMetres(coordinate,threshold),height,1e-6,"Physical height round trip");
            }
            for (double distance : new double[]{0,100,200,400,1000,7599,7600,7601,8128,8192}) {
                double height = EarthViewScale.elevatorAltitudeMetres(distance,8192);
                double coordinate = EarthViewScale.ascentCoordinate(height,threshold);
                near(EarthViewScale.ascentAltitudeMetres(coordinate,threshold),height,1e-6,"Elevator atmosphere uses physical height");
                if (distance >= 1000) check(coordinate>=threshold,"Orbital atmosphere resolved well before first station packet");
            }
        }
        // Include exact opposition, almost opposition and an out-of-system range sentinel.
        Vector3D[] destinations = {new Vector3D(0,1.063,0), new Vector3D(1e-3,1.063,0),
                new Vector3D(4,-3,2), new Vector3D(0,1e12,0)};
        Vector3D start = new Vector3D(0,-1.063,0);
        for (Vector3D finish : destinations) {
            Vector3D last = start;
            for (int step = 0; step <= 1000; step++) {
                double t = step/1000d;
                Vector3D sample = SkyInterpolation.body(start,finish,t);
                double expected = Math.exp((1-t)*Math.log(start.getNorm())+t*Math.log(finish.getNorm()));
                near(sample.getNorm()/expected,1,1e-12,"Preserved radial interpolation");
                check(sample.getNorm() >= 1,"Observer remains outside sphere");
                check(!sample.isNaN() && !sample.isInfinite(),"Finite antipodal interpolation");
                near(sample.distance(SkyInterpolation.body(finish,start,1-t))/expected,0,1e-9,"Reversible path");
                check(Vector3D.angle(last,sample) < .004,"No angular jump between samples");
                last = sample;
            }
            near(SkyInterpolation.body(start,finish,0).distance(start),0,0,"Exact departure endpoint");
            near(SkyInterpolation.body(start,finish,1).distance(finish),0,0,"Exact arrival endpoint");
        }
        cabinSun();
        sunHandoff();
        skyProjection();
        SkySceneAssertions.main(args);
        System.out.println("SkyGeometryAssertions: " + checks + " passed");
    }

    private static void cabinSun() {
        Vector3D dock = SkyInterpolation.cabinSun(0,0,0,0);
        check(SkyInterpolation.cabinSun(Double.NaN,0,0,.8).equals(dock),"Missing belt sample falls back to dock");
        for (double x : new double[]{-.53, -.5302, .9}) {
            var belt = new Vector3D(x,-.46,-.71).normalize();
            var last = dock;
            for (int step=0;step<=1000;step++) {
                var sun = SkyInterpolation.cabinSun(x,-.46,-.71,step/1000d);
                near(sun.getNorm(),1,1e-11,"Cabin sunlight stays normalized");
                check(Vector3D.angle(last,sun)<.01,"Continuous sun through opposition");
                if (step>=500) near(sun.distance(belt),0,1e-12,"Belt frame at and beyond transfer");
                last = sun;
            }
        }
    }

    private static void skyProjection() {
        var bob = new Matrix4f().translation(.12f, -.07f, .02f).rotateXYZ(.05f, .015f, .01f);
        var view = new Matrix4f().translation(-.04f, .09f, .03f).rotateZYX(.47f, 2.39f, 1.05f);
        for (float fov : new float[]{45, 70, 110}) for (float aspect : new float[]{9f/16, 16f/9}) {
            var projection = new Matrix4f().perspective((float)Math.toRadians(fov), aspect, .05f, 128)
                    .m20(.013f).m21(-.009f);
            var baked = new Matrix4f(projection).mul(bob);
            var inverse = SkyProjection.inverse(baked, view);
            var split = SkyProjection.inverse(projection, new Matrix4f(bob).mul(view));
            for (float x : new float[]{-1, 0, 1}) for (float y : new float[]{-1, 0, 1}) {
                var ray = inverse.transform(new Vector3f(x, y, 1)).normalize();
                var clip = new Vector4f(ray, 0).mul(view).mul(baked);
                check(clip.w > 0, "Sky ray faces the scene");
                near(clip.x / clip.w, x, 2e-6, "Direction reprojects to the same pixel column");
                near(clip.y / clip.w, y, 2e-6, "Direction reprojects to the same pixel row");
                near(ray.distance(split.transform(new Vector3f(x, y, 1)).normalize()), 0, 2e-6,
                        "Moving bob between projection and view preserves sky direction");
            }
        }
        check(!SkyProjection.inverse(new Matrix4f(), view).isFinite(), "Skip non-perspective sky passes");
    }

    private static void sunHandoff() {
        Vector3D ascent = new Vector3D(-.22,.88,.42).normalize();
        for (Vector3D observed : new Vector3D[]{Vector3D.MINUS_J, ascent.negate()}) {
            var blend = new SunObservationBlend();
            blend.observe(ascent,observed,100,true);
            near(Vector3D.angle(blend.sample(100),ascent),0,1e-12,"First observation retains displayed Sun");
            Vector3D last = ascent;
            for (int frame = 0; frame <= 600; frame++) {
                double time = 100+frame*.25;
                if (frame%80==0) {
                    Vector3D before = blend.sample(time);
                    // Repeated packets and a dimension context change must not restart the handoff.
                    blend.observe(ascent,observed,time,false);
                    near(Vector3D.angle(before,blend.sample(time)),0,1e-12,"No packet direction jump");
                }
                Vector3D sun = blend.sample(time);
                near(sun.getNorm(),1,1e-12,"Blended Sun remains unit length");
                check(Vector3D.angle(last,sun)<.008,"Bounded first observation angular step");
                last = sun;
            }
            near(Vector3D.angle(blend.sample(250),observed),0,1e-12,"Observation converges in150ticks");
            blend.observe(ascent,ascent,260,true);
            near(Vector3D.angle(blend.sample(260),observed),0,1e-12,"Descent observation loss retains displayed Sun");
            near(Vector3D.angle(blend.sample(410),ascent),0,1e-12,"Descent converges to ascent clock");
            Vector3D newer = new Vector3D(.1,.2,-.9).normalize();
            blend.observe(ascent,newer,420,false);
            Vector3D midway = blend.sample(430);
            blend.observe(ascent,observed,430,false);
            near(Vector3D.angle(blend.sample(430),midway),0,1e-12,"Retarget starts at displayed direction");
            near(Vector3D.angle(blend.sample(450),observed),0,1e-12,"Regular updates converge in20ticks");
            blend.clear();
            check(!blend.active(),"Disconnect/resource reset discards Sun history");
        }
    }
}
