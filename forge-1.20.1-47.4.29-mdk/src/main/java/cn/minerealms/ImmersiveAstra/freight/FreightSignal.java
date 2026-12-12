package cn.minerealms.ImmersiveAstra.freight;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** Red networks read endpoint measurements. Green networks carry evaluated dispatch permissions. */
final class FreightSignal {
    enum Metric { STOCK, NEED, IN_TRANSIT, READY, FUEL }
    enum Operation { AT_LEAST, BELOW, ADD, SUBTRACT, MULTIPLY }

    private static final int MAX_WIRES = 1024;

    private FreightSignal() {}

    static boolean permits(ServerLevel level, BlockPos target, UUID owner) {
        var emitters = new HashSet<FreightPortBlockEntity>();
        boolean complete = scan(level, target, FreightBlocks.GREEN_WIRE.get(), pos -> {
            if (level.getBlockEntity(pos) instanceof FreightPortBlockEntity tile
                    && owner.equals(tile.owner()) && tile.role() == FreightBlocks.Role.PROCESSOR) emitters.add(tile);
        });
        return complete && emitters.stream().anyMatch(tile -> output(tile) > 0);
    }

    static int input(FreightPortBlockEntity tile) {
        if (!(tile.getLevel() instanceof ServerLevel level) || tile.owner() == null || tile.isRemoved()) return 0;
        var ledger = FreightData.get(level.getServer());
        var endpoints = new HashSet<FreightPort>();
        boolean complete = scan(level, tile.getBlockPos(), FreightBlocks.RED_WIRE.get(), pos -> {
            var port = ledger.port(new FreightAddress(level, pos));
            if (port != null && port.present && tile.owner().equals(port.owner)) endpoints.add(port);
        });
        if (!complete) return 0;
        return (int) Math.min(Integer.MAX_VALUE, endpoints.stream().mapToLong(port -> ledger.signal(level.getServer(), port, tile.metric)).sum());
    }

    static int output(FreightPortBlockEntity tile) {
        if (!(tile.getLevel() instanceof ServerLevel level) || tile.owner() == null || tile.isRemoved()) return 0;
        if (tile.role() != FreightBlocks.Role.PROCESSOR) return 0;
        return evaluate(tile);
    }

    private static int evaluate(FreightPortBlockEntity tile) {
        int value = input(tile);
        return switch (tile.operation) {
            case AT_LEAST -> value >= tile.threshold ? 1 : 0;
            case BELOW -> value < tile.threshold ? 1 : 0;
            case ADD -> clamp((long) value + tile.operand);
            case SUBTRACT -> clamp((long) value - tile.operand);
            case MULTIPLY -> clamp((long) value * tile.operand);
        };
    }

    private static int clamp(long value) {
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, value));
    }

    static void inspect(ServerLevel level, BlockPos origin, Block wire, Set<BlockPos> visited,
                        Consumer<BlockPos> endpoint) {
        scan(level, origin, wire, endpoint, visited);
    }

    private static boolean scan(ServerLevel level, BlockPos origin, Block wire, Consumer<BlockPos> endpoint) {
        return scan(level, origin, wire, endpoint, new HashSet<>());
    }

    private static boolean scan(ServerLevel level, BlockPos origin, Block wire, Consumer<BlockPos> endpoint,
                                Set<BlockPos> seen) {
        var queue = new ArrayDeque<BlockPos>();
        for (var side : Direction.values()) {
            var next = origin.relative(side);
            if (level.hasChunkAt(next) && level.getBlockState(next).is(wire) && !seen.contains(next)) {
                if (seen.size() >= MAX_WIRES) return false;
                seen.add(next);
                queue.add(next);
            }
        }
        while (!queue.isEmpty()) {
            var here = queue.remove();
            for (var side : Direction.values()) {
                var next = here.relative(side);
                if (next.equals(origin) || !level.hasChunkAt(next)) continue;
                if (level.getBlockState(next).is(wire)) {
                    if (!seen.contains(next)) {
                        if (seen.size() >= MAX_WIRES) return false;
                        seen.add(next);
                        queue.add(next);
                    }
                } else endpoint.accept(next);
            }
        }
        return true;
    }
}
