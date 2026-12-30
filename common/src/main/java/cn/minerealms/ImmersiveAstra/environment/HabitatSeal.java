package cn.minerealms.ImmersiveAstra.environment;

import cn.minerealms.ImmersiveAstra.station.airlock.PressureSeal;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;

final class HabitatSeal {
    private HabitatSeal() {}

    record Result(LongSet volume, BlockPos breach, boolean pending, Long2ObjectOpenHashMap<BlockState> states) {
        boolean sealed() { return breach == null && !volume.isEmpty(); }

        boolean unchanged(ServerLevel level) {
            if (pending) return false;
            for (var entry : states.long2ObjectEntrySet()) {
                var pos = BlockPos.of(entry.getLongKey());
                if (!level.hasChunkAt(pos) || level.getBlockState(pos) != entry.getValue()) return false;
            }
            return true;
        }
    }

    static Result find(ServerLevel level, BlockPos first, Direction inward) {
        var volume = new LongOpenHashSet();
        var states = new Long2ObjectOpenHashMap<BlockState>();
        var queue = new ArrayDeque<BlockPos>();
        if (!level.hasChunkAt(first)) return new Result(volume, first, true, states);
        if (inward != null && PressureSeal.seals(level, first, inward)) return new Result(volume, first, false, states);
        volume.add(first.asLong());
        states.put(first.asLong(), level.getBlockState(first));
        queue.add(first);
        while (!queue.isEmpty()) {
            var cell = queue.removeFirst();
            for (Direction direction : Direction.values()) {
                var next = cell.relative(direction);
                if (volume.contains(next.asLong())) continue;
                if (!level.isInWorldBounds(next)) return new Result(volume, next, false, states);
                if (!level.hasChunkAt(next)) return new Result(volume, next, true, states);
                states.put(next.asLong(), level.getBlockState(next));
                if (PressureSeal.seals(level, next, direction.getOpposite())) continue;
                if (volume.size() >= 1024) return new Result(volume, next, false, states);
                volume.add(next.asLong());
                queue.addLast(next);
            }
        }
        return new Result(volume, null, false, states);
    }

    static BlockPos outOfRange(HabitatController machine, LongSet volume) {
        var origin = machine.getBlockPos();
        var kind = machine.kind();
        for (var cells = volume.iterator(); cells.hasNext();) {
            var cell = BlockPos.of(cells.nextLong());
            if (Math.abs(cell.getX() - origin.getX()) > kind.radius
                    || Math.abs(cell.getY() - origin.getY()) > kind.height
                    || Math.abs(cell.getZ() - origin.getZ()) > kind.radius) return cell;
        }
        return null;
    }
}
