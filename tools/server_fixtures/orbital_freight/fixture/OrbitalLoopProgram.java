package cn.minerealms.ImmersiveAstra.workflow;

import net.minecraft.server.MinecraftServer;

import java.util.UUID;

/** Installs the same publishable graph a player can import. The graph owns every shipment request. */
public final class OrbitalLoopProgram {
    private static final String NAME = "地面 → 轨道加工 → 返回卸货";

    public static void prepare(MinecraftServer server, UUID center, UUID owner, UUID station,
                               UUID uplink, UUID downlink) {
        prepare(server, center, owner, station, uplink, downlink, true);
    }

    public static void prepare(MinecraftServer server, UUID center, UUID owner, UUID station,
                               UUID uplink, UUID downlink, boolean startNow) {
        install(server, center, owner, template(station.toString(), uplink.toString(), downlink.toString()), startNow);
    }

    public static void install(MinecraftServer server, UUID center, UUID owner, String graph, boolean startNow) {
        var store = WorkflowStore.get(server);
        if (store.slots(center).stream().anyMatch(slot -> slot.draft.name.equals(NAME))) return;
        var slot = store.create(center, owner);
        if (slot == null) throw new IllegalStateException("No workflow slot");
        slot.draft = WorkflowGraph.read(graph);
        if (!slot.draft.publishIssues().isEmpty()) throw new IllegalStateException(slot.draft.publishIssues().toString());
        slot.publish(slot.owner, 0L);
        if (startNow && !WorkflowProgram.manual(slot)) throw new IllegalStateException("Cannot start loop");
        store.setDirty();
        System.out.println("ORBITAL_LOOP WORKFLOW " + (startNow ? "STARTED " : "READY ") + slot.id);
    }

    public static void verifyPendingGroundReceipt(MinecraftServer server, UUID center, UUID owner,
                                                  net.minecraft.core.BlockPos pad, UUID flight) {
        var ref = cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets.get(server).registered(server.overworld(), pad);
        var world = new WorkflowEnvironment(server, center, owner);
        if (!Boolean.TRUE.equals(world.reached(ref.id().toString(), flight, "picked_up"))
                || !Boolean.FALSE.equals(world.reached(ref.id().toString(), flight, "signed"))) {
            throw new IllegalStateException("Workflows can only see the actual ground receipt after unloading");
        }
    }

    public static void verifyHeavyRecoveries(MinecraftServer server, UUID center, UUID owner, UUID pad,
                                             java.util.List<UUID> flights) {
        var world = new WorkflowEnvironment(server, center, owner);
        for (var flight : flights) {
            if (!Boolean.TRUE.equals(world.reached(pad.toString(), flight, "recovered"))) {
                throw new IllegalStateException("Missing recovered workflow event for " + flight);
            }
        }
        if (Boolean.TRUE.equals(world.reached(pad.toString(), UUID.randomUUID(), "recovered"))) {
            throw new IllegalStateException("Unrelated ship was marked recovered");
        }
    }

    public static boolean completed(MinecraftServer server, UUID center) {
        return WorkflowStore.get(server).slots(center).stream().filter(slot -> slot.draft.name.equals(NAME))
                .anyMatch(slot -> slot.log.contains("地面原料已升空，轨道加工产物已回收") && slot.runs.isEmpty());
    }

    public static String status(MinecraftServer server, UUID center) {
        return WorkflowStore.get(server).slots(center).stream().filter(slot -> slot.draft.name.equals(NAME))
                .map(slot -> slot.log.toString()).findFirst().orElse("not started");
    }

    public static void verifyInspector(net.minecraft.server.level.ServerLevel ground, UUID center,
                                       net.minecraft.core.BlockPos bus) {
        var ref = cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets.get(ground.getServer()).registered(center);
        var post = WorkflowSignalPort.RELAY.get();
        var pos = bus.east();
        var actor = net.minecraftforge.common.util.FakePlayerFactory.get(ground, new com.mojang.authlib.GameProfile(ref.owner(), "WireTester"));
        ground.setBlockAndUpdate(pos, post.defaultBlockState());
        post.setPlacedBy(ground, pos, ground.getBlockState(pos), actor, net.minecraft.world.item.ItemStack.EMPTY);
        var start = SignalLinks.terminal(ground, bus, ref.owner(), null);
        var end = SignalLinks.terminal(ground, pos, ref.owner(), (WorkflowSignalPort.Port) ground.getBlockEntity(pos));
        if (start == null || end == null || !SignalLinks.get(ground.getServer()).connect(start, end).equals("connected"))
            throw new IllegalStateException("Could not wire inspector fixture");
        var scan = SignalNetworkInspector.scan(ground, bus, ref, 1);
        var points = scan.getList("Points", net.minecraft.nbt.Tag.TAG_COMPOUND);
        var kinds = new java.util.HashSet<String>();
        for (var point : points) kinds.add(((net.minecraft.nbt.CompoundTag) point).getString("Kind"));
        if (!kinds.containsAll(java.util.Set.of("core", "logistics", "sealed_send", "public_send", "wire_relay"))) {
            throw new IllegalStateException("Missing inspector labels: " + kinds);
        }
        if (SignalNetworkInspector.scan(ground, bus, ref, 2).getList("Points", net.minecraft.nbt.Tag.TAG_COMPOUND)
                .stream().anyMatch(point -> ((net.minecraft.nbt.CompoundTag) point).getString("Kind").equals("wire_relay"))) {
            throw new IllegalStateException("Cargo view includes signal wires");
        }
    }

    public static String custodyTemplate(UUID station, UUID uplink, UUID downlink, UUID supply, UUID dispatch,
                                        UUID factoryIn, UUID factoryOut, UUID orbitalDispatch, UUID pickup) {
        var result = com.google.gson.JsonParser.parseString(template(station.toString(), uplink.toString(), downlink.toString()))
                .getAsJsonObject();
        var nodes = result.getAsJsonArray("nodes");
        var links = result.getAsJsonArray("links");
        for (var node : nodes) {
            var object = node.getAsJsonObject();
            if (object.get("id").getAsString().equals("output")) {
                object.addProperty("type", "bus_stock");
                object.getAsJsonObject("params").addProperty("asset", busId(factoryOut));
            }
        }
        addHandoff(nodes, links, "groundSupply", supply, dispatch, "pressure_laminate", 2, "start", "sendMaterial", -2);
        addHandoff(nodes, links, "orbitalSupply", uplink, factoryIn, "pressure_laminate", 2, "upReceipt", "awaitProduction", -1);
        addHandoff(nodes, links, "orbitalPickup", factoryOut, orbitalDispatch, "orbital_thermal_panel", 4,
                "awaitProduction", "sendProduct", 0);
        addHandoff(nodes, links, "groundPickup", downlink, pickup, "orbital_thermal_panel", 4, "downReceipt", "finished", 1);
        var wait = node("groundSupplyRetry", "delay", -148, -105);
        wait.getAsJsonObject("params").addProperty("ticks", 60);
        nodes.add(wait);
        connect(links, "groundSupply", "waiting", "groundSupplyRetry");
        connect(links, "groundSupplyRetry", "next", "groundSupply");
        return new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(result);
    }

    private static void addHandoff(com.google.gson.JsonArray nodes, com.google.gson.JsonArray links, String id, UUID source,
                                   UUID target, String item, int amount, String prior, String next, int position) {
        for (int i = 0; i < links.size(); i++) {
            var wire = links.get(i).getAsJsonObject();
            if (wire.get("from").getAsString().equals(prior) && wire.get("to").getAsString().equals(next)) {
                links.remove(i);
                break;
            }
        }
        var handoff = node(id, "cargo_handoff", 300 + position * 175, -145 - position * 46);
        var parameters = handoff.getAsJsonObject("params");
        parameters.addProperty("asset", busId(source));
        parameters.addProperty("destination", busId(target));
        parameters.addProperty("item", "immersiveastra:" + item);
        parameters.addProperty("value", amount);
        nodes.add(handoff);
        connect(links, prior, "next", id);
        connect(links, id, "next", next);
        connect(links, id, "failed", "fault");
    }

    private static com.google.gson.JsonObject node(String id, String type, int x, int y) {
        var node = new com.google.gson.JsonObject();
        node.addProperty("id", id);
        node.addProperty("type", type);
        node.addProperty("x", x);
        node.addProperty("y", y);
        node.add("params", new com.google.gson.JsonObject());
        return node;
    }

    private static void connect(com.google.gson.JsonArray links, String from, String out, String to) {
        var link = new com.google.gson.JsonObject();
        link.addProperty("from", from);
        link.addProperty("out", out);
        link.addProperty("to", to);
        link.addProperty("in", "in");
        links.add(link);
    }

    private static String busId(UUID port) {
        return UUID.nameUUIDFromBytes(("freight-bus:" + port).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
    }

    public static UUID installDemandSignal(net.minecraft.server.level.ServerLevel level,
                                           cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets.Registered core, UUID owner) {
        var pos = core.pos().north(4);
        var actor = net.minecraftforge.common.util.FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(owner, "Dev"));
        var block = WorkflowSignalPort.PORT.get();
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        block.setPlacedBy(level, pos, level.getBlockState(pos), actor, net.minecraft.world.item.ItemStack.EMPTY);
        var output = (WorkflowSignalPort.Port) level.getBlockEntity(pos);
        output.switchMode();
        if (!output.bind(core, owner)) throw new IllegalStateException("Receipt signal not bound");
        var origin = new SignalLinks.Terminal(core, new SignalLinks.Anchor(core.id(), core.pos()));
        var destination = new SignalLinks.Terminal(core, new SignalLinks.Anchor(output.id(),pos));
        if (!SignalLinks.get(level.getServer()).connect(origin, destination).equals("connected")) {
            throw new IllegalStateException("Receipt signal wire unavailable");
        }
        level.setBlockAndUpdate(pos.north(),net.minecraft.world.level.block.Blocks.REDSTONE_LAMP.defaultBlockState());
        var chest = pos.west();
        level.setBlockAndUpdate(chest,net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
        var tools = (net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(chest);
        tools.setItem(0,new net.minecraft.world.item.ItemStack(cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenter.PAD.get()));
        tools.setItem(1,new net.minecraft.world.item.ItemStack(WorkflowFacilities.INSPECTOR.get()));
        return output.id();
    }

    public static String demandTemplate(UUID station, UUID up, UUID down, UUID signal) {
        var graph = com.google.gson.JsonParser.parseString(template(station.toString(),up.toString(),down.toString())).getAsJsonObject();
        var nodes = graph.getAsJsonArray("nodes");
        var demand = nodes.get(0).getAsJsonObject();
        demand.addProperty("type","when_stock");
        var params = demand.getAsJsonObject("params");
        params.addProperty("asset",station.toString());
        params.addProperty("item","immersiveastra:orbital_thermal_panel");
        params.addProperty("value",1);
        params.addProperty("operator","below");
        var receipt = node("receiptSignal","emit_signal",820,250);
        var settings = receipt.getAsJsonObject("params");
        settings.addProperty("asset",signal.toString());
        settings.addProperty("value",15);
        settings.addProperty("ticks",1200);
        nodes.add(receipt);
        var links = graph.getAsJsonArray("links");
        for (var entry : links) {
            var link = entry.getAsJsonObject();
            if (link.get("to").getAsString().equals("finished")) link.addProperty("to","receiptSignal");
        }
        connect(links,"receiptSignal","next","finished");
        connect(links,"receiptSignal","failed","fault");
        return graph.toString();
    }

    public static String template(String station, String up, String down) {
        return """
            {
              "schema": 1,
              "name": "地面 → 轨道加工 → 返回卸货",
              "nodes": [
                {"id":"start","type":"manual","x":0,"y":0,"params":{}},
                {"id":"sendMaterial","type":"freight_request","x":164,"y":0,"params":{"asset":"%s","value":2,"timeout":36000}},
                {"id":"upReceipt","type":"freight_wait","x":328,"y":0,"params":{"milestone":"complete","timeout":72000}},
                {"id":"awaitProduction","type":"wait_until","x":492,"y":0,"params":{"station":"%s","timeout":36000}},
                {"id":"panel","type":"item","x":0,"y":148,"params":{"item":"immersiveastra:orbital_thermal_panel"}},
                {"id":"output","type":"stock","x":164,"y":148,"params":{"asset":"%s"}},
                {"id":"four","type":"compare","x":328,"y":148,"params":{"operator":"at_least","value":4}},
                {"id":"sendProduct","type":"freight_request","x":492,"y":298,"params":{"asset":"%s","value":4,"timeout":36000}},
                {"id":"downReceipt","type":"freight_wait","x":656,"y":298,"params":{"milestone":"complete","timeout":72000}},
                {"id":"finished","type":"notice","x":820,"y":298,"params":{"message":"地面原料已升空，轨道加工产物已回收"}},
                {"id":"fault","type":"notice","x":820,"y":481,"params":{"message":"货运闭环暂停，检查上一节点日志中的运单状态"}}
              ],
              "links": [
                {"from":"start","out":"next","to":"sendMaterial","in":"in"},
                {"from":"sendMaterial","out":"next","to":"upReceipt","in":"in"},
                {"from":"sendMaterial","out":"request","to":"upReceipt","in":"request"},
                {"from":"upReceipt","out":"next","to":"awaitProduction","in":"in"},
                {"from":"panel","out":"item","to":"output","in":"item"},
                {"from":"output","out":"value","to":"four","in":"a"},
                {"from":"four","out":"result","to":"awaitProduction","in":"condition"},
                {"from":"awaitProduction","out":"next","to":"sendProduct","in":"in"},
                {"from":"sendProduct","out":"next","to":"downReceipt","in":"in"},
                {"from":"sendProduct","out":"request","to":"downReceipt","in":"request"},
                {"from":"downReceipt","out":"next","to":"finished","in":"in"},
                {"from":"sendMaterial","out":"failed","to":"fault","in":"in"},
                {"from":"upReceipt","out":"failed","to":"fault","in":"in"},
                {"from":"awaitProduction","out":"timeout","to":"fault","in":"in"},
                {"from":"sendProduct","out":"failed","to":"fault","in":"in"},
                {"from":"downReceipt","out":"failed","to":"fault","in":"in"}
              ]
            }
            """.formatted(up, station, station, down);
    }
}