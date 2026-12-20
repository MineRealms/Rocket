package cn.minerealms.ImmersiveAstra.core.station;

/** Allocation slots retain their original centers and stride in both loaders. */
public final class StationRegions {
    public static final int REGION_CHUNKS = 2048; // Saved allocation schema, not active size.
    public static final int REGION_BLOCKS = REGION_CHUNKS * 16;
    public static final int GAP_BLOCKS = 4096;
    public static final int STRIDE = REGION_BLOCKS + GAP_BLOCKS;
    public static final int COLUMNS = 128;
    public static final int MAX_STATIONS = 16384;
    public static final int HALF_WIDTH = 1024;
    public static final int MIN_CLEARANCE = 8192;

    private StationRegions() {}

    public record Region(int slot, int x, int z) {
        public boolean contains(double px, double pz) {
            return new Area(x,z).contains(px,pz);
        }
    }

    public record Area(int x, int z) {
        public boolean contains(double px, double pz) {
            return px >= x - HALF_WIDTH && px < x + HALF_WIDTH
                    && pz >= z - HALF_WIDTH && pz < z + HALF_WIDTH;
        }

        public boolean containsBox(double minX, double minZ, double maxX, double maxZ) {
            return minX >= x - HALF_WIDTH && minZ >= z - HALF_WIDTH
                    && maxX <= x + HALF_WIDTH && maxZ <= z + HALF_WIDTH;
        }

        /** Positive inside: +X east, -X west, +Z south, -Z north. */
        public double distance(double minX, double minZ, double maxX, double maxZ, int side) {
            return switch (side) {
                case 0 -> x + HALF_WIDTH - maxX;
                case 1 -> minX - (x - HALF_WIDTH);
                case 2 -> z + HALF_WIDTH - maxZ;
                case 3 -> minZ - (z - HALF_WIDTH);
                default -> throw new IllegalArgumentException("Invalid boundary direction");
            };
        }

        public int nearestSide(double minX, double minZ, double maxX, double maxZ) {
            int side = 0;
            for (int i = 1; i < 4; i++) {
                if (distance(minX,minZ,maxX,maxZ,i) < distance(minX,minZ,maxX,maxZ,side)) side = i;
            }
            return side;
        }

        public boolean hasClearance(Area other) {
            long dx = Math.max(0, Math.abs((long)x - other.x) - 2L * HALF_WIDTH);
            long dz = Math.max(0, Math.abs((long)z - other.z) - 2L * HALF_WIDTH);
            if (dx >= MIN_CLEARANCE || dz >= MIN_CLEARANCE) return true;
            return dx * dx + dz * dz >= (long) MIN_CLEARANCE * MIN_CLEARANCE;
        }

        /** Fade only the velocity pointing out of the active area. */
        public double dampAxis(double velocity, double low, double high, boolean xAxis) {
            if (velocity == 0) return 0;
            int side = xAxis ? (velocity > 0 ? 0 : 1) : (velocity > 0 ? 2 : 3);
            double distance = xAxis ? distance(low,z,high,z,side) : distance(x,low,x,high,side);
            return velocity * Math.max(0, Math.min(1, distance / 16));
        }
    }

    public static Region at(int slot) {
        if (slot < 0 || slot >= MAX_STATIONS) throw new IllegalArgumentException("Station region capacity exceeded");
        return new Region(slot, STRIDE * (slot % COLUMNS + 1), STRIDE * (slot / COLUMNS + 1));
    }

    public static int allocationSlotAt(double x, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(z)) return -1;
        double column = Math.floor(x / STRIDE + .5) - 1;
        double row = Math.floor(z / STRIDE + .5) - 1;
        if (column < 0 || column >= COLUMNS || row < 0 || row >= MAX_STATIONS / COLUMNS) return -1;
        return (int)row * COLUMNS + (int)column;
    }

    public static int legacySlotAt(double x, double z) {
        int slot = allocationSlotAt(x,z);
        if (slot < 0) return -1;
        var region = at(slot);
        return x >= region.x() - REGION_BLOCKS / 2 && x < region.x() + REGION_BLOCKS / 2
                && z >= region.z() - REGION_BLOCKS / 2 && z < region.z() + REGION_BLOCKS / 2 ? slot : -1;
    }

    public static int slotAt(double x, double z) {
        int slot = allocationSlotAt(x,z);
        return slot >= 0 && at(slot).contains(x,z) ? slot : -1;
    }
}
