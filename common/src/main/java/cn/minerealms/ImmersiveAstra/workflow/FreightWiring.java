package cn.minerealms.ImmersiveAstra.workflow;

import cn.minerealms.ImmersiveAstra.freight.FreightSocket;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** Freight uses the same coil, wire journal and snapshots as telemetry. Only ceramic posts forward a signal. */
public final class FreightWiring {
    private FreightWiring() {}

    private static UUID network(ServerLevel level, UUID owner) {
        // Freight can be installed before a telemetry center exists. Never join two owners or dimensions.
        String key = "immersiveastra:freight/" + level.dimension().location() + "/" + owner;
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }

    private static FreightSocket socket(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return null;
        if (level.getBlockEntity(pos) instanceof WorkflowSignalPort.Port post) {
            return !post.isRemoved() && post.owner() != null && post.center() == null
                    && post.getBlockState().is(WorkflowSignalPort.RELAY.get())
                    ? new FreightSocket(post.owner(), post.id()) : null;
        }
        return FreightSocket.at(level, pos);
    }

    static SignalLinks.Terminal terminal(ServerLevel level, BlockPos pos, UUID actor) {
        var socket = socket(level, pos);
        return socket != null && actor.equals(socket.owner())
                ? new SignalLinks.Terminal(network(level, actor), new SignalLinks.Anchor(socket.id(), pos.immutable()))
                : null;
    }

    static boolean present(ServerLevel level, UUID network, SignalLinks.Anchor anchor) {
        var socket = socket(level, anchor.pos());
        return socket != null && anchor.id().equals(socket.id()) && network.equals(network(level, socket.owner()));
    }

    public static boolean forget(ServerLevel level, UUID owner, UUID id) {
        return owner != null && SignalLinks.get(level.getServer()).forget(network(level, owner), id);
    }

    static boolean connected(ServerLevel level, UUID owner, UUID id) {
        if (owner == null) return false;
        UUID key = network(level, owner);
        for (var wire : SignalLinks.get(level.getServer()).segments(key)) {
            if (wire.uses(id) && present(level, key, wire.start()) && present(level, key, wire.end())) return true;
        }
        return false;
    }

    /** Coil order distinguishes a bus being measured from one being gated. Never cross a processor. */
    public static boolean trace(ServerLevel level, BlockPos origin, UUID owner, boolean upstream,
                                Consumer<BlockPos> endpoint, Consumer<BlockPos> post) {
        var start = terminal(level, origin, owner);
        if (start == null) return false;
        var edges = SignalLinks.get(level.getServer()).segments(start.network());
        if (edges.isEmpty()) return false;
        var next = new HashMap<SignalLinks.Anchor, List<SignalLinks.Anchor>>();
        for (var edge : edges) {
            var from = upstream ? edge.end() : edge.start();
            var to = upstream ? edge.start() : edge.end();
            next.computeIfAbsent(from, ignored -> new ArrayList<>()).add(to);
        }
        var seen = new HashSet<SignalLinks.Anchor>();
        var queue = new ArrayDeque<SignalLinks.Anchor>();
        seen.add(start.anchor());
        queue.add(start.anchor());
        while (!queue.isEmpty()) {
            for (var anchor : next.getOrDefault(queue.remove(), List.of())) {
                if (!seen.add(anchor)) continue;
                if (seen.size() > 1024 || !present(level, start.network(), anchor)) return false;
                if (level.getBlockState(anchor.pos()).is(WorkflowSignalPort.RELAY.get())) {
                    post.accept(anchor.pos());
                    queue.add(anchor);
                } else {
                    endpoint.accept(anchor.pos());
                }
            }
        }
        return true;
    }
}
