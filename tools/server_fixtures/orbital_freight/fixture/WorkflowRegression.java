package cn.minerealms.ImmersiveAstra.workflow;

import cn.minerealms.ImmersiveAstra.freight.FreightData;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

public final class WorkflowRegression {
    private static WorkflowStore.Slot active;
    private static final BlockPos SIGNAL = new BlockPos(768, 81, 768);
    private static int start;

    public static void start(MinecraftServer server, UUID center, UUID owner, BlockPos pad) {
        var store = WorkflowStore.get(server);
        var ground = server.overworld();
        var padRef = TelemetryAssets.get(server).registered(ground, pad);
        var centerRef = TelemetryAssets.get(server).registered(center);
        var telemetry = new WorkflowEnvironment(server, center, owner);
        var light = telemetry.metric(center.toString(), "env_light");
        check(light != null && light >= 0 && light <= 100, "powered center exposes local transmission");
        check(telemetry.metric(center.toString(), "env_unknown") == null
                && telemetry.metric(UUID.randomUUID().toString(), "env_light") == null, "unknown readings unavailable");
        var denied = new WorkflowEnvironment(server, center, UUID.randomUUID());
        check(denied.metric(center.toString(), "env_light") == null, "unshared environment data stays private");
        String program = """
                {"schema":1,"name":"Flight event regression","nodes":[
                 {"id":"start","type":"manual","x":0,"y":0,"params":{}},
                 {"id":"flight","type":"flight","x":0,"y":50,"params":{"asset":"%s"}},
                 {"id":"check","type":"wait_phase","x":150,"y":0,"params":{"timeout":25,"asset":"%s"}},
                 {"id":"done","type":"notice","x":300,"y":0,"params":{"message":"EXPECTED_TIMEOUT"}},
                 {"id":"later","type":"elevator_progress","x":0,"y":100,"params":{}}],
                 "links":[{"from":"start","out":"next","to":"check","in":"in"},
                 {"from":"flight","out":"value","to":"check","in":"flight"},
                 {"from":"check","out":"failed","to":"done","in":"in"}]}
                """.formatted(padRef.id(),padRef.id());
        var graph = WorkflowGraph.read(program);
        check(graph.publishIssues().isEmpty(), "disconnected locked card did not block valid program");
        check(WorkflowGraph.read(program.replace("\"timeout\":25,\"asset\":\"" + padRef.id() + "\"", "\"timeout\":25"))
                .publishIssues().containsKey("check"), "semantic required asset validation");
        try {
            WorkflowGraph.read("{\"schema\":1,\"name\":\"test\",\"nodes\":{},\"links\":[]}");
            throw new IllegalStateException("malformed node collection was accepted");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().equals("invalid_json"), "invalid JSON returned the stable status code");
        }
        active = store.create(center, owner);
        active.draft = graph;
        active.publish(active.owner, 0L);
        check(WorkflowProgram.manual(active), "manual graph started");
        store.setDirty();

        ground.getChunkAt(SIGNAL);
        var block = WorkflowSignalPort.PORT.get();
        var state = block.defaultBlockState();
        ground.setBlockAndUpdate(SIGNAL, state);
        var actor = new ServerPlayer(server, ground, new GameProfile(owner, "Port check"));
        block.setPlacedBy(ground, SIGNAL, state, actor, ItemStack.EMPTY);
        var port = (WorkflowSignalPort.Port) ground.getBlockEntity(SIGNAL);
        check(port.bind(centerRef, owner), "signal endpoint bound");
        start = server.getTickCount();
    }

    public static void finish(MinecraftServer server) {
        if (active == null) throw new IllegalStateException("workflow fixture did not initialize");
        check(active.log.contains("EXPECTED_TIMEOUT") && active.runs.isEmpty(), "missing connected value reached failure output");
        check(server.getTickCount() > start + 200 && server.overworld().hasChunkAt(SIGNAL)
                && server.getPlayerList().getPlayers().isEmpty(), "workflow renewed distant signal endpoint tickets");
        var store = WorkflowStore.get(server);
        var world = new WorkflowEnvironment(server, active.center, active.owner);
        WorkflowProgram.cancel(active, world);
        store.slots.remove(active.id);
        check(store.create(active.center, active.owner) != null, "workflow slot can be reused");
        store.setDirty();
        LogUtils.getLogger().info("ASTRA_WORKFLOW_REGRESSION PASS semantic validation, bounded missing input, persistent signal lease, slot reuse, environment ACL");
    }

    public static void cancelReserved(MinecraftServer server, UUID center, UUID owner, UUID request) {
        var slot = new WorkflowStore.Slot(UUID.randomUUID(), center, owner);
        var run = new WorkflowStore.Run(UUID.randomUUID(), "manual", WorkflowGraph.blank());
        run.values.putString("order.request", request.toString());
        slot.runs.add(run);
        WorkflowProgram.cancel(slot, new WorkflowEnvironment(server, center, owner));
        check(slot.runs.isEmpty() && FreightData.get(server).shipment(request, owner).status().equals("request_cancelled"),
                "workflow cancellation safely stopped pre-launch dispatch");
    }

    private static void check(boolean result, String reason) {
        if (!result) throw new IllegalStateException(reason);
    }
}
