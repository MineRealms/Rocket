package cn.minerealms.ImmersiveAstra.workflow;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;
import cn.minerealms.ImmersiveAstra.freight.FreightData;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenterMachine;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Read-only inspector. The server resolves actual bindings without loading nearby chunks. */
public final class SignalNetworkInspector extends Item {
    private static final String CENTER = "InspectorCenter";
    private static final String MODE = "InspectorMode";
    private static final String[] MODES = {"off", "all", "cargo", "signal"};

    SignalNetworkInspector() { super(new Properties().stacksTo(1)); }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flags) {
        lines.add(message("tooltip"));
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        if (!(context.getPlayer() instanceof ServerPlayer player) || player.isSpectator()) return InteractionResult.PASS;
        var ledger = TelemetryAssets.get(player.server);
        var center = ledger.registered(player.serverLevel(), context.getClickedPos());
        if (center == null || !TelemetryAssets.centerType(center.type())) return InteractionResult.PASS;
        if (!ledger.canView(center.id(), player.getUUID())) return InteractionResult.FAIL;
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        data.putUUID(CENTER, center.id());
        data.putInt(MODE, 1);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        send(player, stack);
        player.displayClientMessage(message("selected"), true);
        return InteractionResult.CONSUME;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer operator && !operator.isSpectator()) {
            var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
            if (!tag.hasUUID(CENTER)) {
                player.displayClientMessage(message("select"), true);
                return InteractionResultHolder.fail(stack);
            }
            int mode = mode(stack);
            int next = player.isShiftKeyDown() ? mode % 3 + 1 : mode == 0 ? 1 : 0;
            tag.putInt(MODE, next);
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
            send(operator, stack);
            player.displayClientMessage(message(MODES[next]), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    static void tick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 20 != 0) return;
        for (var player : event.getServer().getPlayerList().getPlayers()) {
            if (player.isSpectator()) continue;
            var stack = player.getMainHandItem();
            if (!stack.is(WorkflowFacilities.INSPECTOR.get())) stack = player.getOffhandItem();
            if (stack.is(WorkflowFacilities.INSPECTOR.get()) && mode(stack) > 0) send(player, stack);
        }
    }

    private static int mode(ItemStack stack) {
        return stack.has(DataComponents.CUSTOM_DATA) ? Math.max(0, Math.min(3, stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getInt(MODE))) : 0;
    }

    private static void send(ServerPlayer player, ItemStack stack) {
        var snapshot = new CompoundTag();
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        UUID centerId = tag != null && tag.hasUUID(CENTER) ? tag.getUUID(CENTER) : null;
        var ledger = TelemetryAssets.get(player.server);
        var center = centerId == null ? null : ledger.registered(centerId);
        int mode = mode(stack);
        if (mode > 0 && center != null && TelemetryAssets.centerType(center.type())
                && ledger.canView(centerId, player.getUUID())) {
            snapshot = scan(player.serverLevel(), player.blockPosition(), center, mode);
        }
        WorkflowNetwork.inspection(player, snapshot);
    }

    public static List<Component> dashboard(ServerPlayer player, TelemetryAssets.Registered center) {
        var ledger = TelemetryAssets.get(player.server);
        if (center == null || !TelemetryAssets.centerType(center.type()) || !ledger.canView(center.id(), player.getUUID())) {
            return List.of();
        }
        var level = player.server.getLevel(center.dimension());
        if (level == null) return List.of();
        var lines = new ArrayList<Component>();
        boolean centerOnline = operational(level, center.pos());
        lines.add(signalLine(center.pos(), new Marker("core", centerOnline ? "online" : "offline", -1)));
        var reachable = SignalLinks.get(player.server).reachable(level, center);
        var endpoints = WorkflowStore.get(player.server).endpoints(center.id());
        for (var entry : endpoints.entrySet()) {
            var data = entry.getValue();
            if (!level.dimension().location().toString().equals(data.getString("Dimension"))) continue;
            var pos = BlockPos.of(data.getLong("Pos"));
            var marker = level.hasChunkAt(pos)
                    ? endpointMarker(level, center.id(), centerOnline, entry.getKey(), data, reachable.contains(entry.getKey()))
                    : new Marker("endpoint", data.getBoolean("Missing") ? "missing" : "unloaded", -1);
            if (marker != null) lines.add(signalLine(pos, marker));
        }
        if (centerOnline) for (var laser : cn.minerealms.ImmersiveAstra.belt.vessel.VesselLasers.dashboard(
                player.server, center.id(), player.getUUID())) lines.add(laser.line());
        return List.copyOf(lines);
    }

    private static Component signalLine(BlockPos pos, Marker marker) {
        return Component.translatable("immersiveastra.telemetry.signal_endpoint",
                message(marker.kind), pos.toShortString(), message(marker.state), marker.value < 0 ? "—" : marker.value);
    }

    private static Marker endpointMarker(ServerLevel level, UUID center, boolean centerOnline,
                                         UUID id, CompoundTag data, boolean connected) {
        var pos = BlockPos.of(data.getLong("Pos"));
        if (data.getBoolean("Missing") || !WorkflowStore.stillBound(level, pos, data.getString("Block"), center, id)) {
            return new Marker("endpoint", "missing", -1);
        }
        if (level.getBlockEntity(pos) instanceof WorkflowSignalPort.Port port) {
            String kind = port.radioRelay() ? "radio_relay" : port.relay() ? "wire_relay"
                    : port.outputMode() ? "signal_out" : "signal_in";
            return new Marker(kind, connected ? "online" : "offline",
                    connected && !port.relay() ? port.sample() : -1);
        }
        if (SignalEndpoint.at(level, pos, id) instanceof SignalPipeCover cover) {
            var actual = cover.sample(SignalPipeCover.Metric.CONNECTED);
            return new Marker(cover.actuator() ? "pipe_gate" : "pipe_meter",
                    connected ? "online" : "offline", connected && actual != null ? actual.intValue() : -1);
        }
        if (MetaMachine.getMachine(level, pos) instanceof WorkflowExtension extension) {
            return new Marker(extension.debugKind(),
                    centerOnline && extension.operational() ? "online" : "offline", -1);
        }
        return null;
    }

    static CompoundTag scan(ServerLevel level, BlockPos origin, TelemetryAssets.Registered center, int mode) {
        UUID id = center.id();
        var marks = new LinkedHashMap<BlockPos, Marker>();
        var centerLevel = level.getServer().getLevel(center.dimension());
        boolean centerOnline = operational(centerLevel, center.pos());
        boolean logisticsOnline = centerOnline && WorkflowExtension.online(centerLevel, id)
                .contains(WorkflowFacilities.Kind.LOGISTICS);
        if (inRange(level, center.dimension().location().toString(), origin, center.pos())) {
            marks.put(center.pos(), new Marker("core", centerOnline ? "online" : "offline", -1));
        }

        var workflow = WorkflowStore.get(level.getServer());
        if (mode != 2) {
            var reachable = SignalLinks.get(level.getServer()).reachable(level, center);
            for (var entry : workflow.endpoints(id).entrySet()) {
                var endpoint = entry.getValue();
                var pos = BlockPos.of(endpoint.getLong("Pos"));
                if (!inRange(level, endpoint.getString("Dimension"), origin, pos)) continue;
                var marker = endpointMarker(level, id, centerOnline, entry.getKey(), endpoint, reachable.contains(entry.getKey()));
                if (marker != null) marks.put(pos, marker);
            }
        }
        var freight = FreightData.get(level.getServer());
        if (mode != 3) {
            for (var bus : freight.workflowBuses(id)) {
                var pos = bus.address().pos();
                if (!inRange(level, bus.address().dimension().location().toString(), origin, pos)) continue;
                String kind = !bus.industrial().isEmpty() ? bus.industrial()
                        : (bus.sealed() ? "sealed_" : "public_") + (bus.sending() ? "send" : "receive");
                String state = !bus.present() ? "missing" : logisticsOnline ? "online" : "offline";
                // A removed endpoint and its replacement can share a position. Prefer the live block.
                if (bus.present() || !marks.containsKey(pos)) marks.put(pos, new Marker(kind, state, -1));
            }
        }
        if (mode != 2) {
            freight.inspectSignalWires(level, id, center.owner(), origin,
                    (pos, kind) -> marks.putIfAbsent(pos, new Marker(kind, "online", -1)));
        }

        var points = new ListTag();
        marks.entrySet().stream().sorted(Comparator
                .<Map.Entry<BlockPos, Marker>>comparingInt(entry -> entry.getValue().wire() ? 1 : 0)
                .thenComparingDouble(entry -> entry.getKey().distSqr(origin))).limit(192).forEach(entry -> {
            var point = new CompoundTag();
            point.putLong("Pos", entry.getKey().asLong());
            point.putString("Kind", entry.getValue().kind);
            point.putString("State", entry.getValue().state);
            point.putInt("Value", entry.getValue().value);
            points.add(point);
        });
        var result = new CompoundTag();
        result.putUUID("Center", id);
        result.putString("Dimension", level.dimension().location().toString());
        result.putString("Mode", MODES[mode]);
        result.putInt("Hidden", marks.size() - points.size());
        result.put("Points", points);
        return result;
    }

    private static boolean inRange(ServerLevel level, String dimension, BlockPos origin, BlockPos target) {
        return level.dimension().location().toString().equals(dimension)
                && target.closerThan(origin, 96) && level.hasChunkAt(target);
    }

    private static boolean operational(ServerLevel level, BlockPos pos) {
        return level != null && level.hasChunkAt(pos)
                && TelemetryAssets.centerType(BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()))
                && MetaMachine.getMachine(level, pos) instanceof TelemetryCenterMachine center
                && center.isFormed() && center.powered();
    }

    private static Component message(String key) {
        return Component.translatable("immersiveastra.workflow.inspector." + key);
    }

    private record Marker(String kind, String state, int value) {
        boolean wire() { return kind.equals("red") || kind.equals("green"); }
    }
}
