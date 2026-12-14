package cn.minerealms.ImmersiveAstra.planetary.shared;

import java.util.Optional;

/** Resource IDs do not depend on ordinal or translated text. Tiers follow GT's EV=4 .. UV=8. */
public enum SurveySite {
    LUNA("luna",4, "lunar_stone", "cobbled_lunar_stone"),
    MARS("mars",5, "martian_rock", "cobbled_martian_rock"),
    BELT("asteroid_belt",5),
    VENUS("venus",6,"venusian_rock","cobbled_venusian_rock"),
    MERCURY("mercury",6,"mercurian_rock","cobbled_mercurian_rock"),
    PROXIMA("proxima_centauri_b",7,"proximian_stone","cobbled_proximian_stone"),
    CERES("ceres",6),
    JUPITER("jupiter_orbit",7),
    IO("io",7),
    EUROPA("europa",7),
    GANYMEDE("ganymede",7),
    RINGS("saturn_rings",8),
    ENCELADUS("enceladus",8),
    TITAN("titan",8),
    PLUTO("pluto",8),
    BARNARD("barnarda_c",8);

    public final String id, dimension;
    public final int tier;
    public final java.util.List<String> sourceRocks;

    SurveySite(String id, int tier, String... rocks) {
        this.id=id;
        this.tier=tier;
        this.sourceRocks=java.util.List.of(rocks);
        this.dimension=(rocks.length==0 ? "immersiveastra:" : "gcyr:")+id;
    }

    public String part(int n) {
        if (n<1 || n>10) throw new IllegalArgumentException("Invalid survey part "+n);
        return "geo_"+id+"_"+(n<10?"0":"")+n;
    }

    public static Optional<SurveySite> station(String path) {
        if (!path.startsWith("geo_") || !(path.endsWith("_05") || path.endsWith("_06"))) return Optional.empty();
        for (var site:values()) if (path.equals(site.part(5)) || path.equals(site.part(6))) return Optional.of(site);
        return Optional.empty();
    }

    /** The workstation always permits one batch. Terrain, time and placement give a second. */
    public boolean favorable(int y, boolean sky, int light, long dayTime, int horizontalDistance) {
        long t=Math.floorMod(dayTime,24000);
        return switch(this) {
            case LUNA, MERCURY -> sky && t<=12000;
            case MARS, VENUS, IO, BARNARD -> y<60;
            case BELT, RINGS -> horizontalDistance>=128;
            case PROXIMA -> light>=4 && light<=11;
            case CERES, EUROPA -> y<40;
            case JUPITER -> y>=128;
            case GANYMEDE -> sky && y>=90;
            case ENCELADUS -> t%3000<1000;
            case TITAN -> y>=54 && y<=70;
            case PLUTO -> sky && t>=13000 && t<23000;
        };
    }
}
