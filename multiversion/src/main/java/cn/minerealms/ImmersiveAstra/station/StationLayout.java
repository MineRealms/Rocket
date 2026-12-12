package cn.minerealms.ImmersiveAstra.station;

/** Stable blueprint versions. Existing construction cursors use the original cell order. */
enum StationLayout {
    LEGACY(0, 7, 0, 0, 0),
    CYLINDRICAL(1, 7, 0, 0, 0),
    COMPACT(2, 7, 9, 8, 2),
    EXTENDED(3, 19, 25, 14, 5),
    PHASED(4, 19, 25, 14, 5);

    final int id;
    final int serviceLength;
    final int nodeZ;
    final int levelSpacing;
    final int moduleOffset;

    StationLayout(int id, int serviceLength, int nodeZ, int levelSpacing, int moduleOffset) {
        this.id = id;
        this.serviceLength = serviceLength;
        this.nodeZ = nodeZ;
        this.levelSpacing = levelSpacing;
        this.moduleOffset = moduleOffset;
    }

    boolean cylindrical() { return this != LEGACY; }

    boolean stacked() { return id >= COMPACT.id; }

    boolean elongated() { return this == EXTENDED || this == PHASED; }

    static StationLayout byId(int id) {
        for (var layout : values()) if (layout.id == id) return layout;
        throw new IllegalStateException("Unknown station hull layout " + id);
    }
}
