package cn.minerealms.ImmersiveAstra.environment.weather;

/** Local surface and subsurface weather for Mars and Venus. */
final class InnerWorlds {
    private static final int MAX_INTENSITY = 3;

    private InnerWorlds() {}

    static int intensity(String id, Exposure e) {
        if (id == null || e == null || e.duration() <= 0 || e.second() < 0 || e.second() >= e.duration()) return 0;
        return switch (id) {
            case "mars" -> mars(e);
            case "venus" -> venus(e);
            default -> 0;
        };
    }

    private static int mars(Exposure e) {
        int seed = mix(e.phase() ^ 0x4d415253);
        long distance = bandDistance(project(e, seed) - 4L * e.second(), seed, 1440);

        int level = distance <= 80 ? 3 : distance <= 192 ? 2 : distance <= 384 ? 1 : 0;
        level = fadeEdges(level, e);
        if (!e.sky()) level -= 2;
        if (e.depth() >= 6) level--;
        if (e.wet()) level--;
        if ("martian_canyon_creek".equals(e.biome())) level--;
        return clamp(level);
    }

    private static int venus(Exposure e) {
        int seed = mix(e.phase() ^ 0x56454e55);
        int level = 0;

        // A moving exposed-surface aerosol band is a gameplay proxy for variable cloud chemistry;
        // it does not imply acid rain at Venus's surface.
        if (e.sky() && e.depth() == 0 && isVenusSurface(e.biome())) {
            long distance = bandDistance(project(e, seed) - 2L * e.second(), seed, 1024);
            int haze = distance <= 40 ? 3 : distance <= 120 ? 2 : distance <= 256 ? 1 : 0;
            level = fadeEdges(haze, e);
        }

        if (e.nearVent() && isVenusCave(e.biome())) {
            int pulse = (int) Math.floorMod((long) e.second() + (seed >>> 1), 240L);
            int vent = pulse < 24 ? 3 : pulse < 58 ? 2 : pulse < 96 ? 1 : 0;
            if (e.depth() >= 18 && vent > 0) vent++;
            if (e.wet()) vent--;
            level = Math.max(level, clamp(vent));
        }
        return clamp(level);
    }

    private static boolean isVenusSurface(String biome) {
        return "venus_barren_plains".equals(biome) || "venus_eroded_plains".equals(biome);
    }

    private static boolean isVenusCave(String biome) {
        return "venus_sulfur_caverns".equals(biome) || "venus_basalt_rifts".equals(biome);
    }

    private static int fadeEdges(int level, Exposure e) {
        long eighth = (long) e.second() * 8 / e.duration();
        return eighth == 0 || eighth == 7 ? level - 1 : level;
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
