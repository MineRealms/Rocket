package cn.minerealms.ImmersiveAstra.environment.weather;

/** Local, deterministic surface hazards for Io and Europa. */
final class Jovian {
    private static final int IO_X = 0x9E3779B9;
    private static final int IO_Z = 0x85EBCA6B;
    private static final int EUROPA_LINE_SPACING = 192;
    private static final int EUROPA_WAVE_SPACING = 512;

    private Jovian() {}

    static int intensity(String id, Exposure e) {
        if (id == null || e == null || e.duration() <= 0
                || e.second() < 0 || e.second() >= e.duration()) return 0;
        return switch (id) {
            case "io" -> io(e);
            case "europa" -> europa(e);
            default -> 0;
        };
    }

    private static int io(Exposure e) {
        String biome = e.biome();
        boolean caldera = "io_caldera".equals(biome);
        boolean sulfurFlats = "io_sulfur_flats".equals(biome);
        if (!(caldera || sulfurFlats || "io".equals(biome)) || !e.sky() || e.depth() >= 3) return 0;

        // One seeded vent per 256-block region sheds material down a narrow ballistic fan.
        int regionX = Math.floorDiv(e.x(), 256);
        int regionZ = Math.floorDiv(e.z(), 256);
        int regionHash = mix(e.phase() ^ regionX * IO_X ^ regionZ * IO_Z);
        int ventX = 16 + Math.floorMod(regionHash, 224);
        int ventZ = 16 + Math.floorMod(regionHash >>> 8, 224);
        int dx = Math.floorMod(e.x(), 256) - ventX;
        int dz = Math.floorMod(e.z(), 256) - ventZ;
        int direction = regionHash >>> 16 & 3;
        int along;
        int across;
        switch (direction) {
            case 0 -> { along = dx; across = dz; }
            case 1 -> { along = -dx; across = dz; }
            case 2 -> { along = dz; across = dx; }
            default -> { along = -dz; across = dx; }
        }

        int spatial;
        if (e.nearVent()) {
            spatial = 3;
        } else if (along >= -16 && along <= 224) {
            int width = 18 + Math.max(0, along) / 8;
            int lateral = Math.abs(across);
            spatial = lateral <= width / 2 ? 2 : lateral <= width ? 1 : 0;
        } else {
            spatial = 0;
        }
        if (spatial == 0) return 0;

        int progress = (int) ((long) e.second() * 100 / e.duration());
        int peak = 50 + Math.floorMod(e.phase(), 9) - 4;
        int elapsed = Math.abs(progress - peak);
        int temporal = elapsed <= 7 ? 3 : elapsed <= 17 ? 2 : elapsed <= 29 ? 1 : 0;
        int level = Math.min(spatial, temporal);
        if (sulfurFlats) level = Math.min(level, 2);
        // A shallow cut gives warning and cover; a roof or deeper shelter is safe.
        if (e.depth() > 0) level = Math.max(0, level - Math.min(2, e.depth()));
        return level;
    }

    private static int europa(Exposure e) {
        String biome = e.biome();
        boolean fractures = "europa_fractures".equals(biome);
        boolean icePlain = "europa_ice_plain".equals(biome);
        if (!(fractures || icePlain || "europa".equals(biome))) return 0;
        if (e.depth() >= 8) return 0;

        int seed = mix(e.phase() ^ 0xD1B54A35);
        boolean alongX = (seed & 1) == 0;
        int across = alongX ? e.z() : e.x();
        int along = alongX ? e.x() : e.z();
        int lineOffset = Math.floorMod(seed >>> 1, EUROPA_LINE_SPACING);
        int linePosition = Math.floorMod(Math.floorMod(across, EUROPA_LINE_SPACING) + lineOffset,
                EUROPA_LINE_SPACING);
        int distanceToFracture = Math.min(linePosition, EUROPA_LINE_SPACING - linePosition);

        int spatial;
        if (fractures) {
            spatial = distanceToFracture <= 5 ? 3 : distanceToFracture <= 13 ? 2
                    : distanceToFracture <= 25 ? 1 : 0;
        } else {
            spatial = distanceToFracture <= 7 ? 1 : 0;
        }
        if (spatial == 0) return 0;

        int progress = (int) ((long) e.second() * 100 / e.duration());
        int alongOffset = seed >>> 10 & (EUROPA_WAVE_SPACING - 1);
        int wavePosition = Math.floorMod(Math.floorMod(along, EUROPA_WAVE_SPACING) + alongOffset,
                EUROPA_WAVE_SPACING);
        int front = (int) ((long) progress * EUROPA_WAVE_SPACING / 100);
        int separation = Math.abs(wavePosition - front);
        int fromWavefront = Math.min(separation, EUROPA_WAVE_SPACING - separation);
        int wave = fromWavefront <= 20 ? 3 : fromWavefront <= 52 ? 2 : fromWavefront <= 104 ? 1 : 0;
        int level = Math.min(spatial, wave);

        // A roof, ice-water immersion, or a shallow trench blunts surface ice and ejecta hazards.
        if (!e.sky()) level--;
        if (e.wet()) level--;
        if (e.depth() > 0) level -= Math.min(2, e.depth() / 2 + 1);
        return Math.max(0, level);
    }

    private static int mix(int value) {
        value ^= value >>> 16;
        value *= 0x7FEB352D;
        value ^= value >>> 15;
        value *= 0x846CA68B;
        return value ^ value >>> 16;
    }
}
