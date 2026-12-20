package cn.minerealms.ImmersiveAstra.station.airlock;

import cn.minerealms.ImmersiveAstra.station.StationBlocks;
import cn.minerealms.ImmersiveAstra.station.StationBulkhead;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;

/** Evaluates the real block face which forms a pressure boundary. */
public final class PressureSeal {
    private PressureSeal() {}

    public static boolean seals(Level level, BlockPos pos, Direction inwards) {
        return seals(level, pos, inwards, true);
    }

    private static boolean seals(Level level, BlockPos pos, Direction inwards, boolean followAirlock) {
        if (!level.isInWorldBounds(pos) || !level.hasChunkAt(pos)) return false;
        var state = level.getBlockState(pos);
        if (state.is(StationBlocks.BULKHEAD.get())) return StationBulkhead.seals(state, inwards.getAxis());
        if (state.is(AirlockBlocks.PANEL.get())) {
            return state.getValue(AirlockBlocks.FACING).getAxis() == inwards.getAxis()
                    && (!state.getValue(AirlockBlocks.OPEN)
                    || followAirlock && AirlockController.containedByOuterGate(level, pos, inwards));
        }
        if (state.getBlock() instanceof DoorBlock) {
            if (state.getValue(DoorBlock.OPEN) || state.getValue(DoorBlock.FACING).getAxis() != inwards.getAxis()) return false;
            var half = state.getValue(DoorBlock.HALF);
            var otherPos = half == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER ? pos.above() : pos.below();
            if (!level.isInWorldBounds(otherPos) || !level.hasChunkAt(otherPos)) return false;
            var other = level.getBlockState(otherPos);
            return other.is(state.getBlock()) && !other.getValue(DoorBlock.OPEN)
                    && other.getValue(DoorBlock.HALF) != half
                    && other.getValue(DoorBlock.FACING) == state.getValue(DoorBlock.FACING);
        }
        return Block.isFaceFull(state.getCollisionShape(level, pos), inwards);
    }

    static BlockPos chamberLeak(Level level, AirlockFrame frame, int depth) {
        Direction across = frame.outward().getClockWise();
        for (int d = 1; d < depth; d++) {
            for (int u = 1; u <= frame.width(); u++) {
                var floor = frame.cell(u, 0, d);
                if (!seals(level, floor, Direction.UP, false)) return floor;
                var roof = frame.cell(u, frame.height() + 1, d);
                if (!seals(level, roof, Direction.DOWN, false)) return roof;
            }
            for (int v = 1; v <= frame.height(); v++) {
                var left = frame.cell(0, v, d);
                if (!seals(level, left, across, false)) return left;
                var right = frame.cell(frame.width() + 1, v, d);
                if (!seals(level, right, across.getOpposite(), false)) return right;
            }
        }
        return null;
    }
}
