package cn.minerealms.ImmersiveAstra.environment.weather;

/** Local, seed-stable Titan rain and Saturnian moon plume exposure. */
public final class Saturnian {
    private static final int RAIN = 0x54495441;
    private static final int JET = 0x454E4345;

    private Saturnian() {}

    static int intensity(String id, Exposure e) {
        if (e == null || e.duration() <= 0 || e.second() < 0 || e.second() >= e.duration()
                || e.depth() > 0 || !e.sky()) return 0;

        if ("titan".equals(id)) return titan(e);
        if ("enceladus".equals(id)) return enceladus(e);
        return 0;
    }

    private static int titan(Exposure e) {
        String biome = e.biome();
        boolean basin = "titan_methane_basin".equals(biome) || "titan".equals(biome);
        boolean dunes = "titan_dunes".equals(biome);
        if (!basin && !dunes) return 0;

        int cellX = Math.floorDiv(e.x(), 96);
        int cellZ = Math.floorDiv(e.z(), 96);
        // A seeded storm front drifts across 96-block cells while local showers pulse.
        int drift = e.second() / 48;
        int front = hash(cellX - drift, cellZ + drift / 2, e.phase(), RAIN);
        int showerOffset = hash(cellX, cellZ, e.phase(), RAIN ^ 0x5A17) & 127;
        int shower = Math.floorMod(e.second() + showerOffset, 180);
        int level = 0;
        if ((front & 7) <= (basin ? 4 : 2) && shower < 92) {
            level = basin && (e.wet() || e.y() <= 70) && shower < 68 ? 2 : 1;
        }

        // Fictional local cryogenic methane vents use a warning ramp, then a brief jet.
        if (basin && e.nearVent()) {
            int ventOffset = hash(cellX, cellZ, e.phase(), JET) & 255;
            int pulse = Math.floorMod(e.second() + ventOffset, 88);
            int vent = pulse < 12 ? 1 : pulse < 22 ? 2 : pulse < 34 ? 3 : pulse < 48 ? 2 : pulse < 60 ? 1 : 0;
            level = Math.max(level, vent);
        }
        return dunes ? Math.min(level, 2) : level;
    }

    private static int enceladus(Exposure e) {
        String biome = e.biome();
        boolean fissures = "enceladus_fissures".equals(biome) || "enceladus".equals(biome);
        boolean snowfield = "enceladus_snowfield".equals(biome);
        if (!fissures && !snowfield) return 0;

        int cellX = Math.floorDiv(e.x(), 64);
        int cellZ = Math.floorDiv(e.z(), 64);
        int level = 0;

        // Narrow fallout patches drift independently of the active south-polar vent sites.
        int drift = e.second() / 64;
        int patch = hash(cellX - drift / 2, cellZ + drift, e.phase(), JET ^ 0x1103);
        if ((patch & 15) < (fissures ? 5 : 2)) {
            int offset = hash(cellX, cellZ, e.phase(), JET ^ 0x39A1) & 127;
            int fallout = Math.floorMod(e.second() + offset, 240);
            if (fallout < 42) level = 1;
        }

        // Active jets are local to the fissure corridors: retreat under cover or leave the vent area.
        if (fissures && e.nearVent()) {
            int offset = hash(cellX, cellZ, e.phase(), JET) & 255;
            int pulse = Math.floorMod(e.second() + offset, 90);
            int jet = pulse < 16 ? 1 : pulse < 30 ? 2 : pulse < 44 ? 3 : pulse < 60 ? 2 : pulse < 76 ? 1 : 0;
            level = Math.max(level, jet);
        }
        return level;
    }

    private static int hash(int x, int z, int seed, int salt) {
        int h = seed ^ salt ^ (x * 0x9E3779B9) ^ Integer.rotateLeft(z * 0x85EBCA6B, 13);
        h ^= h >>> 16;
        h *= 0x7FEB352D;
        h ^= h >>> 15;
        h *= 0x846CA68B;
        return h ^ (h >>> 16);
    }
}
