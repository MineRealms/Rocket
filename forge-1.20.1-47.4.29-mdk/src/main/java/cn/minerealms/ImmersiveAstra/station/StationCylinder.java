package cn.minerealms.ImmersiveAstra.station;

/** Seven-block circular section, sampled on the block grid around column 2, height 2. */
final class StationCylinder {
    static final int MIN = -1;
    static final int MAX = 5;
    private static final int[] HALF_WIDTHS = {1, 2, 3, 3, 3, 2, 1};
    private static final int[] SERVICE_WIDTH = {3, 4, 5, 5, 5, 5, 5, 4, 3};

    private StationCylinder() {}

    static boolean contains(int column, int y) {
        return y >= MIN && y <= MAX && Math.abs(column - 2) <= HALF_WIDTHS[y - MIN];
    }

    static char cell(int column, int y, int depth, int length, StationLayout layout) {
        if (!contains(column, y)) return ' ';
        boolean inner = contains(column - 1, y) && contains(column + 1, y)
                && contains(column, y - 1) && contains(column, y + 1);
        if (layout.elongated() && depth == length - 1 && !inner) return ' ';
        if (y == 0) return 'F';
        if (depth == 0 || depth == length - 1) return 'R';
        if (inner) return 'A';
        if (depth == 1 || depth == length - 2 || layout.elongated()
                && (depth == length / 3 || depth == 2 * length / 3)) return 'R';
        return y == 2 && Math.abs(column - 2) == 3 ? 'W' : 'C';
    }

    static char serviceCell(int column, int y, int depth, int length) {
        int u = Math.abs(column - 2);
        if (y < -2 || y > 6 || u > SERVICE_WIDTH[y + 2]) return ' ';
        if (y == 0) return 'F';
        if (depth == 0 || depth == length - 1) return 'R';
        if (u <= 3 && y >= 1 && y <= 4) return 'A';
        if (depth == 1 || depth == length - 2 || depth % 5 == 0) return 'R';
        if (y == 2 && u >= 4) return 'W';
        return 'C';
    }
}
