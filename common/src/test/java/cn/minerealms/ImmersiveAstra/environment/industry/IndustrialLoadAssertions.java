package cn.minerealms.ImmersiveAstra.environment.industry;

import static cn.minerealms.ImmersiveAstra.environment.industry.IndustrialLoad.Mode.*;

/** Reproducible, no game classes required. One second per step, one output per drill per minute. */
public final class IndustrialLoadAssertions {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static IndustrialLoad simulate(int count, boolean managed, IndustrialLoad.Mode mode) {
        var a = new IndustrialLoad();
        a.recovery = 100;
        for (int i = 0; i < 300; i++) {
            int mined = i % 60 == 59 ? count : 0;
            a.step(count, count, mined, mined, count * 3, true, false, 0, -1, mode);
            if (managed && i % 5 == 0) {
                if (a.controls < 5 && a.dust >= 20) a.clean();
                if (a.cooling < 5 && a.heat >= 25) a.cool();
            }
        }
        System.out.printf("%s drills=%d managed=%s dust=%.1f heat=%.1f stress=%d wear=%.1f threat=%.1f delay=%d%n",
                mode, count, managed, a.dust, a.heat, a.stress(), a.damage, a.threat, a.extraDelay(mode));
        return a;
    }

    public static void main(String[] args) {
        var small = simulate(2, false, INDUSTRIAL);
        var large = simulate(8, false, INDUSTRIAL);
        var managed = simulate(8, true, INDUSTRIAL);
        var peaceful = simulate(8, false, EXPLORATION);
        var hard = simulate(8, false, SURVIVAL);
        check(small.dust < large.dust && small.threat < 60 && large.threat >= 60, "Scaling");
        check(managed.stress() < large.stress() && managed.damage < large.damage, "Mitigation");
        check(managed.cleanliness(INDUSTRIAL) > large.cleanliness(INDUSTRIAL), "Solar recovery");
        check(peaceful.damage == 0 && peaceful.extraDelay(EXPLORATION) == 0
                && peaceful.cleanliness(EXPLORATION) == 1, "Exploration");
        check(hard.extraDelay(SURVIVAL) > large.extraDelay(INDUSTRIAL), "Survival");
        large.threat = 100;
        for (int i = 0; i < 29; i++)
            large.step(0, 0, 0, 0, 0, true, false, 3, 25, INDUSTRIAL);
        check(large.threat < 40 && large.exhaust == 100, "Shutdown during warning");
        for (int i = 0; i < 1800; i++)
            large.step(0, 0, 0, 0, 0, true, false, 0, 0, INDUSTRIAL);
        check(large.idle(), "Recovery");
        small.step(8, 2, 8, 0, 10, false, false, 0, 3, INDUSTRIAL);
        check(small.exhaust == 12, "External pollution counted twice");
    }
}
