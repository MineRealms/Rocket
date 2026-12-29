package cn.minerealms.ImmersiveAstra.core.celestial;

import cn.minerealms.ImmersiveAstra.core.celestial.SkySceneTimeline.Light;
import cn.minerealms.ImmersiveAstra.core.celestial.SkySceneTimeline.Scope;
import cn.minerealms.ImmersiveAstra.core.celestial.SkySceneTimeline.View;
import java.util.UUID;
import org.hipparchus.geometry.euclidean.threed.Vector3D;

public final class SkySceneAssertions {
    private static int checks;
    private static void check(boolean condition, String reason) {
        checks++;
        if (!condition) throw new AssertionError(reason);
    }

    public static void main(String[] args) {
        var sky = new SkySceneTimeline();
        var orbit = new Scope("orbit", null, "earth", false, false, false);
        var ascent = View.ascent(Vector3D.PLUS_J, new Vector3D(0,-1.063,0));
        var night = new View(Vector3D.MINUS_J, new Vector3D(0,-1.065,0), new Vector3D(0,207,0),
                .0049, Vector3D.PLUS_I, 0, Vector3D.ZERO, 0);
        var light = new Light(Vector3D.PLUS_K, .95, .0048, 1, Vector3D.ZERO, 0);
        var shadow = new Light(Vector3D.MINUS_K, .05, .0046, .25, Vector3D.PLUS_J, .04);

        check(sky.acceptSequence(0) && sky.acceptSequence(5), "Legacy and ordered snapshots");
        check(!sky.acceptSequence(5) && !sky.acceptSequence(4) && !sky.acceptSequence(0), "Reject replays");
        sky.observe(orbit, night, light, 5.75, ascent);
        check(sky.sample(5.75, null).equals(ascent), "Retain complete arrival frame");
        for (int tick=1; tick<=150; tick++) {
            double time = 5.75 + tick;
            View before = sky.sample(time, null);
            if (tick%13 == 0) {
                sky.observe(orbit, night, light, time, ascent);
                check(before.equals(sky.sample(time, null)), "Periodic snapshots retain arrival trajectory");
            }
            check(Math.abs(before.sun().getNorm()-1) < 1e-10 && before.moon().getNorm() >= 1
                    && before.earth().getNorm() >= 1, "No invalid vectors at opposition");
        }
        check(sky.sample(155.75, null).equals(night), "Handoff finishes despite early packets");
        sky.observe(orbit, ascent, shadow, 160.25, null);
        View middle = sky.sample(170.25, null);
        Light ambient = sky.light(170.25);
        check(Math.abs(middle.groundLight()-.44) < 1e-10 && Math.abs(middle.sunRadius()-.004775) < 1e-10,
                "Ground light and stellar radius use the same interpolation");
        check(Math.abs(ambient.brightness()-.5) < 1e-10 && ambient.parent().equals(Vector3D.PLUS_J),
                "Local photometry and appearing disk");
        sky.observe(orbit, night, light, 170.25, null);
        check(middle.equals(sky.sample(170.25, null)) && ambient.equals(sky.light(170.25)),
                "A burst retargets the displayed sample");
        sky.release(middle, 175);
        check(!sky.observed() && sky.returning(175) && sky.sample(175, ascent).equals(middle),
                "Retain optics without activating a station in the new world");
        var ground = new Scope("overworld", null, "", false, false, true);
        for (int tick=0; tick<=150; tick+=10) sky.observe(ground, null, null, 175+tick, null);
        check(!sky.returning(325) && sky.sample(325, ascent).equals(ascent), "Empty elevator packets cannot extend descent");

        sky.release(night, 175);
        sky.observe(ground, null, light, 175, null);
        View during = sky.sample(255, ascent);
        sky.expire(255, true);
        check(sky.light(255) == null && sky.sample(255, ascent).equals(during) && !sky.returning(325),
                "An expired light must not restart the descent");
        var dock = new Scope("orbit", new UUID(0,1), "earth", false, false, false);
        var other = new Scope("orbit", new UUID(0,2), "earth", false, false, false);
        sky.observe(dock, night, light, 330, null);
        sky.observe(other, ascent, shadow, 331, null);
        check(sky.sample(331,null).equals(ascent) && sky.light(331).equals(shadow), "No unrelated station history");
        var ferry = new Scope("orbit", dock.station(), "mars", false, true, false);
        var shuttle = new Scope("orbit", other.station(), "earth", false, true, false);
        sky.observe(shuttle, ascent, null, 332, null);
        sky.observe(ferry, night, null, 333, null);
        check(sky.sample(333,null).equals(ascent), "Passenger transfer continues through station change");
        check(sky.fresh(412.99) && !sky.fresh(413), "Finite lease");
        sky.observe(ferry, ascent, null, 414, null);
        check(sky.sample(414,null).equals(ascent), "Stale history cannot revive");
        var mars = new Scope("orbit", dock.station(), "mars", false, false, false);
        var red = new View(night.sun(), night.earth(), night.moon(), night.sunRadius(),
                new Vector3D(0,-1.05,0), 3389000, Vector3D.PLUS_I, .5);
        sky.observe(mars, red, null, 450, null);
        sky.observe(dock, night, null, 471, null);
        check(sky.sample(471,null).equals(red) && sky.sample(481,null).localColor().equals(Vector3D.PLUS_I)
                && sky.sample(491,null).localRadius() == 0, "Local planet recedes without changing tint");
        sky.expire(551, true);
        check(!sky.observed() && sky.sample(551,ascent).equals(night), "Timeout preserves last Earth frame");
        sky.clear();
        check(!sky.observed() && !sky.returning(414) && sky.light(414)==null && !sky.acceptSequence(1),
                "Respawn resets sky but preserves replay protection");
        sky.disconnect();
        check(sky.acceptSequence(1), "New connection may start at one");
        sky.begin("orbit", ascent);
        check(sky.awaiting() && sky.arrive("orbit", 600), "First target packet adopts the sky");
        sky.observe(orbit, night, light, 600, sky.sample(600, ascent));
        View early = sky.sample(603, null);
        check(!sky.arrive("orbit", 603) && sky.observed() && sky.sample(603, null).equals(early)
                && light.equals(sky.light(603)), "Late position keeps the early target observation and lighting");
        sky.begin("overworld", early);
        sky.abort();
        check(!sky.arrive("overworld", 604) && sky.observed(), "Aborted transfer preserves source");
        sky.begin("overworld", early);
        check(sky.arrive("other", 605) && !sky.returning(605) && !sky.observed()
                && sky.light(605) == null, "A different dimension never inherits flight lighting");
        sky.begin("overworld", early);
        sky.disconnect();
        check(!sky.arrive("overworld", 606), "Pending sky cannot escape its connection");
        System.out.println("SkySceneAssertions: " + checks + " passed");
    }
}
