package cn.minerealms.ImmersiveAstra.environment.weather;

/** Local, deterministic Ceres vapor-jet and Pluto nitrogen-frost exposure. */
public final class Ices {
    private static final int CERES = 0x43455245;
    private static final int PLUTO = 0x504C5554;

    private Ices() {}

    static int intensity(String id, Exposure e) {
        if (e == null || e.duration() <= 0 || e.second() < 0 || e.second() >= e.duration()
                || e.depth() > 0 || !e.sky()) return 0;

        if ("ceres".equals(id)) return ceres(e);
        if ("pluto".equals(id)) return pluto(e);
        return 0;
    }

    private static int ceres(Exposure e) {
        String biome = e.biome();
        boolean saltPans = "ceres_salt_pans".equals(biome) || "ceres".equals(biome);
        boolean faults = "ceres_ice_faults".equals(biome);
        if (!saltPans && !faults) return 0;

        int cellX = Math.floorDiv(e.x(), 64);
        int cellZ = Math.floorDiv(e.z(), 64);
        int drift = e.second() / 56;
        int steamPatch = hash(cellX - drift, cellZ + drift / 2, e.phase(), CERES ^ 0x0137);
        if (faults && e.nearVent()) {
            int pulse = Math.floorMod(e.phase() + e.second(), 50);
            return pulse < 8 ? 1 : pulse < 16 ? 2 : pulse < 26 ? 3 : pulse < 38 ? 2 : 0;
        }
        if ((steamPatch & 15) >= (faults ? 4 : 2)) return 0;

        int offset = hash(cellX, cellZ, e.phase(), CERES) & 255;
        int pulse = Math.floorMod(e.second() + offset, 320);
        int level = pulse < 18 ? 1 : pulse < 30 ? 2 : pulse < 42 ? 3 : pulse < 58 ? 2 : pulse < 72 ? 1 : 0;
        if (saltPans && !e.wet() && !e.nearVent()) level = Math.min(level, 2);
        return level;
    }

    private static int pluto(Exposure e) {
        String biome = e.biome();
        boolean flats = "pluto_nitrogen_flats".equals(biome) || "pluto".equals(biome);
        boolean ridges = "pluto_ridges".equals(biome);
        if (!flats && !ridges) return 0;

        int cellX = Math.floorDiv(e.x(), 112);
        int cellZ = Math.floorDiv(e.z(), 112);
        int drift = e.second() / 72;
        int front = hash(cellX + drift, cellZ - drift / 2, e.phase(), PLUTO ^ 0x7F11);
        if ((front & 7) >= (flats ? 5 : 3)) return 0;

        int offset = hash(cellX, cellZ, e.phase(), PLUTO) & 255;
        int pulse = Math.floorMod(e.second() + offset, 420);
        int level = pulse < 24 ? 1 : pulse < 44 ? 2 : pulse < 62 ? 3 : pulse < 84 ? 2 : pulse < 110 ? 1 : 0;
        if (e.wet()) level = Math.max(level, 1);
        return ridges ? Math.min(level, 2) : level;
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
