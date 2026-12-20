package cn.minerealms.ImmersiveAstra.environment.weather;

/** Visual geomagnetic activity at Earth and particle exposure during Proxima Centauri flares. */
final class Stellar {
    private static final int MAX_INTENSITY = 3;

    private Stellar() {}

    static int intensity(String id, Exposure e) {
        if (id == null || e == null || e.duration() <= 0 || e.second() < 0 || e.second() >= e.duration()) return 0;
        return switch (id) {
            case "overworld" -> earthAurora(e);
            case "proxima_centauri_b" -> proximaFlare(e);
            default -> 0;
        };
    }

    private static int earthAurora(Exposure e) {
        if (!e.sky()) return 0;
        int seed = mix(e.phase() ^ 0x45415254);
        long distance = bandDistance(project(e, seed) - 2L * e.second(), seed, 768);
        int activity = (long) e.second() * 5 / e.duration() == 2 ? 1 : 0;
        return activity != 0 && distance <= 224 ? 1 : 0;
    }

    private static int proximaFlare(Exposure e) {
        if (!isProximaSurface(e.biome())) return 0;

        int seed = mix(e.phase() ^ 0x50524f58);
        long distance = bandDistance(project(e, seed) - 10L * e.second(), seed, 1536);
        int level = distance <= 72 ? 3 : distance <= 192 ? 2 : distance <= 352 ? 1 : 0;
        long third = (long) e.second() * 8 / e.duration();
        int envelope = third <= 0 || third >= 7 ? 1 : third == 1 || third == 6 ? 2 : 3;
        level = Math.min(level, envelope);

        if (!e.sky()) level--;
        if (e.depth() >= 4) level--;
        if (e.depth() >= 12) level--;
        return clamp(level);
    }

    private static boolean isProximaSurface(String biome) {
        return "proxima_centauri_b_light_side".equals(biome)
                || "proxima_centauri_b_middle".equals(biome)
                || "proxima_centauri_b_dark_side".equals(biome);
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
