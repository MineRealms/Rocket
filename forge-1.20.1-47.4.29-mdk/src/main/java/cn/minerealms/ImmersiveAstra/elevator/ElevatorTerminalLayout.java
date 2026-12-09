package cn.minerealms.ImmersiveAstra.elevator;

import net.minecraft.core.BlockPos;

enum ElevatorTerminalLayout {
    GROUND(33, 33, 9),
    ORBIT(25, 17, 11);

    final int width;
    final int depth;
    final int height;

    ElevatorTerminalLayout(int width, int depth, int height) {
        this.width = width;
        this.depth = depth;
        this.height = height;
    }

    static BlockPos orbitalController(BlockPos stationCenter) {
        return stationCenter.offset(ORBIT.controllerX() - ORBIT.width / 2, 1, -ORBIT.depth / 2);
    }

    int controllerX() {
        return this == ORBIT ? 10 : 13;
    }

    String[] slice(int z) {
        String[] rows = new String[height];
        for (int y = 0; y < height; y++) {
            StringBuilder row = new StringBuilder(width);
            for (int x = 0; x < width; x++) row.append(symbol(x, y, z));
            rows[y] = row.toString();
        }
        return rows;
    }

    private char symbol(int x, int y, int z) {
        if (y == 1 && z == 0 && x == controllerX()) return 'S';
        if (y == 0 || this == ORBIT && y == 6) return 'C';
        if (y > 5) return ' ';
        boolean side = x == 0 || x == width - 1;
        boolean end = z == 0 || z == depth - 1;
        boolean exterior = side || end;
        if (exterior) {
            int coordinate = side ? z : x;
            int doorway = side ? depth / 2 : width / 2;
            int radius = this == GROUND && z == 0 && end ? 2 : 1;
            if (y <= 3 && Math.abs(coordinate - doorway) <= radius) return ' ';
            boolean groundServiceBand = this == GROUND
                    && (coordinate < 2 || coordinate > 30 || coordinate >= 12 && coordinate <= 20);
            return !(end && side) && !groundServiceBand && isPortHeight(y) ? 'P' : 'C';
        }
        if (this != ORBIT) return ' ';

        boolean corridorWall = z == 6 || z == 10;
        boolean roomWall = (x == 8 || x == 16) && (z < 6 || z > 10);
        if (!corridorWall && !roomWall) return ' ';
        if (corridorWall && y <= 3 && ((x >= 3 && x < 6) || (x >= 11 && x < 14)
                || (x >= 19 && x < 22))) return ' ';
        boolean portBand = corridorWall ? x != 8 && x != 16 : z >= 2 && z <= 4 || z >= 12 && z <= 14;
        return portBand && isPortHeight(y) ? 'P' : 'C';
    }

    private static boolean isPortHeight(int y) {
        return y == 2 || y == 3;
    }
}
