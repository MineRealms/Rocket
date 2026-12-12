package cn.minerealms.ImmersiveAstra.environment;

import cn.minerealms.ImmersiveAstra.station.airlock.PressureSeal;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayDeque;

final class HabitatSeal {
    private HabitatSeal() {}

    record Result(LongSet volume, BlockPos breach) {
        boolean sealed() { return breach == null && !volume.isEmpty(); }
    }

    static Result find(ServerLevel level, BlockPos regulator, Direction interior, int radius, int height) {
        var volume = new LongOpenHashSet();
        var queue = new ArrayDeque<BlockPos>();
        BlockPos first = regulator.relative(interior);
        if (!level.hasChunkAt(first) || PressureSeal.seals(level, first, interior.getOpposite())) {
            return new Result(LongSet.of(), first);
        }
        volume.add(first.asLong());
        queue.add(first);
        while (!queue.isEmpty()) {
            var cell = queue.removeFirst();
            for (Direction direction : Direction.values()) {
                var next = cell.relative(direction);
                if (volume.contains(next.asLong())) continue;
                if (PressureSeal.seals(level, next, direction.getOpposite())) continue;
                if (!level.hasChunkAt(next) || !level.isInWorldBounds(next)
                        || Math.abs(next.getX() - regulator.getX()) > radius
                        || Math.abs(next.getY() - regulator.getY()) > height
                        || Math.abs(next.getZ() - regulator.getZ()) > radius || volume.size() >= 1024) {
                    return new Result(LongSet.of(), next);
                }
                volume.add(next.asLong());
                queue.addLast(next);
            }
        }
        return new Result(volume, null);
    }
}
