package cn.minerealms.ImmersiveAstra.planetary;

import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

/** One stable ten-slot series per destination. Slot numbers are part of saved world data. */
public final class PlanetSeries {
    private PlanetSeries() {}

    private static final String[] PLANETS = {
            "luna", "mars", "asteroid_belt", "venus", "mercury", "proxima_centauri_b", "ceres",
            "jupiter_orbit", "io", "europa", "ganymede", "saturn_rings", "enceladus", "titan", "pluto", "barnarda_c"
    };
    private static final Set<String> LOOSE = Set.of("geo_saturn_rings_02", "geo_titan_01");
    private static final Set<String> GLAZING = Set.of(
            "geo_venus_04", "geo_europa_04", "geo_barnarda_c_04", "geo_saturn_rings_01"
    );
    private static final Set<String> POROUS_FACES = Set.of("geo_proxima_centauri_b_04", "geo_saturn_rings_04");
    private static final Set<String> ICE = Set.of(
            "geo_europa_01", "geo_europa_02", "geo_ganymede_02", "geo_enceladus_01", "geo_enceladus_02",
            "geo_pluto_02", "geo_titan_02"
    );

    public record Part(String id, int slot) {
        public boolean isBlock() { return slot <= 6; }
        public boolean isTerrain() { return slot <= 4; }
        public boolean isWorkstation() { return isBlock() && !isTerrain(); }
        public Surface surface() {
            if (isWorkstation()) return Surface.METAL;
            if (GLAZING.contains(id)) return Surface.GLASS;
            if (POROUS_FACES.contains(id)) return Surface.POROUS;
            if (LOOSE.contains(id)) return Surface.GRAVEL;
            if (ICE.contains(id)) return Surface.ICE;
            return Surface.STONE;
        }
    }

    public enum Surface { METAL, GLASS, POROUS, GRAVEL, ICE, STONE }

    public static final List<Part> ALL = java.util.Arrays.stream(PLANETS)
            .flatMap(body -> IntStream.rangeClosed(1, 10)
                    .mapToObj(slot -> new Part("geo_" + body + (slot < 10 ? "_0" : "_") + slot, slot)))
            .toList();
}
