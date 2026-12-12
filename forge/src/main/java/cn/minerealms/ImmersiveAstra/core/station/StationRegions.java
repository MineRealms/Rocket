package cn.minerealms.ImmersiveAstra.core.station;

/** Reserved coordinate space is not a chunk-loading request. Allocation never reuses a live slot. */
public final class StationRegions {
    public static final int REGION_CHUNKS = 2048;
    public static final int REGION_BLOCKS = REGION_CHUNKS * 16;
    public static final int GAP_BLOCKS = 4096;
    public static final int STRIDE = REGION_BLOCKS + GAP_BLOCKS;
    public static final int COLUMNS = 128;
    public static final int MAX_STATIONS = 16384;
    private StationRegions() {}
    public record Region(int slot, int x, int z) {
        public boolean contains(double px,double pz) {
            return Double.isFinite(px)&&Double.isFinite(pz)&&px>=x-REGION_BLOCKS/2
                    &&px<x+REGION_BLOCKS/2&&pz>=z-REGION_BLOCKS/2&&pz<z+REGION_BLOCKS/2;
        }
    }
    public static Region at(int slot) {
        if(slot<0||slot>=MAX_STATIONS)throw new IllegalArgumentException("Station region capacity exceeded");
        // Keep allocation away from old experimental objects around the host world's origin.
        return new Region(slot,STRIDE*(slot%COLUMNS+1),STRIDE*(slot/COLUMNS+1));
    }
    public static int slotAt(double x,double z){
        if(!Double.isFinite(x)||!Double.isFinite(z))return -1;
        double column=Math.floor(x/STRIDE+.5)-1;
        double row=Math.floor(z/STRIDE+.5)-1;
        if(column<0||column>=COLUMNS||row<0||row>=MAX_STATIONS/COLUMNS)return -1;
        int slot=(int)row*COLUMNS+(int)column;
        return at(slot).contains(x,z)?slot:-1;
    }
}
