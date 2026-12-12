package cn.minerealms.ImmersiveAstra.workflow;

import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenterMachine;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

public final class WorkflowNetwork {
    private static final String VERSION = "4";
    private static final net.minecraftforge.network.simple.SimpleChannel NETWORK = NetworkRegistry.newSimpleChannel(
            WorkflowFacilities.id("workflow"), () -> VERSION, VERSION::equals, VERSION::equals);
    private static final Map<ServerPlayer, UUID> SESSIONS = new WeakHashMap<>();
    private static final Map<ServerPlayer, Integer> PROGRESS_POLLS = new WeakHashMap<>();
    private static final Map<MinecraftServer, Integer> TICK_CURSOR = new WeakHashMap<>();
    private static java.util.function.Consumer<CompoundTag> display = ignored -> {};
    private static java.util.function.Consumer<CompoundTag> refresh = ignored -> {};
    private static java.util.function.Consumer<CompoundTag> inspect = ignored -> {};
    private static java.util.function.Consumer<CompoundTag> renderWires = ignored -> {};
    private static final Map<ServerPlayer, CompoundTag> WIRE_VIEWS = new WeakHashMap<>();

    private WorkflowNetwork() {}

    public static void register() {
        NETWORK.messageBuilder(View.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((packet, buffer) -> buffer.writeNbt(packet.data))
                .decoder(buffer -> new View(buffer.readNbt()))
                .consumerMainThread((packet, context) -> {
                    if (packet.data != null) (packet.data.getBoolean("Open") ? display : refresh).accept(packet.data);
                }).add();
        NETWORK.messageBuilder(Edit.class, 1, NetworkDirection.PLAY_TO_SERVER)
                .encoder((packet, buffer) -> buffer.writeNbt(packet.data))
                .decoder(buffer -> new Edit(buffer.readNbt()))
                .consumerMainThread((packet, context) -> {
                    var sender = context.get().getSender();
                    if (sender != null && packet.data != null) handle(sender, packet.data);
                }).add();
        NETWORK.messageBuilder(Inspection.class, 2, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((packet, buffer) -> buffer.writeNbt(packet.data))
                .decoder(buffer -> new Inspection(buffer.readNbt()))
                .consumerMainThread((packet, context) -> {
                    if (packet.data != null) inspect.accept(packet.data);
                }).add();
        NETWORK.messageBuilder(WireView.class, 3, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((packet, buffer) -> buffer.writeNbt(packet.data))
                .decoder(buffer -> new WireView(buffer.readNbt()))
                .consumerMainThread((packet, context) -> {
                    if (packet.data != null) renderWires.accept(packet.data);
                }).add();
        MinecraftForge.EVENT_BUS.addListener(WorkflowNetwork::tick);
        MinecraftForge.EVENT_BUS.addListener(WorkflowNetwork::wireTick);
        MinecraftForge.EVENT_BUS.addListener(SignalNetworkInspector::tick);
    }

    public static void client(java.util.function.Consumer<CompoundTag> open, java.util.function.Consumer<CompoundTag> update) {
        display = open;
        refresh = update;
    }

    public static void edit(CompoundTag request) { NETWORK.sendToServer(new Edit(request)); }

    public static void inspectionClient(java.util.function.Consumer<CompoundTag> listener) { inspect = listener; }
    public static void wireClient(java.util.function.Consumer<CompoundTag> listener) { renderWires = listener; }

    private static void wireTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % 20 != 0) return;
        var links = SignalLinks.get(event.getServer());
        for (var player : event.getServer().getPlayerList().getPlayers()) {
            var snapshot = links.snapshot(player.serverLevel(), player.blockPosition());
            if (!snapshot.equals(WIRE_VIEWS.put(player, snapshot)) || event.getServer().getTickCount() % 100 == 0) {
                NETWORK.send(PacketDistributor.PLAYER.with(() -> player), new WireView(snapshot));
            }
        }
    }

    static void inspection(ServerPlayer player, CompoundTag snapshot) {
        NETWORK.send(PacketDistributor.PLAYER.with(() -> player), new Inspection(snapshot));
    }

    public static void open(ServerPlayer player, TelemetryCenterMachine machine) {
        if (!(machine.getLevel() instanceof ServerLevel level)) return;
        var center = TelemetryAssets.get(player.server).registered(level, machine.getPos());
        if (center == null || !accessible(player, center.id())) return;
        SESSIONS.put(player, center.id());
        var store = WorkflowStore.get(player.server);
        var slot = store.slot(center.id(), null);
        if (slot == null && center.owner().equals(player.getUUID())) slot = store.create(center.id(), center.owner());
        player.closeContainer();
        send(player, center.id(), slot, "", true);
    }

    private static boolean accessible(ServerPlayer player, UUID id) {
        var ledger = TelemetryAssets.get(player.server);
        if (!ledger.canView(id, player.getUUID())) return false;
        var location = ledger.registered(id);
        return location != null && location.dimension().equals(player.level().dimension())
                && location.pos().closerToCenterThan(player.position(), 64)
                && player.serverLevel().hasChunkAt(location.pos())
                && location.type().equals(net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(
                player.serverLevel().getBlockState(location.pos()).getBlock()));
    }

    private static void handle(ServerPlayer player, CompoundTag request) {
        if (!request.hasUUID("Center") || player.isSpectator()) return;
        UUID center = request.getUUID("Center");
        if (!center.equals(SESSIONS.get(player)) || !accessible(player, center)) return;
        var store = WorkflowStore.get(player.server);
        var slot = store.slot(center, request.hasUUID("Workflow") ? request.getUUID("Workflow") : null);
        String action = request.getString("Action");
        if (action.equals("observe")) {
            int tick = player.server.getTickCount();
            if (slot == null || tick - PROGRESS_POLLS.getOrDefault(player, tick - 20) < 20) return;
            PROGRESS_POLLS.put(player, tick);
            var progress = new CompoundTag();
            progress.putBoolean("Progress", true);
            addProgress(progress, slot, player.server.overworld().getGameTime());
            NETWORK.send(PacketDistributor.PLAYER.with(() -> player), new View(progress));
            return;
        }
        if (action.equals("select") || action.equals("refresh")) {
            send(player, center, slot, "", false);
            return;
        }
        var owner = TelemetryAssets.get(player.server).registered(center).owner();
        if (action.equals("preview")) {
            try {
                var graph = WorkflowGraph.read(request.getString("Graph"));
                var world = new WorkflowEnvironment(player.server, center, player.getUUID());
                long locked = graph.nodes.stream().filter(node -> world.lock(node, graph) != null).count();
                String summary = message("preview", graph.nodes.size(), graph.links.size(), locked, graph.wiringIssues().size());
                var previewSlot = slot == null ? new WorkflowStore.Slot(new UUID(0, 0), center, owner) : slot;
                String reading = WorkflowProgram.preview(graph, previewSlot, world);
                if (!reading.isEmpty()) {
                    var explanation = Component.Serializer.fromJson(summary);
                    if (explanation != null) summary = Component.Serializer.toJson(explanation.append(" · " + reading));
                }
                send(player, center, slot, summary, false, graph, "preview");
            } catch (IllegalArgumentException error) {
                reply(player, slot, error(error), "");
            }
            return;
        }
        if (!owner.equals(player.getUUID())) {
            reply(player, slot, message("read_only"), "");
            return;
        }
        if (action.equals("new")) {
            var created = store.create(center, owner);
            send(player, center, created == null ? slot : created, message(created == null ? "slots_full" : "new"), false);
            return;
        }
        if (slot == null || request.getLong("Revision") != slot.revision) {
            reply(player, slot, message("stale_revision"), "");
            return;
        }
        String status;
        String update = "state";
        var world = new WorkflowEnvironment(player.server, center, owner);
        try {
            switch (action) {
                case "save", "publish" -> {
                    var graph = WorkflowGraph.read(request.getString("Graph"));
                    slot.draft = graph;
                    slot.revision++;
                    var issues = graph.publishIssues();
                    var executable = graph.executionNodes();
                    var locked = graph.nodes.stream().filter(node -> executable.contains(node.id()) && world.lock(node, graph) != null).count();
                    update = "saved";
                    if (action.equals("publish") && (!issues.isEmpty() || locked > 0)) {
                        status = message("invalid_program_nodes", issues.size(), locked);
                    } else if (action.equals("publish")) {
                        slot.publish();
                        status = message("published");
                    } else status = message("saved");
                }
                case "pause" -> {
                    slot.enabled = !slot.enabled && slot.published != null;
                    slot.revision++;
                    status = message(slot.enabled ? "resumed" : "paused");
                }
                case "run" -> status = message(WorkflowProgram.manual(slot) ? "started" : "no_manual");
                case "cancel" -> {
                    WorkflowProgram.cancel(slot, world);
                    status = message("runs_cancelled");
                }
                case "delete" -> {
                    WorkflowProgram.cancel(slot, world);
                    store.slots.remove(slot.id);
                    store.setDirty();
                    send(player, center, store.slot(center, null), message("deleted"), false);
                    return;
                }
                default -> { return; }
            }
        } catch (IllegalArgumentException error) {
            update = "";
            status = error(error);
        }
        store.setDirty();
        if (update.equals("saved")) send(player, center, slot, status, false, slot.draft, update);
        else reply(player, slot, status, update);
    }

    private static void reply(ServerPlayer player, WorkflowStore.Slot slot, String status, String update) {
        var data = new CompoundTag();
        data.putBoolean("Progress", true);
        data.putString("Status", status);
        if (update.isEmpty()) data.putString("Update", "rejected");
        if (slot != null) {
            addProgress(data, slot, player.server.overworld().getGameTime());
            if (update.equals("state")) {
                data.putLong("Revision", slot.revision);
                data.putBoolean("Enabled", slot.enabled);
            }
        }
        NETWORK.send(PacketDistributor.PLAYER.with(() -> player), new View(data));
    }

    private static String error(IllegalArgumentException error) {
        String key = error.getMessage();
        if (key == null || !key.matches("[a-z_]{1,40}")) key = "invalid_json";
        return message(key);
    }

    private static String message(String key, Object... arguments) {
        return Component.Serializer.toJson(Component.translatable("immersiveastra.workflow.status." + key, arguments));
    }

    private static void send(ServerPlayer player, UUID center, WorkflowStore.Slot slot, String status, boolean open) {
        send(player, center, slot, status, open, slot == null ? WorkflowGraph.blank() : slot.draft, "");
    }

    private static void send(ServerPlayer player, UUID center, WorkflowStore.Slot slot, String status, boolean open, WorkflowGraph graph, String update) {
        var data = new CompoundTag();
        var ledger = TelemetryAssets.get(player.server);
        var env = new WorkflowEnvironment(player.server, center, player.getUUID());
        var definition = ledger.registered(center);
        data.putUUID("Center", center);
        data.putBoolean("Open", open);
        data.putString("Update", update);
        if (!update.isEmpty()) data.putBoolean("Progress", true);
        data.putBoolean("CanEdit", definition != null && definition.owner().equals(player.getUUID()));
        data.putString("Graph", graph.write());
        if (slot != null) {
            data.putLong("Revision", slot.revision);
            data.putBoolean("Enabled", slot.enabled);
            addProgress(data, slot, player.server.overworld().getGameTime());
            if (status.isEmpty() && !slot.log.isEmpty()) status = slot.log.getLast();
        }
        data.putString("Status", status.isEmpty() ? message(env.online ? "online" : "offline") : status);
        var available = new ListTag();
        var unavailable = new ListTag();
        var locks = new ListTag();
        var assets = new ListTag();
        var workflows = new ListTag();
        for (var spec : WorkflowNodes.all()) (env.available(spec) ? available : unavailable).add(spec.view());
        var wiring = graph.publishIssues();
        for (var node : graph.nodes) {
            String reason = wiring.getOrDefault(node.id(), env.lock(node, graph));
            if (reason == null) continue;
            var tag = new CompoundTag();
            tag.putString("Node", node.id());
            tag.putString("Reason", "immersiveastra.workflow.status." + reason);
            locks.add(tag);
        }
        env.assets.values().stream().limit(512).forEach(asset -> assets.add(asset.view()));
        for (var other : WorkflowStore.get(player.server).slots(center)) {
            var tag = new CompoundTag();
            tag.putString("Id", other.id.toString());
            tag.putString("Title", other.draft.name.isBlank() ? message("untitled") : other.draft.name);
            workflows.add(tag);
        }
        data.put("Palette", available);
        data.put("Unavailable", unavailable);
        data.put("Locked", locks);
        data.put("Assets", assets);
        data.put("Workflows", workflows);
        NETWORK.send(PacketDistributor.PLAYER.with(() -> player), new View(data));
    }

    private static void addProgress(CompoundTag data, WorkflowStore.Slot slot, long now) {
        data.putUUID("Workflow", slot.id);
        var active = new ListTag();
        for (var run : slot.runs) {
            for (var step : run.queue) {
                if (active.size() >= 64) break;
                var tag = new CompoundTag();
                tag.putString("Node", step.id);
                tag.putBoolean("Waiting", step.due > now);
                active.add(tag);
            }
        }
        data.put("Active", active);
        var log = new ListTag();
        slot.log.forEach(line -> log.add(StringTag.valueOf(line)));
        data.put("Log", log);
    }

    private static final net.minecraft.server.level.TicketType<UUID> LEASE = net.minecraft.server.level.TicketType.create(
            "astra_workflow", java.util.Comparator.<UUID>naturalOrder(), 160);

    static void keep(ServerLevel level, net.minecraft.core.BlockPos pos, UUID center) {
        level.getChunkSource().addRegionTicket(LEASE, new net.minecraft.world.level.ChunkPos(pos), 2, center);
        level.resetEmptyTime();
    }

    private static void keep(WorkflowStore store, MinecraftServer server, WorkflowStore.Slot slot) {
        var ledger = TelemetryAssets.get(server);
        var core = ledger.registered(slot.center);
        if (core == null || !core.owner().equals(slot.owner)) return;
        var world = server.getLevel(core.dimension());
        if (world == null) return;
        if (world.hasChunkAt(core.pos()) && !core.type().equals(net.minecraftforge.registries.ForgeRegistries.BLOCKS
                .getKey(world.getBlockState(core.pos()).getBlock()))) return;
        keep(world, core.pos(), slot.center);
        store.keepEndpoints(server, slot.center);
        var references = slot.published.nodes.stream()
                .flatMap(node -> java.util.stream.Stream.of(node.text("asset", ""), node.text("pad", ""), node.text("destination", "")))
                .map(WorkflowEnvironment::uuid).filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new));
        cn.minerealms.ImmersiveAstra.freight.FreightData.get(server).workflowBuses(slot.center).stream()
                .filter(bus -> bus.present() && references.contains(bus.workflowId())).limit(12).forEach(bus -> {
                    var level = bus.address().level(server);
                    if (level != null) keep(level, bus.address().pos(), slot.center);
                });
        references.stream()
                .map(ledger::registered).filter(java.util.Objects::nonNull)
                .filter(ref -> ledger.shares(slot.center, ref.owner())).limit(8).forEach(ref -> {
                    var level = server.getLevel(ref.dimension());
                    if (level != null) keep(level, ref.pos(), slot.center);
                });
    }

    private static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % 5 != 0) return;
        var server = event.getServer();
        var store = WorkflowStore.get(server);
        var active = new ArrayList<WorkflowStore.Slot>();
        store.slots.values().stream().filter(slot -> slot.enabled && slot.published != null).forEach(active::add);
        if (active.isEmpty()) return;
        int cursor = TICK_CURSOR.getOrDefault(server, 0) % active.size();
        int count = Math.min(active.size(), 12);
        for (int index = 0; index < count; index++) {
            var slot = active.get((cursor + index) % active.size());
            keep(store, server, slot);
            var env = new WorkflowEnvironment(server, slot.center, slot.owner);
            if (WorkflowProgram.tick(slot, env, server.overworld().getGameTime(), 32)) store.setDirty();
        }
        TICK_CURSOR.put(server, (cursor + count) % active.size());
    }

    private record View(CompoundTag data) {}
    private record Edit(CompoundTag data) {}
    private record Inspection(CompoundTag data) {}
    private record WireView(CompoundTag data) {}
}
