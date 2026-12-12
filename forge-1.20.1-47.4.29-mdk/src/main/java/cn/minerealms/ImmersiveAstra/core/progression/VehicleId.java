package cn.minerealms.ImmersiveAstra.core.progression;

/** Ids of the surface-launched vehicle families in the aerospace catalog. */
public enum VehicleId {
    P_01("P-01"),
    L_10("L-10"),
    C_20("C-20"),
    H_40("H-40"),
    S_50("S-50");

    private final String symbol;

    VehicleId(String symbol) { this.symbol = symbol; }

    public String symbol() { return symbol; }

    @Override public String toString() { return symbol; }

    /** Returns null for null or unknown symbols; this is metadata lookup, not authorization. */
    public static VehicleId fromSymbol(String symbol) {
        if (symbol == null) return null;
        for (VehicleId id : values()) {
            if (id.symbol.equals(symbol)) return id;
        }
        return null;
    }
}
