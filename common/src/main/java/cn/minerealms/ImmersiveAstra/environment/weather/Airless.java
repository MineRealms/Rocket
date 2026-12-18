package cn.minerealms.ImmersiveAstra.environment.weather;

/** Local mining dust and solar-wind exposure for airless inner worlds. */
final class Airless {
    private static final int MAX_INTENSITY = 3;

    private Airless() {}

    static int intensity(String id, Exposure e) {
        if (id == null || e == null || e.duration() <= 0 || e.second() < 0 || e.second() >= e.duration()) return 0;
        return switch (id) {
            case "luna" -> luna(e);
            case "mercury" -> mercury(e);
            default -> 0;
        };
    }

    private static int luna(Exposure e) {
        if (!e.nearVent() || !isLunarSurface(e.biome())) return 0;

        // The local plume carries actual distance to its source, not a wind field in vacuum.
        int temporal = e.second() < 6 ? 3 : e.second() < 19 ? 2 : 1;
        int plume = e.phase() <= 4 ? 3 : e.phase() <= 10 ? 2 : 1;
        int level = Math.min(temporal, plume);
        if (!e.sky()) level -= 2;
        if (e.depth() >= 3) level--;
        if (e.wet()) level--;
        return clamp(level);
    }

    private static int mercury(Exposure e) {
        if (!"mercury_deltas".equals(e.biome())) return 0;

        int seed = mix(e.phase() ^ 0x4d455243);
        long distance = bandDistance(project(e, seed) - 6L * e.second(), seed, 1024);
        int level = distance <= 64 ? 3 : distance <= 160 ? 2 : distance <= 288 ? 1 : 0;
        long eighth = (long) e.second() * 8 / e.duration();
        if (eighth == 0 || eighth == 7) level--;
        if (!e.sky()) level--;
        if (e.depth() >= 8) level -= 2;
        return clamp(level);
    }

    private static boolean isLunarSurface(String biome) {
        return "lunar_mare".equals(biome) || "lunar_plains".equals(biome);
    }

    private static long project(Exposure e, int seed) {
        return switch ((seed >>> 29) & 3) {
            case 0 -> e.x();
            case 1 -> e.z();
            case 2 -> (long) e.x() + e.z();
            default -> (long) e.x() - e.z();
        };
    }

    private static long bandDistance(long position, int seed, int spacing) {
        long offset = Math.floorMod(seed >>> 5, spacing);
        long withinBand = Math.floorMod(position + offset, spacing);
        return Math.min(withinBand, spacing - withinBand);
    }

    private static int mix(int value) {
        value ^= value >>> 16;
        value *= 0x7feb352d;
        value ^= value >>> 15;
        value *= 0x846ca68b;
        return value ^ value >>> 16;
    }

    private static int clamp(int level) {
        return Math.max(0, Math.min(MAX_INTENSITY, level));
    }
}
