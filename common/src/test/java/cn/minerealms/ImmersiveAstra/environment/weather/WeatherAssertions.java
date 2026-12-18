package cn.minerealms.ImmersiveAstra.environment.weather;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

/** Standalone assertions for weather timing and local exposure; run with a Java 17 compiler. */
public final class WeatherAssertions {
    private record Probe(SpaceWeather event, String biome, int y, boolean wet, boolean sky,
                         int depth, boolean nearVent, int reachable) {}

    private WeatherAssertions() {}

    public static void main(String[] args) {
        checkSchedule();
        var probes = probes();
        var primarySamples = checkReachableAndBounded(probes);
        checkInvalidInputs(probes);
        checkCounterplay(primarySamples);
        System.out.println("Weather assertions passed across the registered event and biome paths.");
    }

    private static void checkSchedule() {
        var events = SpaceWeather.values();
        for (int i = 0; i < events.length; i++) {
            var event = events[i];
            check(SpaceWeather.of(event.dimension) == event, "dimension lookup for " + event);
            for (int j = i + 1; j < events.length; j++)
                check(!event.dimension.equals(events[j].dimension), "duplicate dimension " + event.dimension);

            if (event.period == 0) {
                check(event.at(0x51A7, 0) == null, "unscheduled event has no clock window: " + event);
                continue;
            }

            int activeSeconds = 0;
            int warningSeconds = 0;
            int starts = 0;
            int previous = Integer.MIN_VALUE;
            long horizon = 3L * event.period;
            for (long second = 0; second < horizon; second++) {
                var window = event.at(0x51A7, second);
                check(window != null, "scheduled event has a window: " + event);
                check(!(window.active() && window.warning()), "active and warning are exclusive: " + event);
                if (window.warning()) {
                    warningSeconds++;
                    check(window.second() >= -SpaceWeather.WARNING && window.second() < 0,
                            "warning is within the lead interval: " + event);
                } else if (window.active()) {
                    activeSeconds++;
                    check(window.second() >= 0 && window.second() < event.duration,
                            "active time is inside duration: " + event);
                    if (previous < 0) {
                        starts++;
                        check(window.second() == 0, "no skipped event start: " + event);
                        int start = Math.toIntExact(second);
                        int phase = window.phase();
                        for (int lead = 1; lead <= SpaceWeather.WARNING; lead++) {
                            var warning = event.at(0x51A7, start - lead);
                            check(warning.warning() && warning.second() == -lead && warning.phase() == phase,
                                    "continuous, same-seed forecast lead: " + event);
                        }
                        var end = event.at(0x51A7, start + event.duration);
                        check(!end.active() && !end.warning(), "no duplicate event at end: " + event);
                        var early = event.at(0x51A7, start - SpaceWeather.WARNING - 1L);
                        check(!early.warning(), "no warning before lead interval: " + event);
                    } else {
                        check(window.second() == previous + 1, "active seconds are contiguous: " + event);
                    }
                } else {
                    check(window.second() < -SpaceWeather.WARNING,
                            "quiet time is outside the warning interval: " + event);
                }
                previous = window.active() ? window.second() : Integer.MIN_VALUE;
            }
            check(activeSeconds == 3 * event.duration, "one full duration per cycle: " + event);
            check(warningSeconds == 3 * SpaceWeather.WARNING, "one warning per cycle: " + event);
            check(starts == 3, "one start per cycle: " + event);
        }
        check(SpaceWeather.of("missing:dimension") == null, "unknown dimension is ignored");
    }

    private static List<Probe> probes() {
        var probes = new ArrayList<Probe>();
        probes.add(new Probe(SpaceWeather.GEOMAGNETIC, "overworld", 64, false, true, 0, false, 1));
        probes.add(new Probe(SpaceWeather.DUST, "lunar_mare", 70, false, true, 0, true, 3));
        probes.add(new Probe(SpaceWeather.DUST, "lunar_plains", 70, false, true, 0, true, 3));
        probes.add(new Probe(SpaceWeather.SOLAR_WIND, "mercury_deltas", 64, false, true, 0, false, 3));
        probes.add(new Probe(SpaceWeather.SULFUR, "venus_barren_plains", 64, false, true, 0, false, 3));
        probes.add(new Probe(SpaceWeather.SULFUR, "venus_eroded_plains", 64, false, true, 0, false, 3));
        probes.add(new Probe(SpaceWeather.SULFUR, "venus_sulfur_caverns", 40, false, false, 20, true, 3));
        probes.add(new Probe(SpaceWeather.SULFUR, "venus_basalt_rifts", 40, false, false, 20, true, 3));
        probes.add(new Probe(SpaceWeather.SAND, "martian_wastelands", 64, false, true, 0, false, 3));
        probes.add(new Probe(SpaceWeather.SAND, "martian_canyon_creek", 48, false, true, 0, false, 2));
        probes.add(new Probe(SpaceWeather.VAPOUR, "ceres_salt_pans", 48, true, true, 0, true, 3));
        probes.add(new Probe(SpaceWeather.VAPOUR, "ceres_ice_faults", 48, false, true, 0, true, 3));
        probes.add(new Probe(SpaceWeather.VAPOUR, "ceres", 48, true, true, 0, true, 3));
        probes.add(new Probe(SpaceWeather.RADIATION, "jupiter_orbit", 123, false, true, 0, false, 3));
        probes.add(new Probe(SpaceWeather.ASH, "io_caldera", 80, false, true, 0, true, 3));
        probes.add(new Probe(SpaceWeather.ASH, "io_sulfur_flats", 54, false, true, 0, true, 2));
        probes.add(new Probe(SpaceWeather.ASH, "io", 70, false, true, 0, true, 3));
        probes.add(new Probe(SpaceWeather.QUAKE, "europa_fractures", 36, false, true, 0, false, 3));
        probes.add(new Probe(SpaceWeather.QUAKE, "europa_ice_plain", 70, false, true, 0, false, 1));
        probes.add(new Probe(SpaceWeather.QUAKE, "europa", 70, false, true, 0, false, 1));
        probes.add(new Probe(SpaceWeather.AURORA, "ganymede_aurora_belt", 100, false, true, 0, false, 3));
        probes.add(new Probe(SpaceWeather.AURORA, "ganymede_old_crust", 70, false, true, 0, false, 1));
        probes.add(new Probe(SpaceWeather.AURORA, "ganymede", 70, false, true, 0, false, 1));
        probes.add(new Probe(SpaceWeather.SHARDS, "saturn_rings", 123, false, true, 0, false, 3));
        probes.add(new Probe(SpaceWeather.PLUME, "enceladus_fissures", 40, false, true, 0, true, 3));
        probes.add(new Probe(SpaceWeather.PLUME, "enceladus_snowfield", 60, false, true, 0, false, 1));
        probes.add(new Probe(SpaceWeather.PLUME, "enceladus", 40, false, true, 0, true, 3));
        probes.add(new Probe(SpaceWeather.METHANE, "titan_methane_basin", 60, true, true, 0, true, 3));
        probes.add(new Probe(SpaceWeather.METHANE, "titan_dunes", 80, false, true, 0, false, 1));
        probes.add(new Probe(SpaceWeather.METHANE, "titan", 60, true, true, 0, true, 3));
        probes.add(new Probe(SpaceWeather.FROST, "pluto_nitrogen_flats", 60, false, true, 0, false, 3));
        probes.add(new Probe(SpaceWeather.FROST, "pluto_ridges", 80, false, true, 0, false, 2));
        probes.add(new Probe(SpaceWeather.FROST, "pluto", 60, false, true, 0, false, 3));
        probes.add(new Probe(SpaceWeather.FLARE, "proxima_centauri_b_light_side", 64, false, true, 0, false, 3));
        probes.add(new Probe(SpaceWeather.FLARE, "proxima_centauri_b_middle", 64, false, true, 0, false, 3));
        probes.add(new Probe(SpaceWeather.FLARE, "proxima_centauri_b_dark_side", 64, false, true, 0, false, 3));
        probes.add(new Probe(SpaceWeather.TIDE, "barnarda_c_seep", 48, true, true, 0, false, 3));
        probes.add(new Probe(SpaceWeather.TIDE, "barnarda_c_highlands", 90, true, true, 0, false, 1));
        probes.add(new Probe(SpaceWeather.TIDE, "barnarda_c", 48, true, true, 0, false, 2));
        return probes;
    }

    private static EnumMap<SpaceWeather, Exposure> checkReachableAndBounded(List<Probe> probes) {
        var primarySamples = new EnumMap<SpaceWeather, Exposure>(SpaceWeather.class);
        for (var probe : probes) {
            Exposure sample = findExposure(probe, probe.reachable());
            check(sample != null, "requested intensity is reachable: " + probe.event() + "/" + probe.biome());
            int peak = probe.event().intensity(sample);
            check(peak >= probe.reachable() && peak <= 3, "intensity is bounded: " + probe.event());
            primarySamples.putIfAbsent(probe.event(), sample);

            for (int phase : new int[] {Integer.MIN_VALUE, -12345, -1, 0, 1, 12345, Integer.MAX_VALUE}) {
                for (int second = 0; second < probe.event().duration; second++) {
                    int x = -12345 + second * 97;
                    int z = 7654 - second * 53;
                    var exposure = exposure(probe, x, z, second, phase);
                    int first = probe.event().intensity(exposure);
                    int again = probe.event().intensity(exposure);
                    check(first == again, "same exposure is deterministic: " + probe.event());
                    check(first >= 0 && first <= 3, "signed seed and negative coords stay bounded: " + probe.event());
                }
            }
        }
        return primarySamples;
    }

    private static void checkInvalidInputs(List<Probe> probes) {
        for (var probe : probes) {
            var base = exposure(probe, -1234567, 7654321, 0, Integer.MIN_VALUE);
            check(probe.event().intensity(copy(base, -1, base.duration(), base.phase(), base.depth(), base.biome(),
                    base.wet(), base.sky(), base.nearVent())) == 0, "negative elapsed time is safe: " + probe.event());
            check(probe.event().intensity(copy(base, base.duration(), base.duration(), base.phase(), base.depth(),
                    base.biome(), base.wet(), base.sky(), base.nearVent())) == 0,
                    "elapsed time at duration is safe: " + probe.event());
            check(probe.event().intensity(copy(base, 0, 0, base.phase(), base.depth(), base.biome(),
                    base.wet(), base.sky(), base.nearVent())) == 0, "zero duration is safe: " + probe.event());
            int first = probe.event().intensity(base);
            int again = probe.event().intensity(base);
            check(first == again && first >= 0 && first <= 3, "extreme negative coordinate is safe: " + probe.event());
        }
    }

    private static void checkCounterplay(EnumMap<SpaceWeather, Exposure> primarySamples) {
        for (var entry : primarySamples.entrySet()) {
            var event = entry.getKey();
            Exposure active = entry.getValue();
            int level = event.intensity(active);
            switch (event) {
                case GEOMAGNETIC, AURORA -> {
                    var covered = copy(active, active.second(), active.duration(), active.phase(), active.depth(),
                            active.biome(), active.wet(), false, active.nearVent());
                    if (event == SpaceWeather.GEOMAGNETIC)
                        check(event.intensity(covered) == 0, "earth aurora respects sky cover");
                    else {
                        check(event.intensity(covered) == level, "magnetic drift passes through cover");
                        var moved = copy(active, active.second(), active.duration(), active.phase(), active.depth(),
                                active.wet(), active.sky(), active.nearVent(), active.biome(),
                                active.x() + 256, active.z() + 256);
                        check(event.intensity(moved) == 0, "moving away from aurora belt is safe");
                    }
                }
                case ASH -> {
                    var covered = copy(active, active.second(), active.duration(), active.phase(), active.depth(),
                            active.biome(), active.wet(), false, active.nearVent());
                    var deep = copy(active, active.second(), active.duration(), active.phase(), 3, active.biome(),
                            active.wet(), true, active.nearVent());
                    check(event.intensity(covered) == 0 && event.intensity(deep) == 0,
                            "Io roof and deep shelter are safe");
                }
                case QUAKE -> {
                    var deep = copy(active, active.second(), active.duration(), active.phase(), 8, active.biome(),
                            active.wet(), active.sky(), active.nearVent());
                    check(event.intensity(deep) == 0, "Europa deep shelter is safe");
                }
                case TIDE -> {
                    var dry = copy(active, active.second(), active.duration(), active.phase(), active.depth(),
                            active.biome(), false, active.sky(), active.nearVent());
                    var highland = copy(active, active.second(), active.duration(), active.phase(), active.depth(),
                            active.wet(), active.sky(), active.nearVent(), "barnarda_c_highlands");
                    var deep = copy(active, active.second(), active.duration(), active.phase(), 4, active.biome(),
                            active.wet(), active.sky(), active.nearVent());
                    check(event.intensity(dry) < level, "dry Barnard C ground gives only a warning");
                    check(event.intensity(highland) <= 1, "Barnard C highlands remain mild");
                    check(event.intensity(deep) == 0, "Barnard C deep refuge is safe");
                }
                case DUST, SOLAR_WIND, SULFUR, SAND, VAPOUR, RADIATION, SHARDS, PLUME, METHANE, FROST -> {
                    var covered = copy(active, active.second(), active.duration(), active.phase(), active.depth(),
                            active.biome(), active.wet(), false, active.nearVent());
                    var buried = copy(active, active.second(), active.duration(), active.phase(), 24, active.biome(),
                            active.wet(), active.sky(), active.nearVent());
                    check(event.intensity(covered) <= level, "cover does not increase exposure: " + event);
                    check(event.intensity(buried) <= level, "depth does not increase exposure: " + event);
                }
            }
        }
    }

    private static Exposure findExposure(Probe probe, int wanted) {
        int low = probe.event() == SpaceWeather.SHARDS ? -680 : -1024;
        int high = probe.event() == SpaceWeather.SHARDS ? 680 : 1024;
        int step = probe.event() == SpaceWeather.SHARDS ? 16 : 32;
        int[] phases = {0, 1, -1, 17, -37, 0x5A17, Integer.MIN_VALUE, Integer.MAX_VALUE};
        for (int phase : phases)
            for (int x = low; x <= high; x += step)
                for (int z = low; z <= high; z += step) {
                    int worldZ = probe.event() == SpaceWeather.SHARDS ? z - 512 : z;
                    for (int second = 0; second < probe.event().duration; second++) {
                        var exposure = exposure(probe, x, worldZ, second, phase);
                        if (probe.event().intensity(exposure) >= wanted) return exposure;
                    }
                }
        return null;
    }

    private static Exposure exposure(Probe probe, int x, int z, int second, int phase) {
        return new Exposure(x, probe.y(), z, second, probe.event().duration, phase, probe.depth(),
                probe.biome(), probe.wet(), probe.sky(), probe.nearVent());
    }

    private static Exposure copy(Exposure e, int second, int duration, int phase, int depth, String biome,
                                 boolean wet, boolean sky, boolean nearVent) {
        return copy(e, second, duration, phase, depth, wet, sky, nearVent, biome, e.x(), e.z());
    }

    private static Exposure copy(Exposure e, int second, int duration, int phase, int depth, boolean wet,
                                 boolean sky, boolean nearVent, String biome) {
        return copy(e, second, duration, phase, depth, wet, sky, nearVent, biome, e.x(), e.z());
    }

    private static Exposure copy(Exposure e, int second, int duration, int phase, int depth, boolean wet,
                                 boolean sky, boolean nearVent, int x, int z) {
        return copy(e, second, duration, phase, depth, wet, sky, nearVent, e.biome(), x, z);
    }

    private static Exposure copy(Exposure e, int second, int duration, int phase, int depth, boolean wet,
                                 boolean sky, boolean nearVent, String biome, int x, int z) {
        return new Exposure(x, e.y(), z, second, duration, phase, depth, biome, wet, sky, nearVent);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
