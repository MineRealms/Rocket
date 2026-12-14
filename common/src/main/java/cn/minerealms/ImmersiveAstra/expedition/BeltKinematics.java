package cn.minerealms.ImmersiveAstra.expedition;

/** Server ticks, blocks and blocks/tick. No Minecraft dependency so the full timetable is testable. */
public final class BeltKinematics {
    private BeltKinematics() {}

    public static int duration(int grade) {
        return switch (grade) {
            case 1 -> 3000;
            case 2 -> 2100;
            case 3 -> 1500;
            case 4 -> 1000;
            case 5 -> 320;
            default -> throw new IllegalArgumentException("Missing expedition drive");
        };
    }

    public static int reserve(int grade) { return grade == 5 ? 425 : 169; }

    public static double speed(int grade) {
        return switch (grade) {
            case 1 -> 1.8;
            case 2 -> 2.4;
            case 3 -> 3.0;
            case 4, 5 -> 3.6;
            default -> 0;
        };
    }

    /** The payload follows at .30 or .52 blocks/tick. A snag stops thrust before the 32 m stow radius. */
    public static double towSpeed(boolean heavy,double distance) {
        double max=heavy?.27:.48;
        return max*Math.min(1,Math.max(0,(28-distance)/12));
    }

    public static double approachSpeed(double max,double distance) {
        double fraction=Math.min(1,Math.max(0,(distance-5)/27));
        return Math.min(max,.15+Math.max(0,max-.15)*fraction);
    }

    public static double rise(int elapsed, int duration) {
        double t = Math.min(1, Math.max(0, elapsed / (double) Math.min(360, duration / 2)));
        return t*t*t*(10+t*(-15+6*t));
    }

    public static double brakingDistance(double speed, double brake) {
        return speed*speed/(2*brake) + 2*speed + .5;
    }

    public static double limit(double clear, double brake) {
        // Inverse of brakingDistance with two extra ticks of reaction time.
        return Math.max(0, Math.sqrt(4*brake*brake + 2*brake*Math.max(0,clear-.5)) - 2*brake);
    }
}
