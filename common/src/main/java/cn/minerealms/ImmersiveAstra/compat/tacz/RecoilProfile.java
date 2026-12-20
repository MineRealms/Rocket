package cn.minerealms.ImmersiveAstra.compat.tacz;

/** Gameplay velocity deltas in blocks/tick. RPM and pellet count never multiply the fallback. */
final class RecoilProfile {
    private RecoilProfile() {}
    static double forAmmo(String id) {
        return switch (id) {
            case "tacz:50bmg", TaczIntegration.ROUND -> .25;
            case "tacz:12g" -> .055;
            case "tacz:9mm", "tacz:45acp", "tacz:57x28" -> .012;
            case "tacz:556x45", "tacz:545x39", "tacz:762x39" -> .022;
            case "tacz:762x51", "tacz:762x54", "tacz:338" -> .04;
            default -> .016;
        };
    }

    static double impulse(double gravity, boolean standing, double air, double supported, boolean retrofit) {
        // Surface support fades with gravity. In microgravity a swimming pose is not a prone brace.
        double g = Math.max(0, Math.min(1, gravity));
        double base = standing ? air * (1 - g) + supported * g : air;
        return base * (retrofit ? .8 : 1);
    }

    static double limit(double along, double impulse) {
        // Bound only the new impulse. Do not remove lateral momentum or clamp a faster existing flight.
        return Math.max(0, Math.min(impulse, .85 - along));
    }
}
