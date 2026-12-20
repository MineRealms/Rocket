package cn.minerealms.ImmersiveAstra.environment.weather;

/** Seeded magnetic and liquid-surface disturbances for Ganymede and fictional Barnard C. */
final class OuterWorlds {
    private static final int GANYMEDE_SPACING = 512;
    private static final int BARNARD_SPACING = 256;

    private OuterWorlds() {}

    static int intensity(String id, Exposure e) {
        if (id == null || e == null || e.duration() <= 0
                || e.second() < 0 || e.second() >= e.duration()) return 0;
        return switch (id) {
            case "ganymede" -> ganymede(e);
            case "barnarda_c" -> barnard(e);
            default -> 0;
        };
    }

    private static int ganymede(Exposure e) {
        String biome = e.biome();
        boolean auroraBelt = "ganymede_aurora_belt".equals(biome);
        boolean oldCrust = "ganymede_old_crust".equals(biome);
        if (!(auroraBelt || oldCrust || "ganymede".equals(biome))) return 0;

        int seed = mix(e.phase() ^ 0x9E3779B9);
        boolean acrossX = (seed & 1) == 0;
        int across = acrossX ? e.x() : e.z();
        int offset = seed >>> 1 & (GANYMEDE_SPACING - 1);
        int position = Math.floorMod(Math.floorMod(across, GANYMEDE_SPACING) + offset,
                GANYMEDE_SPACING);
        int progress = (int) ((long) e.second() * 100 / e.duration());
        int front = (int) ((long) progress * GANYMEDE_SPACING / 100);
        int separation = Math.abs(position - front);
        int distance = Math.min(separation, GANYMEDE_SPACING - separation);

        int spatial;
        if (auroraBelt) {
            spatial = distance <= 8 ? 3 : distance <= 20 ? 2 : distance <= 38 ? 1 : 0;
        } else {
            // A faint, broad field swing reaches old crust without turning it into an aurora zone.
            spatial = distance <= 12 ? 1 : 0;
        }
        if (spatial == 0) return 0;

        int center = 50 + Math.floorMod(seed >>> 20, 9) - 4;
        int elapsed = Math.abs(progress - center);
        int temporal = elapsed <= 9 ? 3 : elapsed <= 21 ? 2 : elapsed <= 34 ? 1 : 0;
        int level = Math.min(spatial, temporal);
        if (oldCrust) level = Math.min(level, 1);
        // Magnetic disturbances pass through rock and liquid; shelter does not mute the reading.
        return level;
    }

    private static int barnard(Exposure e) {
        String biome = e.biome();
        boolean seep = "barnarda_c_seep".equals(biome);
        boolean highlands = "barnarda_c_highlands".equals(biome);
        if (!(seep || highlands || "barnarda_c".equals(biome)) || e.depth() >= 4) return 0;

        int seed = mix(e.phase() ^ 0xC2B2AE35);
        boolean acrossX = (seed & 1) == 0;
        int across = acrossX ? e.x() : e.z();
        int acrossOffset = Math.floorMod(seed >>> 1, BARNARD_SPACING);
        int position = Math.floorMod(Math.floorMod(across, BARNARD_SPACING) + acrossOffset,
                BARNARD_SPACING);
        int progress = (int) ((long) e.second() * 100 / e.duration());
        int front = (int) ((long) progress * BARNARD_SPACING / 100);
        int separation = Math.abs(position - front);
        int distance = Math.min(separation, BARNARD_SPACING - separation);
        int spatial = distance <= 12 ? 3 : distance <= 32 ? 2 : distance <= 64 ? 1 : 0;
        if (spatial == 0) return 0;

        int level = spatial;
        if (e.wet()) level = Math.min(3, level + 1);
        else level = Math.min(1, level); // Dry ground only receives a low-level approach warning.
        if (!e.sky()) level--;
        if (e.depth() > 0) level -= Math.min(2, e.depth() / 2 + 1);
        if (highlands) level = Math.min(level, 1);
        if (!seep && !highlands) level = Math.min(level, 2);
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
