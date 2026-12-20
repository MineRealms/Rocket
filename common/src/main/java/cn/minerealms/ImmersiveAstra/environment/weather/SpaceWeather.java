package cn.minerealms.ImmersiveAstra.environment.weather;

import java.util.HashMap;
import java.util.Map;

/** Uses game time rather than day time, so sleeping and /time set cannot restart a storm. */
enum SpaceWeather {
    GEOMAGNETIC("minecraft:overworld", 1800, 90, 0x68edc7),
    DUST("gcyr:luna", 0, 34, 0xb6b8bf),
    SOLAR_WIND("gcyr:mercury", 930, 65, 0xffc060),
    SULFUR("gcyr:venus", 1050, 95, 0xcdbc55),
    SAND("gcyr:mars", 1250, 145, 0xce6b42),
    VAPOUR("immersiveastra:ceres", 950, 55, 0xb9e6ed),
    RADIATION("immersiveastra:jupiter_orbit", 960, 78, 0xc89aff),
    ASH("immersiveastra:io", 830, 80, 0xfa6a25),
    QUAKE("immersiveastra:europa", 1100, 50, 0x98dafa),
    AURORA("immersiveastra:ganymede", 1210, 90, 0x58c6ea),
    SHARDS("immersiveastra:saturn_rings", 970, 60, 0xcbecff),
    PLUME("immersiveastra:enceladus", 870, 70, 0xe0f8fe),
    METHANE("immersiveastra:titan", 1030, 110, 0xc19853),
    FROST("immersiveastra:pluto", 1310, 110, 0xa7aede),
    FLARE("gcyr:proxima_centauri_b", 900, 75, 0xff7960),
    TIDE("immersiveastra:barnarda_c", 1100, 85, 0x6b477f);

    static final int WARNING = 40;
    private static final Map<String,SpaceWeather> DIMENSIONS = new HashMap<>();
    static {
        for (var front : values()) DIMENSIONS.put(front.dimension, front);
    }
    final String dimension;
    final String id;
    final int period, duration, color;

    SpaceWeather(String dimension, int period, int duration, int color) {
        this.dimension = dimension;
        this.id = dimension.substring(dimension.indexOf(':') + 1);
        this.period = period;
        this.duration = duration;
        this.color = color;
    }

    static SpaceWeather of(String dimension) { return DIMENSIONS.get(dimension); }

    record Window(int second, int phase) {
        boolean active() { return second >= 0; }
        boolean warning() { return second >= -WARNING && second < 0; }
    }

    private static long mix(long s) {
        s = (s ^ (s >>> 30)) * 0xbf58476d1ce4e5b9L;
        s = (s ^ (s >>> 27)) * 0x94d049bb133111ebL;
        return s ^ (s >>> 31);
    }

    // One event in the middle half of each cycle. At cycle boundaries the next forecast is identical.
    Window at(long seed, long seconds) {
        if (period == 0) return null; // Moon dust requires actual work.
        long base = mix(seed ^ dimension.hashCode());
        long cycle = Math.floorDiv(seconds, period);
        for (;;) {
            long phase = mix(base + cycle);
            long start = cycle * period + period / 4 + Math.floorMod(phase, period / 2);
            if (seconds < start + duration) return new Window((int)(seconds - start), (int)phase);
            cycle++;
        }
    }

    int intensity(Exposure e) {
        return switch (this) {
            case GEOMAGNETIC, FLARE -> Stellar.intensity(id, e);
            case DUST, SOLAR_WIND -> Airless.intensity(id, e);
            case SULFUR, SAND -> InnerWorlds.intensity(id, e);
            case VAPOUR, FROST -> Ices.intensity(id, e);
            case RADIATION, SHARDS -> Orbits.intensity(id, e);
            case ASH, QUAKE -> Jovian.intensity(id, e);
            case AURORA, TIDE -> OuterWorlds.intensity(id, e);
            case PLUME, METHANE -> Saturnian.intensity(id, e);
        };
    }

    double transmission(int intensity) {
        double loss = switch (this) {
            case SAND -> .23;
            case ASH, DUST -> .15;
            case SULFUR, METHANE, TIDE -> .12;
            case PLUME, VAPOUR, FROST -> .09;
            default -> 0;
        };
        return 1 - loss * Math.min(3, Math.max(0, intensity));
    }
}
