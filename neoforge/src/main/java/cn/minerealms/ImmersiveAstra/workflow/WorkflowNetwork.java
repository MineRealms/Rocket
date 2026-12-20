package cn.minerealms.ImmersiveAstra.workflow;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import net.neoforged.neoforge.common.NeoForge;
import net.minecraft.core.registries.BuiltInRegistries;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenterMachine;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

public final class WorkflowNetwork {
    private static final String VERSION = "4";
    private static final Map<ServerPlayer, UUID> SESSIONS = new WeakHashMap<>();
    private static final Map<ServerPlayer, UUID> SELECTED_SLOTS = new WeakHashMap<>();
    private static final Map<ServerPlayer, Integer> PROGRESS_POLLS = new WeakHashMap<>();
    private static final Map<MinecraftServer, Integer> TICK_CURSOR = new WeakHashMap<>();
    private static java.util.function.Consumer<CompoundTag> display = ignored -> {};
    private static java.util.function.Consumer<CompoundTag> refresh = ignored -> {};
    private static java.util.function.Consumer<CompoundTag> inspect = ignored -> {};
    private static java.util.function.Consumer<CompoundTag> renderWires = ignored -> {};
    private static final Map<ServerPlayer, CompoundTag> WIRE_VIEWS = new WeakHashMap<>();

    private WorkflowNetwork() {}

    public static void register(IEventBus bus) {
        bus.addListener(WorkflowNetwork::payloads);
        NeoForge.EVENT_BUS.addListener(WorkflowNetwork::tick);
        NeoForge.EVENT_BUS.addListener(WorkflowNetwork::wireTick);
        NeoForge.EVENT_BUS.addListener(WorkflowNetwork::commands);
        NeoForge.EVENT_BUS.addListener(SignalNetworkInspector::tick);
    }

    private static void payloads(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar(VERSION);
        registrar.playToClient(View.TYPE, View.CODEC, (packet, context) ->
                (packet.data.getBoolean("Open") ? display : refresh).accept(packet.data));
        registrar.playToServer(Edit.TYPE, Edit.CODEC, (packet, context) -> {
            if (context.player() instanceof ServerPlayer player) handle(player, packet.data);
        });
        registrar.playToClient(Inspection.TYPE, Inspection.CODEC, (packet, context) -> inspect.accept(packet.data));
        registrar.playToClient(WireView.TYPE, WireView.CODEC, (packet, context) -> renderWires.accept(packet.data));
    }

    public static void client(java.util.function.Consumer<CompoundTag> open, java.util.function.Consumer<CompoundTag> update) {
        display = open;
        refresh = update;
    }

    public static void edit(CompoundTag request) { PacketDistributor.sendToServer(new Edit(request)); }

    public static void inspectionClient(java.util.function.Consumer<CompoundTag> listener) { inspect = listener; }
    public static void wireClient(java.util.function.Consumer<CompoundTag> listener) { renderWires = listener; }

    private static void wireTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 20 != 0) return;
        var links = SignalLinks.get(event.getServer());
        for (var player : event.getServer().getPlayerList().getPlayers()) {
            var snapshot = links.snapshot(player.serverLevel(), player.blockPosition());
            if (!snapshot.equals(WIRE_VIEWS.put(player, snapshot)) || event.getServer().getTickCount() % 100 == 0) {
                PacketDistributor.sendToPlayer(player, new WireView(snapshot));
            }
        }
    }

    static void inspection(ServerPlayer player, CompoundTag snapshot) {
        PacketDistributor.sendToPlayer(player, new Inspection(snapshot));
    }

    private static void commands(RegisterCommandsEvent event) {
        var command = Commands.literal("workflow")
                .then(Commands.literal("open").executes(context -> {
                    var player = context.getSource().getPlayerOrException();
                    if (player.pick(8, 1, false) instanceof BlockHitResult hit) {
                        var center = TelemetryAssets.get(player.server).registered(player.serverLevel(), hit.getBlockPos());
                        if (center != null && accessible(player, center.id())) {
                            open(player, center.id());
                            return 1;
                        }
                    }
                    context.getSource().sendFailure(Component.translatable("immersiveastra.workflow.status.look_at_center"));
                    return 0;
                }));
        for (boolean enable : new boolean[]{true, false}) {
            command.then(Commands.literal(enable ? "grant" : "revoke")
                    .then(Commands.argument("player", GameProfileArgument.gameProfile())
                            .then(Commands.argument("right", StringArgumentType.word())
                                    .suggests((ctx, builder) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                                            java.util.List.of("view", "edit", "publish", "operate"), builder))
                                    .executes(context -> {
                                        var actor = context.getSource().getPlayerOrException();
                                        UUID center = SESSIONS.get(actor);
                                        if (center == null || !accessible(actor, center)
                                                || !TelemetryAssets.get(actor.server).registered(center).owner().equals(actor.getUUID())) {
                                            context.getSource().sendFailure(Component.translatable("immersiveastra.workflow.status.open_owned_center"));
                                            return 0;
                                        }
                                        WorkflowStore.Right right;
                                        try {
                                            right = WorkflowStore.Right.valueOf(StringArgumentType.getString(context, "right")
                                                    .toUpperCase(java.util.Locale.ROOT));
                                        } catch (IllegalArgumentException badRight) {
                                            context.getSource().sendFailure(Component.translatable("immersiveastra.workflow.status.unknown_right"));
                                            return 0;
                                        }
                                        int changed = 0;
                                        for (var profile : GameProfileArgument.getGameProfiles(context, "player")) {
                                            if (WorkflowStore.get(actor.server).share(center, profile.getId(), right, enable)) changed++;
                                        }
                                        int count = changed;
                                        context.getSource().sendSuccess(() -> Component.translatable(
                                                "immersiveastra.workflow.status." + (enable ? "right_granted" : "right_revoked"), count), false);
                                        return changed;
                                    }))));
        }
        command.then(Commands.literal("history").executes(context -> {
            var player = context.getSource().getPlayerOrException();
            var slot = selectedSlot(player);
            if (slot == null) return 0;
            for (var version : slot.revisions) {
                context.getSource().sendSuccess(() -> Component.translatable("immersiveastra.workflow.status.history_row",
                        version.number(), version.actor().toString(), version.publishedAt()), false);
            }
            if (slot.revisions.isEmpty()) context.getSource().sendFailure(
                    Component.translatable("immersiveastra.workflow.status.no_history"));
            return slot.revisions.size();
        }));
        command.then(Commands.literal("restore")
                .then(Commands.argument("revision", LongArgumentType.longArg(1))
                        .suggests((ctx,builder) -> {
                            var player = ctx.getSource().getPlayer();
                            var slot = player == null ? null : selectedSlot(player);
                            if (slot == null) return builder.buildFuture();
                            return net.minecraft.commands.SharedSuggestionProvider.suggest(
                                    slot.revisions.stream().map(v -> Long.toString(v.number())),builder);
                        }).executes(context -> {
                    var player = context.getSource().getPlayerOrException();
                    var slot = selectedSlot(player);
                    if (slot == null) return 0;
                    var store = WorkflowStore.get(player.server);
                    var owner = TelemetryAssets.get(player.server).registered(slot.center).owner();
                    if (!owner.equals(player.getUUID()) && !store.allows(slot.center, player.getUUID(), WorkflowStore.Right.EDIT)) {
                        context.getSource().sendFailure(Component.translatable("immersiveastra.workflow.status.read_only"));
                        return 0;
                    }
                    long number = LongArgumentType.getLong(context, "revision");
                    var version = slot.revisions.stream().filter(candidate -> candidate.number() == number).findFirst();
                    if (slot.published == null || !slot.draft.write().equals(slot.published.write()) || version.isEmpty()) {
                        context.getSource().sendFailure(Component.translatable("immersiveastra.workflow.status.restore_blocked"));
                        return 0;
                    }
                    slot.draft = version.get().graph();
                    slot.revision++;
                    slot.log("r" + number + " restored as draft by " + player.getGameProfile().getName());
                    store.setDirty();
                    context.getSource().sendSuccess(() -> Component.translatable(
                            "immersiveastra.workflow.status.restored_draft", number), false);
                    return 1;
                })));
        IaCommands.mount(event.getDispatcher(), command);
    }

    private static WorkflowStore.Slot selectedSlot(ServerPlayer player) {
        UUID center = SESSIONS.get(player);
        if (center == null || !accessible(player, center)) return null;
        return WorkflowStore.get(player.server).slot(center, SELECTED_SLOTS.get(player));
    }

    public static void open(ServerPlayer player, TelemetryCenterMachine machine) {
        if (!(machine.getLevel() instanceof ServerLevel level)) return;
        var center = TelemetryAssets.get(player.server).registered(level, machine.getPos());
        if (center != null && accessible(player, center.id())) open(player, center.id());
    }

    private static void open(ServerPlayer player, UUID center) {
        SESSIONS.put(player, center);
        var store = WorkflowStore.get(player.server);
        var slot = store.slot(center, null);
        var owner = TelemetryAssets.get(player.server).registered(center).owner();
        if (slot == null && owner.equals(player.getUUID())) slot = store.create(center, owner);
        player.closeContainer();
        send(player, center, slot, "", true);
    }

    private static boolean accessible(ServerPlayer player, UUID id) {
        var ledger = TelemetryAssets.get(player.server);
        if (!ledger.canView(id, player.getUUID()) && !WorkflowStore.get(player.server)
                .allows(id, player.getUUID(), WorkflowStore.Right.VIEW)) return false;
        var location = ledger.registered(id);
        return location != null && location.dimension().equals(player.level().dimension())
                && location.pos().closerToCenterThan(player.position(), 64)
                && player.serverLevel().hasChunkAt(location.pos())
                && location.type().equals(BuiltInRegistries.BLOCK.getKey(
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
            PacketDistributor.sendToPlayer(player, new View(progress));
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
                    var explanation = Component.Serializer.fromJson(summary, player.registryAccess());
                    if (explanation != null) summary = Component.Serializer.toJson(explanation.append(" · " + reading), player.registryAccess());
                }
                send(player, center, slot, summary, false, graph, "preview");
            } catch (IllegalArgumentException error) {
                reply(player, slot, error(error), "");
            }
            return;
        }
        boolean isOwner = owner.equals(player.getUUID());
        var permission = switch (action) {
            case "new", "save" -> WorkflowStore.Right.EDIT;
            case "publish" -> WorkflowStore.Right.PUBLISH;
            case "pause", "run", "cancel" -> WorkflowStore.Right.OPERATE;
            default -> null;
        };
        if (!isOwner && (permission == null || !store.allows(center, player.getUUID(), permission))) {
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
                    var graph = isOwner || store.allows(center, player.getUUID(), WorkflowStore.Right.EDIT)
                            ? WorkflowGraph.read(request.getString("Graph")) : slot.draft;
                    slot.draft = graph;
                    slot.revision++;
                    var issues = graph.publishIssues();
                    var executable = graph.executionNodes();
                    var locked = graph.nodes.stream().filter(node -> executable.contains(node.id()) && world.lock(node, graph) != null).count();
                    update = "saved";
                    if (action.equals("publish") && (!issues.isEmpty() || locked > 0)) {
                        status = message("invalid_program_nodes", issues.size(), locked);
                    } else if (action.equals("publish")) {
                        slot.publish(player.getUUID(), player.server.overworld().getGameTime());
                        slot.log("r" + slot.revision + " · " + player.getGameProfile().getName()
                                + " · " + player.server.overworld().getGameTime());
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
        PacketDistributor.sendToPlayer(player, new View(data));
    }

    private static String error(IllegalArgumentException error) {
        String key = error.getMessage();
        if (key == null || !key.matches("[a-z_]{1,40}")) key = "invalid_json";
        return message(key);
    }

    private static String message(String key, Object... arguments) {
        return Component.Serializer.toJson(Component.translatable("immersiveastra.workflow.status." + key, arguments),
                net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().registryAccess());
    }

    private static void send(ServerPlayer player, UUID center, WorkflowStore.Slot slot, String status, boolean open) {
        send(player, center, slot, status, open, slot == null ? WorkflowGraph.blank() : slot.draft, "");
    }

    private static void send(ServerPlayer player, UUID center, WorkflowStore.Slot slot, String status, boolean open, WorkflowGraph graph, String update) {
        var data = new CompoundTag();
        if (slot == null) SELECTED_SLOTS.remove(player);
        else SELECTED_SLOTS.put(player, slot.id);
        var ledger = TelemetryAssets.get(player.server);
        var env = new WorkflowEnvironment(player.server, center, player.getUUID());
        var definition = ledger.registered(center);
        data.putUUID("Center", center);
        data.putBoolean("Open", open);
        data.putString("Update", update);
        if (!update.isEmpty()) data.putBoolean("Progress", true);
        boolean owner = definition != null && definition.owner().equals(player.getUUID());
        var store = WorkflowStore.get(player.server);
        data.putBoolean("CanEdit", owner || store.allows(center, player.getUUID(), WorkflowStore.Right.EDIT));
        data.putBoolean("CanPublish", owner || store.allows(center, player.getUUID(), WorkflowStore.Right.PUBLISH));
        data.putBoolean("CanOperate", owner || store.allows(center, player.getUUID(), WorkflowStore.Right.OPERATE));
        data.putBoolean("CanDelete", owner);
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
        PacketDistributor.sendToPlayer(player, new View(data));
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
        if (world.hasChunkAt(core.pos()) && !core.type().equals(BuiltInRegistries.BLOCK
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

    private static void tick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 5 != 0) return;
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

    private record View(CompoundTag data) implements CustomPacketPayload {
        static final Type<View> TYPE = new Type<>(WorkflowFacilities.id("workflow/view"));
        static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC =
                StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, View::data, View::new);
        @Override public Type<View> type() { return TYPE; }
    }

    private record Edit(CompoundTag data) implements CustomPacketPayload {
        static final Type<Edit> TYPE = new Type<>(WorkflowFacilities.id("workflow/edit"));
        static final StreamCodec<RegistryFriendlyByteBuf, Edit> CODEC =
                StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Edit::data, Edit::new);
        @Override public Type<Edit> type() { return TYPE; }
    }

    private record Inspection(CompoundTag data) implements CustomPacketPayload {
        static final Type<Inspection> TYPE = new Type<>(WorkflowFacilities.id("workflow/inspection"));
        static final StreamCodec<RegistryFriendlyByteBuf, Inspection> CODEC =
                StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Inspection::data, Inspection::new);
        @Override public Type<Inspection> type() { return TYPE; }
    }

    private record WireView(CompoundTag data) implements CustomPacketPayload {
        static final Type<WireView> TYPE = new Type<>(WorkflowFacilities.id("workflow/wireview"));
        static final StreamCodec<RegistryFriendlyByteBuf, WireView> CODEC =
                StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, WireView::data, WireView::new);
        @Override public Type<WireView> type() { return TYPE; }
    }

}
