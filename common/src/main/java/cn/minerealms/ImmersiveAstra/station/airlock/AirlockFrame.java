package cn.minerealms.ImmersiveAstra.station.airlock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;

import java.util.function.Predicate;

/** Aperture dimensions exclude the one-block perimeter. The origin is its lower left corner. */
record AirlockFrame(BlockPos origin, Direction outward, int width, int height) {
    static final int MIN_WIDTH = 1;
    static final int MIN_HEIGHT = 2;
    static final int MAX_APERTURE = 10;
    static final int MIN_DEPTH = 3;
    static final int MAX_DEPTH = 8;

    AirlockFrame {
        if (outward.getAxis().isVertical() || !validSize(width, height)) {
            throw new IllegalArgumentException("Invalid airlock aperture");
        }
        origin = origin.immutable();
    }

    static boolean validSize(int width, int height) {
        return width >= MIN_WIDTH && width <= MAX_APERTURE && height >= MIN_HEIGHT && height <= MAX_APERTURE;
    }

    static AirlockFrame find(Level level, BlockPos origin, Direction outward) {
        var across = outward.getClockWise();
        int width = edgeLength(level, origin, across);
        int height = edgeLength(level, origin, Direction.UP);
        if (!validSize(width, height)) return null;
        var candidate = new AirlockFrame(origin, outward, width, height);
        return candidate.complete(level) ? candidate : null;
    }

    private static int edgeLength(Level level, BlockPos origin, Direction axis) {
        // The twelfth frame block is the corner on a ten-block aperture.
        for (int distance = 1; distance <= MAX_APERTURE + 2; distance++) {
            if (!isFrame(level, origin.relative(axis, distance), AirlockBlocks.FRAME.get())) {
                return distance - 2;
            }
        }
        return -1;
    }

    private static boolean isFrame(Level level, BlockPos pos, Block expected) {
        return level.isInWorldBounds(pos) && level.hasChunkAt(pos) && level.getBlockState(pos).is(expected);
    }

    boolean complete(Level level) {
        if (!isFrame(level, origin, AirlockBlocks.CONTROLLER.get())
                || level.getBlockState(origin).getValue(AirlockBlocks.FACING) != outward) return false;
        for (int u = 0; u <= width + 1; u++) {
            if (u != 0 && !isFrame(level, cell(u, 0, 0), AirlockBlocks.FRAME.get())) return false;
            if (!isFrame(level, cell(u, height + 1, 0), AirlockBlocks.FRAME.get())) return false;
        }
        for (int v = 1; v <= height; v++) {
            if (!isFrame(level, cell(0, v, 0), AirlockBlocks.FRAME.get())
                    || !isFrame(level, cell(width + 1, v, 0), AirlockBlocks.FRAME.get())) return false;
        }
        return true;
    }

    BlockPos cell(int u, int v, int depth) {
        return origin.relative(outward.getClockWise(), u).above(v).relative(outward, depth);
    }

    AirlockFrame outer(int depth) {
        return new AirlockFrame(origin.relative(outward, depth), outward, width, height);
    }

    boolean containsGateBlock(BlockPos pos, boolean perimeter) {
        int dx = pos.getX() - origin.getX();
        int dz = pos.getZ() - origin.getZ();
        if (dx * outward.getStepX() + dz * outward.getStepZ() != 0) return false;
        Direction across = outward.getClockWise();
        int u = dx * across.getStepX() + dz * across.getStepZ();
        int v = pos.getY() - origin.getY();
        if (u < 0 || u > width + 1 || v < 0 || v > height + 1) return false;
        return perimeter == (u == 0 || u == width + 1 || v == 0 || v == height + 1);
    }

    boolean allPanels(Predicate<BlockPos> test) {
        for (int u = 1; u <= width; u++) {
            for (int v = 1; v <= height; v++) {
                if (!test.test(cell(u, v, 0))) return false;
            }
        }
        return true;
    }

    AABB volume(int start, int end) {
        return new AABB(cell(1, 1, start)).minmax(new AABB(cell(width, height, end)));
    }
}
