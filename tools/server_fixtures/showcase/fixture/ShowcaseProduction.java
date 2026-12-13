package cn.minerealms.ImmersiveAstra.workflow;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes;
import cn.minerealms.ImmersiveAstra.freight.LoopFacility;
import cn.minerealms.ImmersiveAstra.hv.HvContent;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.pipenet.IPipeNode;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.cover.MachineControllerCover;
import com.gregtechceu.gtceu.common.data.GTCovers;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.pipeSmallItem;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;

/** A playable EV workshop. The fixture stocks the input chests and pushes the start button. */
@Mod.EventBusSubscriber(modid = IA.MODID)
public final class ShowcaseProduction {
    private static final UUID OWNER = UUID.nameUUIDFromBytes("OfflinePlayer:RocketTest".getBytes(StandardCharsets.UTF_8));
    private static final BlockPos CORE = LoopFacility.CORE, PRESS = new BlockPos(100, 82, 99), INLET = PRESS.east();
    private static final BlockPos JUNCTION = PRESS.east(10), OUT_A = PRESS.east(19), OUT_B = JUNCTION.south(6);
    private static final BlockPos BIN_A = OUT_A.east(), BIN_B = OUT_B.south();
    private static final BlockPos START = new BlockPos(101, 81, 107), STATUS = new BlockPos(119, 81, 107);
    private static final BlockPos RELAY_W = new BlockPos(103, 85, 103), RELAY_E = new BlockPos(113, 85, 103);
    private static final BlockPos RELAY_FORK = new BlockPos(113, 85, 95), RELAY_OUT = new BlockPos(121, 85, 104);
    private static final BlockPos CONTROL = START.above(), PRESS_ENABLE = PRESS.below();
    private static final BlockPos TOOLS = new BlockPos(104, 81, 106);
    private static final String PRODUCT = "immersiveastra:pressure_laminate";
    private static ServerPlayer operator;
    private static WorkflowStore.Slot flow;
    private static SignalPipeCover inlet, gateA, gateB, outletA, outletB;
    private static int batch, since, startAt;
    private static boolean finished;
    private static int bootTick;

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (!"showcase-production".equals(System.getProperty("astra.loop.stage")) || event.phase != TickEvent.Phase.END
                || finished || event.getServer().getTickCount() < 45) return;
        var server = event.getServer();
        var level = server.overworld();
        int now = server.getTickCount();
        try {
            if (operator == null) {
                construct(server, level);
                bootTick = now;
                return;
            }
            var core = TelemetryAssets.get(server).registered(level, CORE);
            if (flow == null) {
                LoopFacility.form(LoopFacility.center(level));
                LoopLogistics.ready(level, core);
                if (!LoopFacility.center(level).powered()
                        || !WorkflowExtension.online(level, core.id()).contains(WorkflowFacilities.Kind.SIGNALS)) {
                    verify(now - bootTick < 300, "the EV core and exchange formed and power is available");
                    return;
                }
                install(server, level, core);
                queue(level, now);
                return;
            }
            if (startAt != 0) {
                if (now < startAt) return;
                var press = (SimpleTieredMachine) MetaMachine.getMachine(level, PRESS);
                verify(!press.recipeLogic.isWorkingEnabled() && press.recipeLogic.getProgress() == 0,
                        "stocked machine stays locked until the button is pressed");
                startAt = 0;
                trigger(level);
            }
            if (now % 160 == 0) LogUtils.getLogger().info("PIPE WORKSHOP t={} batch={} A={} B={} log={}",
                    now, batch, count(level, BIN_A), count(level, BIN_B), flow.log);
            long goals = flow.log.stream().filter("批次完成 A × 4，B × 4"::equals).count();
            if (goals == batch && flow.runs.isEmpty() && now - since > 20) {
                verify(count(level, BIN_A) == batch * 4 && count(level, BIN_B) == batch * 4,
                        "two real output chests each contain four GT products per batch");
                verify(read(outletA, SignalPipeCover.Metric.ACCEPTED_OUT) == batch * 4
                        && read(outletB, SignalPipeCover.Metric.ACCEPTED_OUT) == batch * 4
                        && read(inlet, SignalPipeCover.Metric.ACCEPTED_IN) == batch * 8,
                        "actual output and inlet meters agree with the chests");
                verify(!pipe(level, JUNCTION).isConnected(Direction.EAST)
                        && !pipe(level, JUNCTION).isConnected(Direction.SOUTH), "both branches are closed between batches");
                var press = (SimpleTieredMachine) MetaMachine.getMachine(level, PRESS);
                verify(!press.recipeLogic.isWorkingEnabled(), "native machine controller stopped the press");
                if (batch == 1) {
                    queue(level, now);
                    return;
                }
                stockFeed(level);
                flow.log("专服实测 两批，A × 8，B × 8");
                WorkflowStore.get(server).setDirty();
                finished = true;
                LogUtils.getLogger().info("PIPE WORKSHOP PASS batches={} inlet={} production={} samples={} center={} graph={}",
                        batch, read(inlet, SignalPipeCover.Metric.ACCEPTED_IN), count(level, BIN_A),
                        count(level, BIN_B), core.id(), flow.id);
                System.clearProperty("astra.loop.stage");
                return;
            }
            verify(now - since < 2_400, "timed out waiting for GT production and measured sorting: " + flow.log);
        } catch (Throwable error) {
            finished = true;
            LogUtils.getLogger().error("PIPE WORKSHOP FAIL", error);
            System.clearProperty("astra.loop.stage");
        }
    }

    private static void construct(MinecraftServer server, ServerLevel level) throws Exception {
        operator = new ServerPlayer(server, level, new GameProfile(OWNER, "RocketTest"));
        for (int x = 5; x <= 8; x++) for (int z = 5; z <= 7; z++) {
            level.getChunk(x, z);
            level.setChunkForced(x, z, true);
        }
        for (int x = 95; x <= 128; x++) for (int z = 93; z <= 116; z++) {
            var pos = new BlockPos(x, 80, z);
            boolean edge = x == 95 || x == 128 || z == 93 || z == 116;
            Block tile = edge ? Blocks.POLISHED_DEEPSLATE : x >= 114 && z == 99 ? Blocks.BLUE_CONCRETE
                    : x == 110 && z >= 100 && z <= 106 ? Blocks.ORANGE_CONCRETE
                    : x % 5 == 0 || z == 109 ? Blocks.STONE_BRICKS : Blocks.SMOOTH_STONE;
            put(level, pos, tile);
        }
        LoopFacility.build(level, operator);
        LoopLogistics.build(level);
        put(level, PRESS, GTMachines.FORMING_PRESS[GTValues.EV].getBlock());
        var press = (SimpleTieredMachine) MetaMachine.getMachine(level, PRESS);
        press.setFrontFacing(Direction.NORTH);
        press.setOutputFacingItems(Direction.EAST);
        press.setAutoOutputItems(true);
        terminalBlock(level, PRESS_ENABLE, WorkflowSignalPort.PORT.get()).switchMode();
        var holder = press.getCoverContainer();
        verify(holder.placeCoverOnSide(Direction.DOWN, GTItems.COVER_MACHINE_CONTROLLER.asStack(),
                GTCovers.MACHINE_CONTROLLER, operator), "installed the native GT machine controller");
        ((MachineControllerCover) holder.getCoverAtSide(Direction.DOWN)).setInverted(true);
        LoopFacility.energy(level, PRESS.south(), Direction.NORTH, GTValues.EV, 1);
        feed(level, PRESS.above(), Direction.DOWN);
        feed(level, PRESS.west(), Direction.EAST);
        feed(level, PRESS.north(), Direction.SOUTH);

        var itemPipe = Block.byItem(ChemicalHelper.get(pipeSmallItem, GTMaterials.Tin, 1).getItem());
        put(level, BIN_A, Blocks.CHEST);
        put(level, BIN_B, Blocks.CHEST);
        for (int x = INLET.getX(); x <= OUT_A.getX(); x++) {
            var pos = new BlockPos(x, 82, PRESS.getZ());
            put(level, pos, itemPipe);
            if ((x & 1) != 0) support(level, pos.below());
        }
        for (int z = JUNCTION.getZ() + 1; z <= OUT_B.getZ(); z++) {
            var pos = new BlockPos(JUNCTION.getX(), 82, z);
            put(level, pos, itemPipe);
            if ((z & 1) != 0) support(level, pos.below());
        }
        for (int x = INLET.getX(); x <= OUT_A.getX(); x++) {
            var pos = new BlockPos(x, 82, PRESS.getZ());
            pipe(level, pos).setConnection(Direction.EAST, true, false);
        }
        for (int z = JUNCTION.getZ(); z <= OUT_B.getZ(); z++) {
            pipe(level, new BlockPos(JUNCTION.getX(), 82, z)).setConnection(Direction.SOUTH, true, false);
        }

        inlet = cover(level, INLET, Direction.WEST, false);
        gateA = cover(level, JUNCTION, Direction.EAST, true);
        gateB = cover(level, JUNCTION, Direction.SOUTH, true);
        outletA = cover(level, OUT_A, Direction.EAST, false);
        outletB = cover(level, OUT_B, Direction.SOUTH, false);
        terminalBlock(level, START, WorkflowSignalPort.PORT.get());
        terminalBlock(level, STATUS, WorkflowSignalPort.PORT.get()).switchMode();
        level.setBlockAndUpdate(CONTROL, Blocks.POLISHED_BLACKSTONE_BUTTON.defaultBlockState()
                .setValue(FaceAttachedHorizontalDirectionalBlock.FACE, AttachFace.FLOOR)
                .setValue(FaceAttachedHorizontalDirectionalBlock.FACING, Direction.NORTH));
        put(level, STATUS.above(), Blocks.REDSTONE_LAMP);
        for (var relay : List.of(RELAY_W, RELAY_E, RELAY_FORK, RELAY_OUT)) {
            for (int y = 81; y < relay.getY(); y++) support(level, new BlockPos(relay.getX(), y, relay.getZ()));
            terminalBlock(level, relay, WorkflowSignalPort.RELAY.get());
        }
        label(level, new BlockPos(99, 81, 95), "01 EV 成型站", "三只原料箱供货", "成型机自动排料", "东侧接口进 GT 管");
        label(level, new BlockPos(104, 81, 100), "02 入口计量", "实际接收才计数", "只传信号到主控", "物料沿锡管走");
        label(level, new BlockPos(109, 81, 101), "03 两路执行板", "东 A · 生产入库", "南 B · 质量留样", "先关原路再切换");
        label(level, BIN_A.north(), "04A 生产库", "每轮四件", "出口也有计量");
        label(level, BIN_B.east(), "04B 质检箱", "每轮四件", "出口也有计量");
        label(level, START.west(), "启动按钮", "已备好一轮原料", "按一次跑一轮", "亮灯表示完成");
        label(level, new BlockPos(105, 81, 109), "EV 遥测主控", "打开任务工作流", "绑定器先选这里");
        label(level, new BlockPos(125, 81, 108), "信号交换设施", "成型并接入 EV 电", "用绑定器接主控");
        label(level, TOOLS.west(), "工具与原料", "操作手册在箱内");
        stockTools(level);
        level.setDefaultSpawnPos(new BlockPos(107, 81, 105), 165);
        server.setDefaultGameType(GameType.CREATIVE);
        level.setDayTime(1600);
        level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, server);
    }

    private static void install(MinecraftServer server, ServerLevel level, TelemetryAssets.Registered core) throws Exception {
        var start = port(level, START);
        var lamp = port(level, STATUS);
        var enable = port(level, PRESS_ENABLE);
        var west = port(level, RELAY_W);
        var east = port(level, RELAY_E);
        var fork = port(level, RELAY_FORK);
        var out = port(level, RELAY_OUT);
        for (var device : List.<SignalEndpoint>of(start, lamp, enable, west, east, fork, out, inlet, gateA, gateB, outletA, outletB)) {
            verify(device.bind(core, OWNER), "bound own device " + device.position());
        }
        var hub = new SignalLinks.Terminal(core, new SignalLinks.Anchor(core.id(), core.pos()));
        wire(server, hub, end(core, west));
        chain(server, core, west, start, inlet, east);
        chain(server, core, east, fork, out, lamp);
        chain(server, core, fork, gateA, gateB, enable);
        chain(server, core, out, outletA, outletB);

        String graph = program(start.id(), lamp.id(), enable.id(), gateA.id(), gateB.id(), outletA.id(), outletB.id());
        var store = WorkflowStore.get(server);
        flow = store.create(core.id(), OWNER);
        flow.draft = WorkflowGraph.read(graph);
        verify(flow.draft.publishIssues().isEmpty(), "compiled graph: " + flow.draft.publishIssues());
        var env = new WorkflowEnvironment(server, core.id(), OWNER);
        verify(flow.draft.nodes.stream().allMatch(node -> env.lock(node, flow.draft) == null), "fully connected live graph");
        flow.publish();
        store.setDirty();
        Files.writeString(Path.of(System.getProperty("astra.loop.root"), "ev-pipe-workshop.json"), graph, StandardCharsets.UTF_8);
    }

    private static String program(UUID trigger, UUID lamp, UUID press, UUID a, UUID b, UUID meterA, UUID meterB) {
        var g = new Program();
        g.node("start", "when_signal", -280, 0, "asset", trigger, "value", 1);
        g.node("markA", "set_variable", -60, 0, "name", "target_a");
        g.node("markB", "set_variable", 160, 0, "name", "target_b");
        g.node("selectA", "pipe_switch", 380, 0, "asset", a, "destination", b, "enabled", false);
        g.node("runPress", "emit_signal", 600, 0, "asset", press, "value", 15, "ticks", 1600);
        g.node("waitA", "wait_until", 820, 0, "timeout", 1200);
        g.node("selectB", "pipe_switch", 1040, 0, "asset", a, "destination", b, "enabled", true);
        g.node("waitB", "wait_until", 1260, 0, "timeout", 1200);
        g.node("closeB", "pipe_gate", 1480, 0, "asset", b, "enabled", false);
        g.node("stopPress", "emit_signal", 1700, 0, "asset", press, "value", 0, "ticks", 0);
        g.node("lamp", "emit_signal", 1920, 0, "asset", lamp, "value", 15, "ticks", 200);
        g.node("done", "notice", 2140, 0, "message", "批次完成 A × 4，B × 4");
        g.chain("start", "markA", "markB", "selectA", "runPress", "waitA", "selectB", "waitB", "closeB", "stopPress", "lamp", "done");
        g.node("safeA", "pipe_gate", 830, 570, "asset", a, "enabled", false);
        g.node("safeB", "pipe_gate", 1050, 570, "asset", b, "enabled", false);
        g.node("safePress", "emit_signal", 1270, 570, "asset", press, "value", 0, "ticks", 0);
        g.node("stop", "notice", 1490, 570, "message", "计量超时，检查原料、供电、连线和下游库存");
        g.chain("safeA", "safeB", "safePress", "stop");
        g.link("safeA", "failed", "safeB", "in");
        g.link("safeB", "failed", "safePress", "in");
        g.link("safePress", "failed", "stop", "in");
        g.link("waitA", "timeout", "safeA", "in");
        g.link("waitB", "timeout", "safeA", "in");
        for (String gate : List.of("selectA", "runPress", "selectB", "closeB", "stopPress", "lamp")) g.link(gate, "failed", "safeA", "in");
        g.meter("A", meterA, "target_a", 200);
        g.meter("B", meterB, "target_b", 390);
        return g.json.toString();
    }

    private static final class Program {
        final JsonObject json = new JsonObject();
        final JsonArray nodes = new JsonArray(), links = new JsonArray();

        Program() {
            json.addProperty("schema", 1);
            json.addProperty("name", "EV 耐压层板｜生产与质检");
            json.add("nodes", nodes);
            json.add("links", links);
        }

        void node(String id, String type, int x, int y, Object... fields) {
            var node = new JsonObject();
            node.addProperty("id", id);
            node.addProperty("type", type);
            node.addProperty("x", x);
            node.addProperty("y", y);
            var params = new JsonObject();
            for (int i = 0; i < fields.length; i += 2) {
                String name = (String) fields[i];
                Object value = fields[i + 1];
                if (value instanceof Number n) params.addProperty(name, n);
                else if (value instanceof Boolean b) params.addProperty(name, b);
                else params.addProperty(name, value.toString());
            }
            node.add("params", params);
            nodes.add(node);
        }

        void link(String source, String out, String target, String in) {
            var link = new JsonObject();
            Map.of("from", source, "out", out, "to", target, "in", in).forEach(link::addProperty);
            links.add(link);
        }

        void chain(String... names) {
            for (int i = 1; i < names.length; i++) link(names[i - 1], "next", names[i], "in");
        }

        void meter(String branch, UUID meter, String target, int y) {
            node("read" + branch, "pipe_metric", -280, y, "asset", meter, "metric", "accepted_out", "item", PRODUCT);
            node("add" + branch, "math", -60, y, "operator", "add", "value", 4);
            node("goal" + branch, "variable", 160, y, "name", target);
            node("check" + branch, "compare", 380, y, "operator", "at_least");
            link("read" + branch, "value", "add" + branch, "a");
            link("add" + branch, "value", "mark" + branch, "value");
            link("read" + branch, "value", "check" + branch, "a");
            link("goal" + branch, "value", "check" + branch, "b");
            link("check" + branch, "result", "wait" + branch, "condition");
        }
    }

    private static void queue(ServerLevel level, int now) {
        batch++;
        since = now;
        startAt = now + 60;
        stockFeed(level);
    }

    private static void stockFeed(ServerLevel level) {
        chest(level, PRESS.above(2)).setItem(0, new ItemStack(HvContent.TANK_PANEL.get(), 4));
        chest(level, PRESS.west().above()).setItem(0, ChemicalHelper.get(plate, GTMaterials.Titanium, 8));
        chest(level, PRESS.north().above()).setItem(0, ChemicalHelper.get(plate, GTMaterials.Polytetrafluoroethylene, 4));
    }

    private static void trigger(ServerLevel level) {
        var hit = new BlockHitResult(Vec3.atCenterOf(CONTROL), Direction.UP, CONTROL, false);
        level.getBlockState(CONTROL).use(level, operator, InteractionHand.MAIN_HAND, hit);
    }

    private static void stockTools(ServerLevel level) {
        put(level, TOOLS, Blocks.CHEST);
        var box = chest(level, TOOLS);
        box.setItem(0, new ItemStack(WorkflowFacilities.INSPECTOR.get()));
        box.setItem(1, new ItemStack(WorkflowFacilities.LINK.get()));
        box.setItem(2, new ItemStack(WorkflowFacilities.COIL.get(), 16));
        box.setItem(3, new ItemStack(WorkflowSignalPort.RELAY.get(), 8));
        box.setItem(4, new ItemStack(WorkflowFacilities.METER.get(), 8));
        box.setItem(5, new ItemStack(WorkflowFacilities.GATE.get(), 8));
        box.setItem(9, new ItemStack(HvContent.TANK_PANEL.get(), 12));
        box.setItem(10, ChemicalHelper.get(plate, GTMaterials.Titanium, 24));
        box.setItem(11, ChemicalHelper.get(plate, GTMaterials.Polytetrafluoroethylene, 12));
        var book = new ItemStack(Items.WRITTEN_BOOK);
        var tag = book.getOrCreateTag();
        tag.putString("title", "EV 管线车间");
        tag.putString("author", "Immersive Astra");
        var pages = new ListTag();
        for (String page : List.of("一轮消耗四块贮箱壁板、八块钛板和四块聚四氟乙烯板。把材料放进成型机上、西、北三侧的对应箱子。",
                "按下 101 / 82 / 107 的启动按钮。红石端口打开 GT 原生机器控制板。第一批四块送 A 生产库，第二批四块送 B 质检。",
                "先选 105 / 81 / 111 的遥测主控，再绑开始信号、覆盖板和中继。由绝缘线卷连接信号终端。物品走成型机东侧的锡管。",
                "查看两只成品箱和完成灯。在主控的任务工作流里可查看计量、互锁和超时关阀。箱中备用原料够再试三轮。")) {
            pages.add(StringTag.valueOf(Component.Serializer.toJson(Component.literal(page))));
        }
        tag.put("pages", pages);
        box.setItem(8, book);
    }

    private static void feed(ServerLevel level, BlockPos pos, Direction facing) {
        LoopFacility.hopper(level, pos, facing);
        put(level, pos.above(), Blocks.CHEST);
    }

    private static void label(ServerLevel level, BlockPos pos, String... text) {
        if (level.isEmptyBlock(pos.below())) support(level, pos.below());
        LoopFacility.sign(level, pos, text);
        if (level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.SignBlockEntity sign) {
            sign.setText(sign.getFrontText(), false);
            sign.setChanged();
        }
    }

    private static void support(ServerLevel level, BlockPos pos) { put(level, pos, Blocks.POLISHED_DEEPSLATE); }
    private static void put(ServerLevel level, BlockPos pos, Block block) { level.setBlockAndUpdate(pos, block.defaultBlockState()); }
    private static ChestBlockEntity chest(ServerLevel level, BlockPos pos) { return (ChestBlockEntity) level.getBlockEntity(pos); }
    private static WorkflowSignalPort.Port port(ServerLevel level, BlockPos pos) { return (WorkflowSignalPort.Port) level.getBlockEntity(pos); }
    private static IPipeNode<?, ?> pipe(ServerLevel level, BlockPos pos) { return (IPipeNode<?, ?>) level.getBlockEntity(pos); }

    private static WorkflowSignalPort.Port terminalBlock(ServerLevel level, BlockPos pos, Block block) {
        put(level, pos, block);
        block.setPlacedBy(level, pos, level.getBlockState(pos), operator, ItemStack.EMPTY);
        return port(level, pos);
    }

    private static SignalPipeCover cover(ServerLevel level, BlockPos pos, Direction side, boolean actuator) {
        var holder = pipe(level, pos).getCoverContainer();
        var id = WorkflowFacilities.id(actuator ? "pipe_signal_gate" : "pipe_signal_meter");
        var definition = GTRegistries.COVERS.get(id);
        var item = actuator ? WorkflowFacilities.GATE.get() : WorkflowFacilities.METER.get();
        verify(holder.placeCoverOnSide(side, new ItemStack(item), definition, operator), "attached GT cover " + pos);
        return (SignalPipeCover) holder.getCoverAtSide(side);
    }

    private static SignalLinks.Terminal end(TelemetryAssets.Registered core, SignalEndpoint device) {
        return new SignalLinks.Terminal(core, new SignalLinks.Anchor(device.id(), device.position()));
    }

    private static void chain(MinecraftServer server, TelemetryAssets.Registered core, SignalEndpoint origin,
                              SignalEndpoint... terminals) {
        for (var terminal : terminals) wire(server, end(core, origin), end(core, terminal));
    }

    private static void wire(MinecraftServer server, SignalLinks.Terminal from, SignalLinks.Terminal to) {
        String state = SignalLinks.get(server).connect(from, to);
        verify(state.equals("connected"), "connected " + from.anchor().pos() + " to " + to.anchor().pos() + " " + state);
    }

    private static int count(ServerLevel level, BlockPos pos) {
        var chest = chest(level, pos);
        int count = 0;
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            var stack = chest.getItem(slot);
            if (stack.is(AstraIndustryRecipes.PRESSURE_LAMINATE.get())) count += stack.getCount();
        }
        return count;
    }

    private static long read(SignalPipeCover cover, SignalPipeCover.Metric metric) { return cover.sample(metric, PRODUCT); }

    private static void verify(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
