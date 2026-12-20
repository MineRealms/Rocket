package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.expedition.BeltKinematics;

/** All flight distances are in blocks, dates and speeds in server ticks. */
final class VesselFlightProfile {
    static final double APEX = 6000;
    static final double TRANSITION = 384;
    static final int LOADING_LEAD = 160;
    static final int LOADING_LIMIT = 240;
    static final int CAPTURE_TICKS = 10;
    static final int HARD_LOCK_TICKS = 20;

    static double ease(double fraction) {
        double t = Math.max(0, Math.min(1, fraction));
        return t*t*t*(10+t*(-15+6*t));
    }

    static double altitude(double start, double end, int age, int duration) {
        return start + (end-start)*ease(age/(double)duration);
    }

    static int lowTicks(double from, double to) {
        // Extra time for a home port built low down. Bound the peak speed of the quintic.
        return Math.max(64, (int)Math.ceil(1.875*Math.abs(to-from)/7.5));
    }

    static int highTicks(int tier, int lowTicks) {
        return Math.max(96, BeltKinematics.duration(tier)/2-lowTicks);
    }

    static double approachLimit(double distance) {
        if (distance<=2) return .024;
        if (distance<=8) return Math.min(.12,Math.max(.024,distance-2));
        return Math.min(.28,Math.max(.12,distance-8));
    }

    static double brakingLimit(double speed, double distance, double acceleration) {
        return Math.min(speed, Math.sqrt(2*acceleration*Math.max(0, distance)));
    }

    static double holdDistance(double radius) {
        return Math.ceil(radius+3.5);
    }

    private VesselFlightProfile() {}
}
