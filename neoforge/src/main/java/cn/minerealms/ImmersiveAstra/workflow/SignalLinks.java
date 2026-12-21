package cn.minerealms.ImmersiveAstra.workflow;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.HolderLookup;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenterMachine;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Persistent wire segments. Wireless paths are derived from live anchors and never persisted. */
final class SignalLinks extends SavedData {
    static final int WIRE_RANGE = 24, WIRELESS_RANGE = 64, MAX_JACKS = 4;
    private final Map<UUID, Set<Wire>> wires = new HashMap<>();

    record Anchor(UUID id, BlockPos pos) {}
    record Terminal(UUID network, Anchor anchor) {
        Terminal(TelemetryAssets.Registered core, Anchor anchor) { this(core.id(), anchor); }
    }
    record Wire(Anchor start, Anchor end) {
        boolean uses(UUID node) { return start.id().equals(node) || end.id().equals(node); }
    }

    static SignalLinks get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(SignalLinks::new, (tag, registries) -> SignalLinks.load(tag)),
                "immersiveastra_signal_links");
    }

    static TelemetryCenterMachine machine(ServerLevel level, TelemetryAssets.Registered core) {
        if (core == null || !TelemetryAssets.centerType(core.type()) || !core.dimension().equals(level.dimension())
                || !level.hasChunkAt(core.pos()) || !core.type().equals(BuiltInRegistries.BLOCK.getKey(
                level.getBlockState(core.pos()).getBlock()))) return null;
        return MetaMachine.getMachine(level, core.pos()) instanceof TelemetryCenterMachine machine ? machine : null;
    }

    static Terminal terminal(ServerLevel level, BlockPos pos, UUID actor, SignalEndpoint endpoint) {
        if (!level.hasChunkAt(pos)) return null;
        if (endpoint == null || endpoint.center() == null) {
            var freight = FreightWiring.terminal(level, pos, actor);
            if (freight != null) return freight;
        }
        var ledger = TelemetryAssets.get(level.getServer());
        if (endpoint != null) {
            if (!actor.equals(endpoint.owner()) || endpoint.center() == null) return null;
            var core = ledger.registered(endpoint.center());
            return core != null && core.dimension().equals(level.dimension())
                    && endpoint.registered(level, core) ? new Terminal(core, new Anchor(endpoint.id(), pos.immutable())) : null;
        }
        var core = ledger.registered(level, pos);
        return core != null && actor.equals(core.owner()) && machine(level, core) != null
                ? new Terminal(core, new Anchor(core.id(), pos.immutable())) : null;
    }

    String connect(Terminal left, Terminal right) {
        if (!left.network().equals(right.network())) return "different_network";
        var a = left.anchor();
        var b = right.anchor();
        if (a.id().equals(b.id()) || a.pos().equals(b.pos())) return "same_terminal";
        if (a.pos().distSqr(b.pos()) > WIRE_RANGE * WIRE_RANGE) return "range";
        var wire = new Wire(a, b);
        var center = left.network();
        var links = wires.getOrDefault(center, Set.of());
        if (links.contains(wire) || links.contains(new Wire(b, a))) return "exists";
        if (links.stream().filter(edge -> edge.uses(a.id())).count() >= MAX_JACKS
                || links.stream().filter(edge -> edge.uses(b.id())).count() >= MAX_JACKS) return "full";
        wires.computeIfAbsent(center, ignored -> new LinkedHashSet<>()).add(wire);
        setDirty();
        return "connected";
    }

    boolean cut(UUID center, Anchor a, Anchor b) {
        var links = wires.get(center);
        if (links == null || !links.remove(new Wire(a, b)) && !links.remove(new Wire(b, a))) return false;
        if (links.isEmpty()) wires.remove(center);
        setDirty();
        return true;
    }

    Set<Wire> segments(UUID network) { return wires.getOrDefault(network, Set.of()); }

    boolean forget(UUID center, UUID node) {
        var links = wires.get(center);
        if (links == null || !links.removeIf(edge -> edge.uses(node))) return false;
        if (links.isEmpty()) wires.remove(center);
        setDirty();
        return true;
    }

    Set<UUID> reachable(ServerLevel level, TelemetryAssets.Registered core) {
        var machine = machine(level, core);
        if (machine == null || !machine.isFormed() || !machine.powered()) return Set.of();
        var vertices = new HashMap<UUID, BlockPos>();
        var repeaters = new HashSet<UUID>();
        var ports = WorkflowStore.get(level.getServer()).endpoints(core.id());
        for (var entry : ports.entrySet()) {
            var pos = BlockPos.of(entry.getValue().getLong("Pos"));
            if (!WorkflowStore.matchesAddress(entry.getValue(), level, pos) || !level.hasChunkAt(pos)) continue;
            var endpoint = SignalEndpoint.at(level, pos, entry.getKey());
            if (endpoint != null && core.id().equals(endpoint.center()) && core.owner().equals(endpoint.owner())) {
                vertices.put(entry.getKey(), pos);
                if (endpoint.radioRelay()) repeaters.add(entry.getKey());
            }
        }
        vertices.put(core.id(), core.pos());
        var adjacencies = new HashMap<UUID, Set<UUID>>();
        for (var wire : wires.getOrDefault(core.id(), Set.of())) {
            if (!wire.start().pos().equals(vertices.get(wire.start().id()))
                    || !wire.end().pos().equals(vertices.get(wire.end().id()))) continue;
            adjacencies.computeIfAbsent(wire.start().id(), ignored -> new HashSet<>()).add(wire.end().id());
            adjacencies.computeIfAbsent(wire.end().id(), ignored -> new HashSet<>()).add(wire.start().id());
        }

        boolean wireless = machine.workflowTier() >= GTValues.IV;
        Set<UUID> visited = new HashSet<>();
        var queue = new ArrayDeque<UUID>();
        visited.add(core.id());
        queue.add(core.id());
        while (!queue.isEmpty()) {
            var id = queue.removeFirst();
            for (var neighbor : adjacencies.getOrDefault(id, Set.of())) {
                if (visited.add(neighbor)) queue.add(neighbor);
            }
            if (wireless && (id.equals(core.id()) || repeaters.contains(id))) {
                var origin = vertices.get(id);
                for (var endpoint : vertices.entrySet()) {
                    if (origin.distSqr(endpoint.getValue()) <= WIRELESS_RANGE * WIRELESS_RANGE
                            && visited.add(endpoint.getKey())) queue.add(endpoint.getKey());
                }
            }
        }
        return visited;
    }

    CompoundTag snapshot(ServerLevel level, BlockPos origin) {
        var ledger = TelemetryAssets.get(level.getServer());
        var view = new CompoundTag();
        var list = new ListTag();
        view.putString("Dimension", level.dimension().location().toString());
        for (var entry : wires.entrySet()) {
            if (entry.getValue().stream().noneMatch(wire -> nearby(origin, wire))) continue;
            var core = ledger.registered(entry.getKey());
            if (core != null && !core.dimension().equals(level.dimension())) continue;
            for (var wire : entry.getValue()) {
                if (!nearby(origin, wire)) continue;
                if (core == null) {
                    if (!FreightWiring.present(level, entry.getKey(), wire.start())
                            || !FreightWiring.present(level, entry.getKey(), wire.end())) continue;
                } else if (!present(core, level, wire.start()) || !present(core, level, wire.end())) continue;
                var tag = new CompoundTag();
                tag.putLong("A", wire.start().pos().asLong());
                tag.putLong("B", wire.end().pos().asLong());
                writeFace(level, wire.start(), tag, "A");
                writeFace(level, wire.end(), tag, "B");
                list.add(tag);
                if (list.size() >= 256) break;
            }
            if (list.size() >= 256) break;
        }
        view.put("Wires", list);
        return view;
    }

    private static boolean nearby(BlockPos origin, Wire wire) {
        return wire.start().pos().closerThan(origin, 96) || wire.end().pos().closerThan(origin, 96);
    }

    private static void writeFace(ServerLevel level, Anchor anchor, CompoundTag tag, String key) {
        if (SignalEndpoint.at(level, anchor.pos(), anchor.id()) instanceof SignalPipeCover cover) {
            tag.putInt(key + "Side", cover.attachedSide.get3DDataValue() + 1);
            tag.putDouble(key + "Offset", cover.cableOffset());
        }
    }

    private static boolean present(TelemetryAssets.Registered core, ServerLevel level, Anchor anchor) {
        var terminal = terminal(level, anchor.pos(), core.owner(), SignalEndpoint.at(level, anchor.pos(), anchor.id()));
        return terminal != null && terminal.network().equals(core.id()) && terminal.anchor().equals(anchor);
    }

    private static SignalLinks load(CompoundTag data) {
        var result = new SignalLinks();
        for (var entry : data.getList("Wires", Tag.TAG_COMPOUND)) {
            var tag = (CompoundTag) entry;
            if (!tag.hasUUID("Core") || !tag.hasUUID("A") || !tag.hasUUID("B")) continue;
            var a = new Anchor(tag.getUUID("A"), BlockPos.of(tag.getLong("From")));
            var b = new Anchor(tag.getUUID("B"), BlockPos.of(tag.getLong("To")));
            if (!a.id().equals(b.id()) && a.pos().distSqr(b.pos()) <= WIRE_RANGE * WIRE_RANGE) {
                result.wires.computeIfAbsent(tag.getUUID("Core"), ignored -> new LinkedHashSet<>()).add(new Wire(a, b));
            }
        }
        return result;
    }

    @Override public CompoundTag save(CompoundTag data, HolderLookup.Provider registries) {
        var list = new ListTag();
        wires.forEach((core, links) -> links.forEach(wire -> {
            var tag = new CompoundTag();
            tag.putUUID("Core", core);
            tag.putUUID("A", wire.start().id());
            tag.putUUID("B", wire.end().id());
            tag.putLong("From", wire.start().pos().asLong());
            tag.putLong("To", wire.end().pos().asLong());
            list.add(tag);
        }));
        data.put("Wires", list);
        return data;
    }
}
