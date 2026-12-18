package cn.minerealms.ImmersiveAstra.environment.weather;

/** Bounded Jupiter radiation corridors and Saturn ring-particle lanes. */
public final class Orbits {
    private static final int JUPITER = 0x4A555049;
    private static final int RINGS = 0x52494E47;
    private static final int DECK = 123;

    private Orbits() {}

    static int intensity(String id, Exposure e) {
        if (e == null || e.duration() <= 0 || e.second() < 0 || e.second() >= e.duration()
                || e.depth() > 0 || !e.sky()) return 0;
        if ("jupiter_orbit".equals(id)) return jupiter(e);
        if ("saturn_rings".equals(id)) return saturn(e);
        return 0;
    }

    private static int jupiter(Exposure e) {
        // The established habitat and spawn platform are centered at the origin. Keep the
        // game corridors outside it, within its working altitude, and leave a clear core.
        if (e.y() < DECK - 10 || e.y() > DECK + 16 || e.x() < -224 || e.x() > 224
                || e.z() < -224 || e.z() > 224) return 0;
        long x = e.x();
        long z = e.z();
        long radiusSquared = x * x + z * z;
        int band;
        if (radiusSquared >= 56L * 56 && radiusSquared <= 112L * 112) band = 0;
        else if (radiusSquared >= 148L * 148 && radiusSquared <= 216L * 216) band = 1;
        else return 0;

        int cellX = Math.floorDiv(e.x(), 32);
        int cellZ = Math.floorDiv(e.z(), 32);
        int drift = e.second() / 48;
        int corridor = hash(cellX - drift, cellZ + drift / 2, e.phase(), JUPITER + band);
        if ((corridor & 7) >= (band == 0 ? 5 : 4)) return 0;

        int offset = hash(cellX, cellZ, e.phase(), JUPITER ^ 0x3519) & 255;
        int pulse = Math.floorMod(e.second() + offset, 240);
        return pulse < 32 ? 1 : pulse < 48 ? 2 : pulse < 62 ? 3 : pulse < 78 ? 2 : pulse < 96 ? 1 : 0;
    }

    private static int saturn(Exposure e) {
        // OuterOrbitFeature keeps the access deck at Y=123 and places fragments in these
        // three curved bands around (0, -512). The broad windows include the generated ice.
        if (e.y() < DECK - 5 || e.y() > DECK + 3 || e.x() < -680 || e.x() > 680) return 0;
        long x = e.x();
        long z = (long) e.z() + 512;
        if (Math.abs(z) > 680) return 0;
        long radiusSquared = x * x + z * z;
        int band;
        if (inBand(radiusSquared, 548, 571)) band = 0;
        else if (inBand(radiusSquared, 576, 608)) band = 1;
        else if (inBand(radiusSquared, 621, 652)) band = 2;
        else return 0;

        int cellX = Math.floorDiv(e.x(), 16);
        int cellZ = Math.floorDiv(e.z(), 16);
        int drift = e.second() / 32;
        int lane = hash(cellX - drift, cellZ + drift, e.phase(), RINGS + band);
        if ((lane & 7) >= (band == 0 ? 6 : band == 1 ? 4 : 3)) return 0;

        int offset = hash(cellX, cellZ, e.phase(), RINGS ^ 0x6C21) & 127;
        int pulse = Math.floorMod(e.second() + offset, 210);
        return pulse < 18 ? 1 : pulse < 30 ? 2 : pulse < 42 ? 3 : pulse < 58 ? 2 : pulse < 74 ? 1 : 0;
    }

    private static boolean inBand(long radiusSquared, int low, int high) {
        return radiusSquared >= (long) low * low && radiusSquared <= (long) high * high;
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
