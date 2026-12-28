package cn.minerealms.ImmersiveAstra.telemetry;

import java.util.List;

/** Numeric channels shared by the workflow picker, the server and the digital board. */
public final class EnvironmentMetrics {
    public static final List<String> KEYS = List.of(
            "env_weather", "env_warning", "env_light", "env_low", "env_net", "env_deficit", "env_reserve",
            "env_dust", "env_heat", "env_pollution", "env_stress", "env_threat", "env_filter", "env_service",
            "env_stability", "env_relations", "env_recovery", "env_reason");

    private EnvironmentMetrics() {}

    public static Long value(String key, int sample) {
        if (!KEYS.contains(key)) return null;
        if (key.equals("env_net")) return sample == Integer.MIN_VALUE ? null : (long) sample;
        return sample < 0 ? null : (long) sample;
    }
}
