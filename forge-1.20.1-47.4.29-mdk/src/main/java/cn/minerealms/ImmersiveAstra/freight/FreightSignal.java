package cn.minerealms.ImmersiveAstra.freight;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/** Red networks read endpoint measurements. Green networks carry evaluated dispatch permissions. */
final class FreightSignal {
    enum Metric { STOCK, NEED, IN_TRANSIT, READY, FUEL }
    enum Operation { AT_LEAST, BELOW, ADD, SUBTRACT, MULTIPLY }

    private static final WeakHashMap<net.minecraft.server.MinecraftServer, Set<FreightPortBlockEntity>> RELAYS = new WeakHashMap<>();
    private static final int MAX_WIRES = 1024;

    private FreightSignal() {}

    static void loaded(FreightPortBlockEntity tile) {
        if (tile.getLevel() instanceof ServerLevel level) {
            RELAYS.computeIfAbsent(level.getServer(), ignored -> new HashSet<>()).add(tile);
        }
    }

    static void unloaded(FreightPortBlockEntity tile) {
        if (tile.getLevel() instanceof ServerLevel level) {
            var entries = RELAYS.get(level.getServer());
            if (entries != null) entries.remove(tile);
        }
    }

    static void stopped(net.minecraft.server.MinecraftServer server) {
        RELAYS.remove(server);
    }

    static boolean permits(ServerLevel level, BlockPos target, UUID owner) {
        var emitters = new HashSet<FreightPortBlockEntity>();
        boolean complete = scan(level, target, FreightBlocks.GREEN_WIRE.get(), pos -> {
            if (level.getBlockEntity(pos) instanceof FreightPortBlockEntity tile
                    && owner.equals(tile.owner()) && (tile.role() == FreightBlocks.Role.PROCESSOR
                    || tile.role() == FreightBlocks.Role.RELAY && tile.relayReceiver)) emitters.add(tile);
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
        if (tile.role() == FreightBlocks.Role.RELAY && tile.relayReceiver) {
            if (tile.channel.isBlank()) return 0;
            var entries = RELAYS.get(level.getServer());
            if (entries == null) return 0;
            long signal = entries.stream().filter(other -> !other.isRemoved() && !other.relayReceiver
                    && tile.owner().equals(other.owner()) && tile.channel.equals(other.channel))
                    .mapToLong(FreightSignal::evaluate).sum();
            return clamp(signal);
        }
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

    private static boolean scan(ServerLevel level, BlockPos origin, Block wire, Consumer<BlockPos> endpoint) {
        var queue = new ArrayDeque<BlockPos>();
        var seen = new HashSet<BlockPos>();
        for (var side : Direction.values()) {
            var next = origin.relative(side);
            if (level.hasChunkAt(next) && level.getBlockState(next).is(wire) && seen.add(next)) queue.add(next);
        }
        while (!queue.isEmpty()) {
            var here = queue.remove();
            for (var side : Direction.values()) {
                var next = here.relative(side);
                if (next.equals(origin) || !level.hasChunkAt(next)) continue;
                if (level.getBlockState(next).is(wire)) {
                    if (seen.add(next)) {
                        if (seen.size() > MAX_WIRES) return false;
                        queue.add(next);
                    }
                } else endpoint.accept(next);
            }
        }
        return true;
    }
}
