package cn.minerealms.ImmersiveAstra.core.celestial;

import java.util.HashMap;
import java.util.Map;

/** Local calendar rates at 20 TPS. A Minecraft solar day spans 24,000 clock units. */
public final class PlanetDayCycle {
    public static final long DAY_LENGTH = 24_000;
    public static final long EARTH_TICKS = 12_000;
    private static final Map<String, Long> LENGTHS = lengths();

    private PlanetDayCycle() {}

    private static Map<String, Long> lengths() {
        Map<String, Long> result = new HashMap<>();
        PlanetEnvironment.profiles().forEach((id, profile) -> {
            double hours = profile.solarDayHours();
            if (!profile.orbital() && Double.isFinite(hours)) {
                result.put(id, id.equals("minecraft:overworld") ? EARTH_TICKS : Math.round(EARTH_TICKS * hours / 24));
            }
        });
        return Map.copyOf(result);
    }

    /** Zero leaves fixed skies, orbital sites and unmodeled dimensions on their existing clock. */
    public static long duration(String dimension) {
        return LENGTHS.getOrDefault(dimension, 0L);
    }

    /** The server and client use the same integer remainder between time packets. */
    public static long advance(long gameTime, long duration) {
        long phase = Math.floorMod(gameTime, duration);
        return (phase + 1) * DAY_LENGTH / duration - phase * DAY_LENGTH / duration;
    }

    /** Preserve the old fixed hours when converting an existing surface to a running calendar. */
    public static long initialTime(String dimension, long overworldTime) {
        long phase = switch (dimension) {
            case "immersiveastra:ceres", "immersiveastra:io", "immersiveastra:europa", "immersiveastra:ganymede",
                    "immersiveastra:enceladus", "immersiveastra:titan" -> 4500;
            case "immersiveastra:pluto", "immersiveastra:barnarda_c" -> 12750;
            default -> Math.floorMod(overworldTime, DAY_LENGTH);
        };
        return overworldTime - Math.floorMod(overworldTime, DAY_LENGTH) + phase;
    }
}
