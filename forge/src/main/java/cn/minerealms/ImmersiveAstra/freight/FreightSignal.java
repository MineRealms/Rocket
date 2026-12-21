package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.workflow.FreightWiring;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import java.util.HashSet;
import java.util.UUID;

/** Read upstream measurements and gate deliveries through explicit coil connections. */
final class FreightSignal {
    enum Metric { STOCK, NEED, IN_TRANSIT, READY, FUEL, DRIVE, DRIVE_CHARGE }
    enum Operation { AT_LEAST, BELOW, ADD, SUBTRACT, MULTIPLY }

    private static final int RELAY_TTL = 45;
    private record Channel(UUID owner, String name) {}
    private record Signal(boolean connected, int value) {
        private static final Signal LOST = new Signal(false, 0);
    }
    private static final Map<MinecraftServer, Map<Channel, Map<FreightAddress, Long>>> TRANSMITTERS = new WeakHashMap<>();

    private FreightSignal() {}

    static boolean gate(ServerLevel level, BlockPos target, UUID owner) {
        if (permits(level, target, owner)) return true;
        for (var direction : Direction.values()) {
            var neighbor = target.relative(direction);
            if (!level.hasChunkAt(neighbor)) continue;
            // Independent redstone inputs remain supported. A neighboring processor needs a real wire.
            if (!(level.getBlockEntity(neighbor) instanceof FreightPortBlockEntity)
                    && level.hasSignal(neighbor, direction)) return true;
        }
        return false;
    }

    static boolean permits(ServerLevel level, BlockPos target, UUID owner) {
        var emitters = new HashSet<FreightPortBlockEntity>();
        boolean complete = FreightWiring.trace(level, target, owner, true, pos -> {
            if (level.getBlockEntity(pos) instanceof FreightPortBlockEntity tile && owner.equals(tile.owner())
                    && (tile.role() == FreightBlocks.Role.PROCESSOR
                        || tile.role() == FreightBlocks.Role.RELAY && tile.relayReceiver)) emitters.add(tile);
        }, post -> {});
        return complete && emitters.stream().anyMatch(tile -> output(tile) > 0);
    }

    static int input(FreightPortBlockEntity tile) {
        return inputSignal(tile).value;
    }

    static boolean connected(FreightPortBlockEntity tile) {
        return inputSignal(tile).connected;
    }

    private static Signal inputSignal(FreightPortBlockEntity tile) {
        if (!(tile.getLevel() instanceof ServerLevel level) || tile.owner() == null || tile.isRemoved()) return Signal.LOST;
        if (tile.role() == FreightBlocks.Role.RELAY && tile.relayReceiver) return remote(tile, level);
        return readWire(tile, level);
    }

    private static Signal readWire(FreightPortBlockEntity tile, ServerLevel level) {
        var ledger = FreightData.get(level.getServer());
        var endpoints = new HashSet<FreightPort>();
        boolean complete = FreightWiring.trace(level, tile.getBlockPos(), tile.owner(), true, pos -> {
            var port = ledger.port(new FreightAddress(level, pos));
            if (port != null && port.present && tile.owner().equals(port.owner)) endpoints.add(port);
        }, post -> {});
        if (!complete || endpoints.isEmpty()) return Signal.LOST;
        long value = 0;
        for (var port : endpoints) {
            Integer read = ledger.signalIfOnline(level.getServer(), port, tile.metric);
            if (read == null) return Signal.LOST;
            value += read;
        }
        return new Signal(true, clamp(value));
    }

    static int output(FreightPortBlockEntity tile) {
        if (tile.role() != FreightBlocks.Role.PROCESSOR && (tile.role() != FreightBlocks.Role.RELAY || !tile.relayReceiver)) return 0;
        return evaluate(tile);
    }

    static void heartbeat(FreightPortBlockEntity tile, ServerLevel level) {
        if (tile.role() != FreightBlocks.Role.RELAY || tile.relayReceiver || tile.owner() == null
                || tile.isRemoved() || !validChannel(tile.channel)) return;
        var server = level.getServer();
        long now = server.overworld().getGameTime();
        var channels = TRANSMITTERS.computeIfAbsent(server, ignored -> new HashMap<>());
        // Addresses are the only cached values. Live readings never depend on a cached redstone value.
        channels.values().forEach(channel -> channel.values().removeIf(tick -> now - tick > RELAY_TTL));
        channels.values().removeIf(Map::isEmpty);
        var key = new Channel(tile.owner(), tile.channel);
        channels.computeIfAbsent(key, ignored -> new HashMap<>()).put(tile.address(), now);
    }

    private static boolean validChannel(String channel) {
        return !channel.isEmpty() && channel.length() <= 32 && channel.matches("[a-z0-9_/-]+");
    }

    private static Signal remote(FreightPortBlockEntity receiver, ServerLevel level) {
        if (!validChannel(receiver.channel)) return Signal.LOST;
        var server = level.getServer();
        var channels = TRANSMITTERS.get(server);
        if (channels == null) return Signal.LOST;
        var sources = channels.get(new Channel(receiver.owner(), receiver.channel));
        if (sources == null) return Signal.LOST;
        long now = server.overworld().getGameTime();
        FreightPortBlockEntity sender = null;
        for (var candidate : sources.entrySet()) {
            var address = candidate.getKey();
            if (now - candidate.getValue() > RELAY_TTL || address.dimension().equals(level.dimension())) continue;
            var world = address.level(server);
            if (world == null || !world.hasChunkAt(address.pos())
                    || !(world.getBlockEntity(address.pos()) instanceof FreightPortBlockEntity found)
                    || found.isRemoved() || found.role() != FreightBlocks.Role.RELAY || found.relayReceiver
                    || !receiver.owner().equals(found.owner()) || !receiver.channel.equals(found.channel)) continue;
            // An ambiguous channel never chooses whichever sender ticked last.
            if (sender != null) return Signal.LOST;
            sender = found;
        }
        return sender == null ? Signal.LOST : readWire(sender, (ServerLevel) sender.getLevel());
    }

    private static int evaluate(FreightPortBlockEntity tile) {
        Signal input = inputSignal(tile);
        if (!input.connected) return 0;
        int value = input.value;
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
}
