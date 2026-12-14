package cn.minerealms.ImmersiveAstra.workflow;

import cn.minerealms.ImmersiveAstra.freight.FreightData.BusView;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/** Three publishable programs that run under the normal interpreter in the exported save. */
public final class FactoryShowcaseProgram {
    public static final String MISSION = "01 地轨货运调度";
    public static final String ORBITAL = "02 轨道工厂备料";
    public static final String SORTING = "03 地面成品分拣";
    private static final String LAMINATE = "immersiveastra:pressure_laminate";
    private static final String PANEL = "immersiveastra:orbital_thermal_panel";

    private FactoryShowcaseProgram() {}

    public record Network(UUID station, BusView pressA, BusView pressB, BusView dispatch, BusView orbitReceive,
                          BusView copper, BusView aluminium, BusView factoryIn, BusView factoryOut, BusView orbitSend,
                          BusView groundReceive, BusView production, BusView samples, String copperItem, String aluminiumItem,
                          UUID pausePort, UUID donePort) {}

    public static UUID installSignal(ServerLevel level, BlockPos pos, ServerPlayer owner,
                                     TelemetryAssets.Registered core, boolean output) {
        var block = WorkflowSignalPort.PORT.get();
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        block.setPlacedBy(level, pos, block.defaultBlockState(), owner, new ItemStack(block));
        var port = (WorkflowSignalPort.Port) level.getBlockEntity(pos);
        if (!port.bind(core, owner.getUUID())) throw new IllegalStateException("Signal port failed to bind at " + pos);
        if (output) port.switchMode();
        return port.id();
    }

    public static void install(MinecraftServer server, TelemetryAssets.Registered core, Network network, Path exports)
            throws Exception {
        var store = WorkflowStore.get(server);
        var existing = store.slots(core.id());
        if (existing.size() != 1 || !existing.get(0).runs.isEmpty()) {
            throw new IllegalStateException("Expected a completed, single-workflow custody world");
        }
        var mission = existing.get(0);
        var supply = store.create(core.id(), core.owner());
        var sorting = store.create(core.id(), core.owner());
        if (supply == null || sorting == null) throw new IllegalStateException("Cannot allocate demo workflows");
        mission.log.clear();
        Files.createDirectories(exports);
        publish(mission, mission(network), exports.resolve("01-orbital-dispatch.json"));
        publish(supply, orbital(network), exports.resolve("02-orbital-supply.json"));
        publish(sorting, sorting(network), exports.resolve("03-return-sorting.json"));
        store.setDirty();
    }

    private static void publish(WorkflowStore.Slot slot, Graph graph, Path path) throws Exception {
        String json = new GsonBuilder().setPrettyPrinting().create().toJson(graph.data);
        slot.draft = WorkflowGraph.read(json);
        var issues = slot.draft.publishIssues();
        if (!issues.isEmpty()) throw new IllegalStateException(slot.draft.name + " " + issues);
        slot.publish(slot.owner, 0L);
        Files.writeString(path, json);
    }

    public static long sorted(MinecraftServer server, UUID center) {
        return WorkflowStore.get(server).slots(center).stream().filter(slot -> slot.draft.name.equals(SORTING))
                .findFirst().map(slot -> slot.variables.getLong("return_batches")).orElse(0L);
    }

    public static String status(MinecraftServer server, UUID center) {
        return WorkflowStore.get(server).slots(center).stream().map(slot -> slot.draft.name + " " + slot.log).toList().toString();
    }

    private static Graph mission(Network n) {
        var g = new Graph(MISSION);
        g.node("schedule", "timer", 0, 0, "ticks", 100);
        g.node("dispatchEnabled", "branch", 190, 0);
        g.node("maintenanceLever", "read_signal", 0, 200, "asset", n.pausePort());
        g.node("leverIsOff", "compare", 190, 200, "operator", "equal", "value", 0);
        g.link("maintenanceLever", "value", "leverIsOff", "a");
        g.link("leverIsOff", "result", "dispatchEnabled", "condition");
        g.chain("schedule", "dispatchEnabled");

        g.has("hasStagedCargo", "stagedStock", n.dispatch(), LAMINATE, 2, 380, 0);
        g.has("choosePress", "pressAStock", n.pressA(), LAMINATE, 2, 570, 0);
        g.handoff("loadPressA", n.pressA(), n.dispatch(), LAMINATE, 2, 760, 0);
        g.handoff("loadPressB", n.pressB(), n.dispatch(), LAMINATE, 2, 760, 200);
        g.node("uplink", "freight_request", 950, 0, "asset", n.orbitReceive().id(), "value", 2, "timeout", 36_000);
        g.node("uplinkReceipt", "freight_wait", 1140, 0, "milestone", "complete", "timeout", 72_000);
        g.link("dispatchEnabled", "yes", "hasStagedCargo", "in");
        g.link("hasStagedCargo", "yes", "uplink", "in");
        g.link("hasStagedCargo", "no", "choosePress", "in");
        g.link("choosePress", "yes", "loadPressA", "in");
        g.link("choosePress", "no", "loadPressB", "in");
        g.chain("loadPressA", "uplink", "uplinkReceipt");
        g.chain("loadPressB", "uplink");
        g.link("uplink", "request", "uplinkReceipt", "request");

        g.handoff("feedFactory", n.orbitReceive(), n.factoryIn(), LAMINATE, 2, 1140, 380);
        g.node("watchThermalPanels", "wait_until", 950, 380, "station", n.station(), "timeout", 36_000);
        g.stock("panelStock", n.factoryOut(), PANEL, 1195, 785);
        g.node("panelQuota", "compare", 950, 740, "operator", "at_least", "value", 4);
        g.link("panelStock", "value", "panelQuota", "a");
        g.link("panelQuota", "result", "watchThermalPanels", "condition");
        g.handoff("collectPanels", n.factoryOut(), n.orbitSend(), PANEL, 4, 760, 380);
        g.node("downlink", "freight_request", 570, 380, "asset", n.groundReceive().id(), "value", 4, "timeout", 36_000);
        g.node("downlinkReceipt", "freight_wait", 380, 380, "milestone", "complete", "timeout", 72_000);
        g.node("close", "notice", 190, 380, "message", "任务结清：地面签收了四块轨道热控板");
        g.chain("uplinkReceipt", "feedFactory", "watchThermalPanels", "collectPanels", "downlink", "downlinkReceipt", "close");
        g.link("downlink", "request", "downlinkReceipt", "request");

        g.retry("feedFactory", 1140, 555);
        g.retry("collectPanels", 780, 555);
        g.node("cargoFault", "notice", 310, 780, "message", "运单或仓口不可用。检查调度日志和受控仓库存。");
        for (String step : List.of("loadPressA", "loadPressB", "uplink", "uplinkReceipt", "feedFactory",
                "collectPanels", "downlink", "downlinkReceipt")) g.link(step, "failed", "cargoFault", "in");
        g.link("watchThermalPanels", "timeout", "cargoFault", "in");
        return g;
    }

    private static Graph orbital(Network n) {
        var g = new Graph(ORBITAL);
        g.node("periodic", "timer", 0, 0, "ticks", 100);
        g.has("enoughCopper", "copperStock", n.factoryIn(), n.copperItem(), 8, 190, 0);
        g.handoff("refillCopper", n.copper(), n.factoryIn(), n.copperItem(), 4, 380, 115);
        g.has("enoughAluminium", "aluminiumStock", n.factoryIn(), n.aluminiumItem(), 8, 610, 0);
        g.handoff("refillAluminium", n.aluminium(), n.factoryIn(), n.aluminiumItem(), 4, 820, 115);
        g.chain("periodic", "enoughCopper");
        g.link("enoughCopper", "no", "refillCopper", "in");
        g.link("enoughCopper", "yes", "enoughAluminium", "in");
        g.link("refillCopper", "waiting", "enoughAluminium", "in");
        g.chain("refillCopper", "enoughAluminium");
        g.link("enoughAluminium", "no", "refillAluminium", "in");
        return g;
    }

    private static Graph sorting(Network n) {
        var g = new Graph(SORTING);
        g.node("scan", "timer", 0, 0, "ticks", 60);
        g.has("batchAvailable", "receivedPanelStock", n.groundReceive(), PANEL, 4, 190, 0);
        g.handoff("productionBatch", n.groundReceive(), n.production(), PANEL, 3, 380, 0);
        g.handoff("qaSample", n.groundReceive(), n.samples(), PANEL, 1, 570, 0);
        g.node("countBatch", "set_variable", 760, 0, "name", "return_batches");
        g.node("counter", "variable", 675, 325, "name", "return_batches");
        g.node("increment", "math", 860, 300, "operator", "add", "value", 1);
        g.link("counter", "value", "increment", "a");
        g.link("increment", "value", "countBatch", "value");
        g.node("dockLamp", "emit_signal", 950, 0, "asset", n.donePort(), "value", 15, "ticks", 300);
        g.node("sorted", "notice", 1140, 0, "message", "完成一批：三件入生产库，一件进质检箱");
        g.chain("scan", "batchAvailable");
        g.link("batchAvailable", "yes", "productionBatch", "in");
        g.chain("productionBatch", "qaSample", "countBatch", "dockLamp", "sorted");
        g.retry("productionBatch", 380, 195);
        g.retry("qaSample", 570, 195);
        return g;
    }

    private static final class Graph {
        final JsonObject data = new JsonObject();
        final JsonArray nodes = new JsonArray();
        final JsonArray links = new JsonArray();

        Graph(String name) {
            data.addProperty("schema", 1);
            data.addProperty("name", name);
            data.add("nodes", nodes);
            data.add("links", links);
        }

        void node(String id, String type, int x, int y, Object... configuration) {
            var node = new JsonObject();
            node.addProperty("id", id);
            node.addProperty("type", type);
            node.addProperty("x", x);
            node.addProperty("y", y);
            var params = new JsonObject();
            for (int index = 0; index < configuration.length; index += 2) {
                String key = (String) configuration[index];
                var value = configuration[index + 1];
                if (value instanceof Number number) params.addProperty(key, number);
                else params.addProperty(key, value.toString());
            }
            node.add("params", params);
            nodes.add(node);
        }

        void link(String from, String out, String to, String in) {
            var wire = new JsonObject();
            wire.addProperty("from", from);
            wire.addProperty("out", out);
            wire.addProperty("to", to);
            wire.addProperty("in", in);
            links.add(wire);
        }

        void chain(String... steps) {
            for (int i = 1; i < steps.length; i++) link(steps[i - 1], "next", steps[i], "in");
        }

        void retry(String step, int x, int y) {
            String delay = step + "Retry";
            node(delay, "delay", x, y, "ticks", 100);
            link(step, "waiting", delay, "in");
            chain(delay, step);
        }

        void stock(String id, BusView bus, String material, int x, int y) {
            node(id, "bus_stock", x, y, "asset", bus.workflowId(), "item", material);
        }

        void has(String id, String stockId, BusView bus, String material, int threshold, int x, int y) {
            node(id, "branch", x, y);
            stock(stockId, bus, material, x, y + 255);
            String compare = id + "Threshold";
            node(compare, "compare", x, y + 135, "operator", "at_least", "value", threshold);
            link(stockId, "value", compare, "a");
            link(compare, "result", id, "condition");
        }

        void handoff(String id, BusView from, BusView to, String material, int amount, int x, int y) {
            node(id, "cargo_handoff", x, y, "asset", from.workflowId(), "destination", to.workflowId(),
                    "item", material, "value", amount);
        }
    }
}
