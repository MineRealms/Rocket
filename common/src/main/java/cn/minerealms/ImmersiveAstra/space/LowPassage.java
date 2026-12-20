package cn.minerealms.ImmersiveAstra.space;

import java.util.function.DoublePredicate;

final class LowPassage {
    private static final double[] VERTICAL_STEPS = {-.1, .1, -.2, .2, -.3, .3, -.4, .4, -.5, .5};

    private LowPassage() {}

    /** Find the nearest safe entry height, or NaN if the route ahead is tall or obstructed. */
    static double entryShift(DoublePredicate standingAhead, DoublePredicate swimmingAhead,
                             DoublePredicate swimmingHere) {
        if (standingAhead.test(0)) return Double.NaN;
        if (swimmingAhead.test(0)) return 0;
        for (double step : VERTICAL_STEPS) {
            if (swimmingHere.test(step) && swimmingAhead.test(step) && !standingAhead.test(step)) return step;
        }
        return Double.NaN;
    }
}
