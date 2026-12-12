package cn.minerealms.ImmersiveAstra.elevator;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public enum ElevatorTerminalLayout {
    GROUND(33, 33, 9, true, false),
    ORBIT(25, 17, 11, false, false),
    HEAVY_GROUND(13, 11, 6, true, true),
    HEAVY_ORBIT(13, 11, 6, false, true);

    final int width;
    final int depth;
    final int height;
    final boolean ground;
    final boolean heavy;

    ElevatorTerminalLayout(int width, int depth, int height, boolean ground, boolean heavy) {
        this.width = width;
        this.depth = depth;
        this.height = height;
        this.ground = ground;
        this.heavy = heavy;
    }

    static BlockPos orbitalController(BlockPos stationCenter) {
        return orbitalController(stationCenter, false);
    }

    static BlockPos orbitalController(BlockPos stationCenter, boolean heavy) {
        return heavy ? stationCenter.offset(0, 26, -83)
                : stationCenter.offset(ORBIT.controllerX() - ORBIT.width / 2, 1, -ORBIT.depth / 2);
    }

    /** Fixed north-facing orbital terminal. Its model origin is the center of its bottom floor. */
    public static boolean isPoweredPanel(net.minecraft.server.level.ServerLevel level, BlockPos anchor, BlockPos panel) {
        var local = panel.subtract(anchor);
        int x = local.getX() + ORBIT.width / 2, y = local.getY(), z = local.getZ() + ORBIT.depth / 2;
        if (x < 0 || x >= ORBIT.width || y < 0 || y >= ORBIT.height || z < 0 || z >= ORBIT.depth) return false;
        char cell = ORBIT.symbol(x, y, z);
        if (cell != 'C' && cell != 'P') return false;
        var controller = orbitalController(anchor);
        return level.hasChunkAt(controller)
                && com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level, controller) instanceof ElevatorTerminalMachine machine
                && machine.relayActive();
    }

    public static BlockPos heavyGroundDatum(BlockPos controller) {
        return controller.offset(0, -1, 95);
    }

    BlockPos groundDatum(BlockPos controller, Direction facing) {
        return heavy ? heavyGroundDatum(controller)
                : controller.below().relative(facing.getClockWise(), width / 2 - controllerX())
                        .relative(facing.getOpposite(), depth / 2);
    }

    int controllerX() {
        return heavy ? 6 : ground ? 13 : 10;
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
        if (heavy) return heavySymbol(x, y, z);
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

    private char heavySymbol(int x, int y, int z) {
        boolean corner = (x == 0 || x == width - 1) && (z == 0 || z == depth - 1);
        if (y == 0 || y == height - 1) return 'C';
        if (corner) return 'R';
        if (z == 0 && Math.abs(x - controllerX()) <= 2 && y <= 3) return ' ';
        if (z == depth - 1 || x == 0 || x == width - 1 || z == 0) {
            return isPortHeight(y) ? 'P' : 'C';
        }
        return ' ';
    }

    private static boolean isPortHeight(int y) {
        return y == 2 || y == 3;
    }
}
