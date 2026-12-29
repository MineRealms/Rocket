package cn.minerealms.ImmersiveAstra.belt.vessel;

/** Radial depth in the cabin camera's frame. Keep the first 40 blocks at unit scale,
 * then approach 96 monotonically with matching slope at the transition. */
public final class WindowDepth {
    private WindowDepth() {}

    /** Every exterior vertex uses the same map, including the station and detailed rocks.
     * Scaling a whole mesh by its nearest edge lets a distant small rock cut through
     * a nearer large one. Scaling rays instead preserves direction and depth order. */
    public static float vertexScale(double x, double y, double z) {
        double squared = x*x + y*y + z*z;
        return squared <= 40*40 ? 1 : scale(Math.sqrt(squared), 0);
    }

    /** Retain the original near-edge helper for callers drawing a single isolated proxy. */
    public static float scale(double distance, double radius) {
        double edge = distance - radius;
        if (edge <= 40) return 1;
        double extra = edge - 40;
        return (float)((40 + 56 * extra / (56 + extra)) / edge);
    }
}
