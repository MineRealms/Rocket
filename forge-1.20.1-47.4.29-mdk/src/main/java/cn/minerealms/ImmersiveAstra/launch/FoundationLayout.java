package cn.minerealms.ImmersiveAstra.launch;

import java.util.ArrayList;
import java.util.List;

/** The built GT foundation, independent of the service tower's visual height. */
public final class FoundationLayout {
    public static final int WIDTH = 64;
    public static final int DEPTH = 56;
    public static final int HEIGHT = 8;
    public static final int CONTROLLER_X = 60;
    public static final int CONTROLLER_Z = -2;
    public static final int LEGACY_X = 31;
    public static final int CONTROLLER_Y = 6;

    private static final List<Cell> REQUIRED = build();

    private FoundationLayout() {}

    public record Cell(int x, int y, int z, char symbol) {
        public boolean port() { return "EIFOD".indexOf(symbol) >= 0; }
    }

    public static char symbolAt(int x, int y, int z) { return symbolAt(x, y, z, false); }
    public static char symbolAt(int x, int y, int z, boolean legacy) {
        if (z < 0 && !legacy) {
            if (x < 48 || x > 61) return ' ';
            if (y == CONTROLLER_Y - 1) return 'C';
            if (z != CONTROLLER_Z || y != CONTROLLER_Y) return ' ';
            return x == CONTROLLER_X ? 'S' : 'H';
        }
        if (x < 0 || x >= WIDTH || y < 0 || y >= HEIGHT || z < 0 || z >= DEPTH)
            throw new IllegalArgumentException("Outside launch foundation");
        if (legacy && z == 0 && y == CONTROLLER_Y) {
            if (x == LEGACY_X) return 'S';
            switch (x) {
                case 25: return 'I';
                case 27, 29: return 'F';
                case 33: return 'E';
                case 35: return 'O';
                case 37: return 'D';
                default: return 'H';
            }
        }
        // Keep the exhaust channel open through the deck; no tower-sized block pattern.
        boolean channel = x >= 20 && x < 44 && z >= 12 && z < 44;
        if (y == 0) return 'C';
        if (channel) return ' ';
        if (y == HEIGHT - 1 || x == 0 || x == WIDTH - 1 || z == 0 || z == DEPTH - 1)
            return 'C';
        boolean pier = (x % 8 == 0 || x == WIDTH - 2) && (z % 8 == 0 || z == DEPTH - 2);
        return pier ? 'C' : ' ';
    }

    /** Explicit RIGHT/UP/BACK axes in the GT pattern preserve this row ordering. */
    public static String[] aisle(int z, boolean legacy) {
        String[] rows = new String[HEIGHT];
        for (int y = 0; y < HEIGHT; y++) {
            StringBuilder row = new StringBuilder(WIDTH);
            for (int x = 0; x < WIDTH; x++) row.append(symbolAt(x, y, z, legacy));
            rows[y] = row.toString();
        }
        return rows;
    }

    public static List<Cell> requiredCells() { return REQUIRED; }

    private static List<Cell> build() {
        List<Cell> cells = new ArrayList<>();
        for (int z = CONTROLLER_Z; z < DEPTH; z++) for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) {
            char symbol = symbolAt(x, y, z);
            if (symbol != ' ') cells.add(new Cell(x, y, z, symbol));
        }
        return List.copyOf(cells);
    }
}
