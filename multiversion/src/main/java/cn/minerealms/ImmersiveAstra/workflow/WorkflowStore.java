package cn.minerealms.ImmersiveAstra.workflow;

import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class WorkflowStore extends SavedData {
    static final int MAX_SLOTS = 12, MAX_RUNS = 6, MAX_QUEUE = 64;
    final Map<UUID, Slot> slots = new LinkedHashMap<>();
    private final Map<UUID, Map<UUID, CompoundTag>> endpoints = new LinkedHashMap<>();

    boolean bind(UUID center, UUID id, net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos) {
        var locations = endpoints.computeIfAbsent(center, ignored -> new LinkedHashMap<>());
        var existing = locations.get(id);
        if (existing != null && (existing.getLong("Pos") != pos.asLong()
                || !existing.getString("Dimension").equals(level.dimension().location().toString()))) return false;
        boolean hasLiveBinding = existing != null && !existing.getBoolean("Missing");
        if (!hasLiveBinding && locations.values().stream().filter(endpoint -> !endpoint.getBoolean("Missing")).count() >= 32)
            return false;
        locations.entrySet().removeIf(entry -> entry.getValue().getBoolean("Missing")
                && entry.getValue().getString("Dimension").equals(level.dimension().location().toString())
                && entry.getValue().getLong("Pos") == pos.asLong());
        var endpoint = new CompoundTag();
        endpoint.putString("Dimension", level.dimension().location().toString());
        endpoint.putLong("Pos", pos.asLong());
        endpoint.putString("Block", BuiltInRegistries.BLOCK
                .getKey(level.getBlockState(pos).getBlock()).toString());
        endpoint.putBoolean("Signal", SignalEndpoint.at(level, pos, id) != null);
        if (!endpoint.equals(locations.put(id, endpoint))) setDirty();
        return true;
    }

    void unbind(UUID center, UUID id) {
        var locations = endpoints.get(center);
        if (locations == null || locations.remove(id) == null) return;
        if (locations.isEmpty()) endpoints.remove(center);
        setDirty();
    }

    Map<UUID, CompoundTag> endpoints(UUID center) {
        return endpoints.getOrDefault(center, Map.of());
    }

    static boolean matchesAddress(CompoundTag endpoint, net.minecraft.server.level.ServerLevel level,
                                  net.minecraft.core.BlockPos pos) {
        return endpoint != null && !endpoint.getBoolean("Missing") && endpoint.getLong("Pos") == pos.asLong()
                && endpoint.getString("Dimension").equals(level.dimension().location().toString());
    }

    void keepEndpoints(MinecraftServer server, UUID center) {
        var locations = endpoints.get(center);
        if (locations == null) return;
        var core = cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets.get(server).registered(center);
        if (core == null) return;
        for (var entry : List.copyOf(locations.entrySet())) {
            var endpoint = entry.getValue();
            if (endpoint.getBoolean("Missing")) continue;
            var dimension = net.minecraft.resources.ResourceLocation.tryParse(endpoint.getString("Dimension"));
            if (dimension == null) continue;
            var level = server.getLevel(net.minecraft.resources.ResourceKey.create(
                    Registries.DIMENSION, dimension));
            if (level == null) continue;
            var pos = net.minecraft.core.BlockPos.of(endpoint.getLong("Pos"));
            if (level.hasChunkAt(pos) && !stillBound(level, pos, endpoint.getString("Block"), center, entry.getKey())) {
                endpoint.putBoolean("Missing", true);
                SignalLinks.get(server).forget(center, entry.getKey());
                var missing = locations.entrySet().stream().filter(value -> value.getValue().getBoolean("Missing")).toList();
                if (missing.size() > 16) locations.remove(missing.get(0).getKey());
                setDirty();
            } else if (core.dimension().equals(level.dimension()) || !endpoint.getBoolean("Signal")
                    && !endpoint.getString("Block").startsWith("immersiveastra:workflow_signal_port")) {
                WorkflowNetwork.keep(level, pos, center);
            }
        }
    }

    static boolean stillBound(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos,
                                      String block, UUID center, UUID id) {
        if (!block.equals(String.valueOf(BuiltInRegistries.BLOCK
                .getKey(level.getBlockState(pos).getBlock())))) return false;
        var endpoint = SignalEndpoint.at(level, pos, id);
        if (endpoint != null) return center.equals(endpoint.center());
        return com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level, pos) instanceof WorkflowExtension extension
                && extension.boundTo(center);
    }

    static WorkflowStore get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(WorkflowStore::new, (tag, registries) -> WorkflowStore.load(tag)),
                "immersiveastra_workflows");
    }

    List<Slot> slots(UUID center) {
        return slots.values().stream().filter(slot -> center.equals(slot.center)).toList();
    }

    Slot slot(UUID center, UUID id) {
        if (id == null) return slots(center).stream().findFirst().orElse(null);
        var slot = slots.get(id);
        return slot != null && slot.center.equals(center) ? slot : null;
    }

    Slot create(UUID center, UUID owner) {
        if (slots(center).size() >= MAX_SLOTS) return null;
        var slot = new Slot(UUID.randomUUID(), center, owner);
        slots.put(slot.id, slot);
        setDirty();
        return slot;
    }

    static final class Slot {
        final UUID id, center, owner;
        long revision;
        boolean enabled;
        WorkflowGraph draft = WorkflowGraph.blank();
        WorkflowGraph published;
        final CompoundTag observations = new CompoundTag();
        final CompoundTag variables = new CompoundTag();
        final List<Run> runs = new ArrayList<>();
        final ArrayDeque<String> log = new ArrayDeque<>();

        Slot(UUID id, UUID center, UUID owner) {
            this.id = id;
            this.center = center;
            this.owner = owner;
        }

        void log(String note) {
            if (log.size() >= 18) log.removeFirst();
            log.addLast(note.length() <= 128 ? note : note.substring(0, 128));
        }

        void publish() {
            published = draft;
            enabled = true;
            for (String key : List.copyOf(observations.getAllKeys())) observations.remove(key);
        }

        CompoundTag save() {
            var data = new CompoundTag();
            data.putUUID("Id", id);
            data.putUUID("Center", center);
            data.putUUID("Owner", owner);
            data.putLong("Revision", revision);
            data.putBoolean("Enabled", enabled);
            data.putString("Draft", draft.write());
            if (published != null) data.putString("Published", published.write());
            data.put("Observations", observations.copy());
            data.put("Variables", variables.copy());
            var active = new ListTag();
            for (var run : runs) active.add(run.save());
            data.put("Runs", active);
            var history = new ListTag();
            for (String line : log) history.add(StringTag.valueOf(line));
            data.put("Log", history);
            return data;
        }

        static Slot load(CompoundTag data) {
            var slot = new Slot(data.getUUID("Id"), data.getUUID("Center"), data.getUUID("Owner"));
            slot.revision = data.getLong("Revision");
            slot.enabled = data.getBoolean("Enabled");
            slot.draft = WorkflowGraph.read(data.getString("Draft"));
            if (data.contains("Published", Tag.TAG_STRING)) slot.published = WorkflowGraph.read(data.getString("Published"));
            slot.observations.merge(data.getCompound("Observations"));
            slot.variables.merge(data.getCompound("Variables"));
            for (var value : data.getList("Runs", Tag.TAG_COMPOUND)) {
                if (slot.runs.size() < MAX_RUNS) slot.runs.add(Run.load((CompoundTag) value, slot.published));
            }
            for (var line : data.getList("Log", Tag.TAG_STRING)) slot.log(line.getAsString());
            return slot;
        }
    }

    static final class Run {
        final UUID id;
        final String origin;
        final WorkflowGraph graph;
        final ArrayDeque<Step> queue = new ArrayDeque<>();
        final CompoundTag values = new CompoundTag();

        Run(UUID id, String origin, WorkflowGraph graph) {
            this.id = id;
            this.origin = origin;
            this.graph = graph;
        }

        CompoundTag save() {
            var data = new CompoundTag();
            data.putUUID("Id", id);
            data.putString("Origin", origin);
            data.putString("Graph", graph.write());
            data.put("Values", values.copy());
            var steps = new ListTag();
            for (var step : queue) steps.add(step.save());
            data.put("Queue", steps);
            return data;
        }

        static Run load(CompoundTag data, WorkflowGraph fallback) {
            var graph = data.contains("Graph", Tag.TAG_STRING) ? WorkflowGraph.read(data.getString("Graph")) : fallback;
            if (graph == null) throw new IllegalArgumentException("invalid_program");
            var result = new Run(data.getUUID("Id"), data.getString("Origin"), graph);
            result.values.merge(data.getCompound("Values"));
            for (var step : data.getList("Queue", Tag.TAG_COMPOUND)) {
                if (result.queue.size() < MAX_QUEUE) result.queue.add(Step.load((CompoundTag) step));
            }
            return result;
        }
    }

    static final class Step {
        final UUID request;
        final String id, input;
        UUID shipment;
        long due, deadline, baseline = Long.MIN_VALUE;
        boolean intent;

        Step(UUID request, String id, String input) {
            this.request = request;
            this.id = id;
            this.input = input;
        }

        CompoundTag save() {
            var data = new CompoundTag();
            data.putUUID("Request", request);
            data.putString("Node", id);
            data.putString("Input", input);
            data.putLong("Due", due);
            data.putLong("Deadline", deadline);
            data.putLong("Baseline", baseline);
            if (shipment != null) data.putUUID("Shipment", shipment);
            data.putBoolean("Intent", intent);
            return data;
        }

        static Step load(CompoundTag data) {
            var result = new Step(data.getUUID("Request"), data.getString("Node"), data.getString("Input"));
            result.due = data.getLong("Due");
            result.deadline = data.getLong("Deadline");
            result.baseline = data.getLong("Baseline");
            if (data.hasUUID("Shipment")) result.shipment = data.getUUID("Shipment");
            result.intent = data.getBoolean("Intent");
            return result;
        }
    }

    private static WorkflowStore load(CompoundTag root) {
        var store = new WorkflowStore();
        for (var value : root.getList("Workflows", Tag.TAG_COMPOUND)) {
            try {
                var parsed = Slot.load((CompoundTag) value);
                store.slots.put(parsed.id, parsed);
            } catch (IllegalArgumentException error) {
                com.mojang.logging.LogUtils.getLogger().error("Unable to load a saved Astra workflow", error);
            }
        }
        for (var tag : root.getList("Endpoints", Tag.TAG_COMPOUND)) {
            var endpoint = (CompoundTag) tag;
            if (!endpoint.hasUUID("Center") || !endpoint.hasUUID("Id")) continue;
            var group = store.endpoints.computeIfAbsent(endpoint.getUUID("Center"), ignored -> new LinkedHashMap<>());
            if (group.size() < 48) group.put(endpoint.getUUID("Id"), endpoint);
        }
        return store;
    }

    @Override public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        root.putInt("Schema", 1);
        var data = new ListTag();
        slots.values().forEach(slot -> data.add(slot.save()));
        root.put("Workflows", data);
        var addresses = new ListTag();
        endpoints.forEach((center, group) -> group.forEach((id, endpoint) -> {
            var entry = endpoint.copy();
            entry.putUUID("Center", center);
            entry.putUUID("Id", id);
            addresses.add(entry);
        }));
        root.put("Endpoints", addresses);
        return root;
    }
}
