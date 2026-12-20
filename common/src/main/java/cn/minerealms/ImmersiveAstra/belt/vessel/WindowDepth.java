package cn.minerealms.ImmersiveAstra.belt.vessel;

/** Depth of an exterior proxy, measured from the camera to its near edge.
 * Keep windows and local traffic at unit scale. Beyond 40 blocks the mapped
 * edge approaches 96 monotonically, with matching slope at the transition.
 * Scaling translation and geometry together preserves the apparent size. */
public final class WindowDepth {
    private WindowDepth() {}

    public static float scale(double distance, double radius) {
        double edge = distance - radius;
        if (edge <= 40) return 1;
        double extra = edge - 40;
        return (float)((40 + 56 * extra / (56 + extra)) / edge);
    }
}
