package cn.minerealms.ImmersiveAstra.station;

public final class StationMaterials {
    public static final String CORE = "station_core";
    public static final String STRUCTURAL_PACK = "station_structural_pack";
    public static final String PRECISION_FEED = "station_precision_feed";
    public static final String LAMINATED_MATRIX = "station_laminated_matrix";

    private StationMaterials() {}

    static int packsForBlocks(int blocks) {
        return (blocks + 31) / 32;
    }
}
