package cn.minerealms.ImmersiveAstra.dimension;

import net.minecraft.resources.ResourceLocation;

/** Local gravity for the expedition dimensions, as a fraction of Earth's. */
public final class FlightGravity {
    private FlightGravity() {}

    public static double expeditionScale(ResourceLocation dimension) {
        if (!dimension.getNamespace().equals("immersiveastra")) return 1.0;
        return switch (dimension.getPath()) {
            // The platforms and their occupants share the same free-fall trajectory.
            case "asteroid_belt", "jupiter_orbit", "saturn_rings" -> 0.0;
            case "ceres" -> surfaceScale(0.0275);
            case "io" -> surfaceScale(0.1832);
            case "europa" -> surfaceScale(0.1341);
            case "ganymede" -> surfaceScale(0.1456);
            case "enceladus" -> surfaceScale(0.0116);
            case "titan" -> surfaceScale(0.1381);
            case "pluto" -> surfaceScale(0.0632);
            default -> 1.0;
        };
    }

    /** A held vertical control can reverse existing drift without an abrupt velocity snap. */
    public static double verticalThrust(double velocity, boolean ascend, boolean descend) {
        double target = ascend == descend ? 0.0 : ascend ? 0.20 : -0.20;
        double change = Math.max(-0.13, Math.min(0.13, target - velocity));
        return velocity + change;
    }

    private static double surfaceScale(double measured) {
        if (measured < 0.05) return 0.0;
        if (measured >= 0.13 && measured <= 0.25) return 0.20;
        return measured;
    }
}
