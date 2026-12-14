package cn.minerealms.ImmersiveAstra.space;

public final class ForwardTapsAssertions {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        var taps = new ForwardTaps();
        taps.update(true, 1);
        taps.update(true, 2);
        check(!taps.active(), "holding the first press does not trigger swimming");
        taps.update(false, 3);
        taps.update(true, 8);
        check(taps.active(), "second press inside the window triggers swimming");
        taps.update(true, 30);
        check(taps.active(), "swimming lasts while holding forward");
        taps.update(false, 31);
        check(!taps.active(), "release ends the gesture");
        taps.update(true, 32);
        check(!taps.active(), "a new gesture requires a fresh double tap");
        taps.update(false, 33);
        taps.update(true, 45);
        check(!taps.active(), "the gesture expires between presses");
        taps.reset();
        taps.update(false, 46);
        taps.update(true, 47);
        check(!taps.active(), "reset discards input from a prior session");
        taps.reset();
        taps.update(true, 48);
        taps.update(false, 48);
        taps.update(true, 48);
        check(taps.active(), "packets sampled on separate client ticks may arrive in one server tick");

        check(LowPassage.entryShift(y -> false, y -> y >= -.1 && y <= .3, y -> true) == 0,
                "enter a horizontal one-block channel at floor level");
        check(LowPassage.entryShift(y -> false, y -> y <= -.3 && y >= -.6, y -> true) == -.3,
                "descend to an opening when drifting above the channel");
        check(LowPassage.entryShift(y -> false, y -> y >= .3 && y <= .6, y -> true) == .3,
                "rise to an opening when drifting below the channel");
        check(Double.isNaN(LowPassage.entryShift(y -> false, y -> y == .3, y -> y < .2)),
                "do not steer through an obstruction before the entrance");
        check(Double.isNaN(LowPassage.entryShift(y -> true, y -> true, y -> true)),
                "a full-height route needs no pose change");
        check(Double.isNaN(LowPassage.entryShift(y -> false, y -> false, y -> true)),
                "a solid wall cannot be entered");
    }
}
