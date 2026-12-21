package cn.minerealms.ImmersiveAstra.workflow;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.freight.LoopFacility;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenter;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.pipenet.IPipeNode;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.UUID;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.*;

@Mod.EventBusSubscriber(modid = IA.MODID)
public final class SignalFixture {
    private static final UUID OWNER = UUID.fromString("c552cc18-c146-4151-b3de-1d557fce41cb");
    private static final UUID OTHER = UUID.fromString("7ab67820-6252-4c41-b504-b44bb9fb7bdd");
    private static final BlockPos EV = LoopFacility.CORE, IV = new BlockPos(65, 81, 108);
    private static final BlockPos RELAY = EV.north(15), OUT = EV.north(31), BOUNDARY = IV.west(64),
            OVER = IV.west(65), RADIO = IV.north(60), FAR = IV.north(120);
    private static final BlockPos ENTRY = EV.north(9), GATE = ENTRY.east(), EXIT = GATE.east(), CHEST = EXIT.east();
    private static final BlockPos BRANCH = GATE.south(), SAMPLE_CHEST = BRANCH.south();
    private static final BlockPos FLUID = EV.north(10).east(4), CABLE = FLUID.east(4);
    private static int phase, next;
    private static WorkflowStore.Slot slot;

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        String stage = System.getProperty("astra.loop.stage", "");
        var server = event.getServer();
        int time = server.getTickCount();
        if (!stage.startsWith("signal") || event.phase != TickEvent.Phase.END || time < Math.max(45, next)) return;
        var level = server.overworld();
        try {
            if (stage.equals("signalresume")) {
                if (phase++ == 0) {
                    loadChunks(level);
                    next = time + 30;
                    return;
                }
                var ev = reference(level, EV);
                var iv = reference(level, IV);
                LoopFacility.form(SignalLinks.machine(level, ev));
                LoopFacility.form(SignalLinks.machine(level, iv));
                if (!SignalLinks.machine(level, ev).powered() || !SignalLinks.machine(level, iv).powered()) {
                    check(time < 300, "cores form after restart");
                    return;
                }
                var links = SignalLinks.get(server);
                var meter = (SignalPipeCover) pipe(level, ENTRY).getCoverContainer().getCoverAtSide(Direction.WEST);
                check(meter != null && meter.sample(SignalPipeCover.Metric.ACCEPTED_IN) == 2
                        && meter.sample(SignalPipeCover.Metric.ACCEPTED_IN, "minecraft:iron_ingot") == 2,
                        "meter and filtered total saved after restart");
                check(links.reachable(level, ev).contains(meter.id()), "wired binding and wire journal restored");
                check(links.reachable(level, iv).contains(port(level, FAR).id()), "radio membership restored");
                check(!pipe(level, GATE).isConnected(Direction.EAST), "gate starts closed after restart");
                freight(level, true);
                pass(server, "restart retained meter, bindings, cables and radio coverage");
                return;
            }
            if (phase == 0) {
                loadChunks(level);
                LoopFacility.build(level, player(server, level, OWNER));
                LoopLogistics.build(level);
                buildIv(level);
                place(level, RELAY, WorkflowSignalPort.RELAY.get(), OWNER);
                place(level, OUT, WorkflowSignalPort.PORT.get(), OWNER);
                place(level, BOUNDARY, WorkflowSignalPort.PORT.get(), OWNER);
                place(level, OVER, WorkflowSignalPort.PORT.get(), OWNER);
                place(level, RADIO, WorkflowSignalPort.RADIO.get(), OWNER);
                place(level, FAR, WorkflowSignalPort.PORT.get(), OWNER);
                phase++;
                next = time + 25;
                return;
            }
            var ev = reference(level, EV);
            var iv = reference(level, IV);
            var links = SignalLinks.get(server);
            if (phase == 1) {
                var evMachine = SignalLinks.machine(level, ev);
                var ivMachine = SignalLinks.machine(level, iv);
                LoopFacility.form(evMachine);
                LoopFacility.form(ivMachine);
                LoopLogistics.ready(level, ev);
                if (!evMachine.powered() || !ivMachine.powered()
                        || !WorkflowExtension.online(level, ev.id()).contains(WorkflowFacilities.Kind.SIGNALS)) {
                    check(time < 300, "both real centers and the EV signal annex are online");
                    return;
                }
                check(evMachine.workflowTier() == GTValues.EV && ivMachine.workflowTier() == GTValues.IV, "real EV and IV tiers");
                var output = port(level, OUT);
                output.switchMode();
                check(output.bind(ev, OWNER) && port(level, RELAY).bind(ev, OWNER), "bind EV");
                check(!output.bind(iv, OWNER) && !output.detach(OTHER), "exclusive owner and controller");
                check(!links.reachable(level, ev).contains(output.id()), "EV rejects unwired device");
                check(!links.reachable(level, iv).contains(output.id()), "overlap never enrolls a device");
                var a = terminal(level, ev, EV);
                var b = terminal(level, ev, RELAY);
                var c = terminal(level, ev, OUT);
                check(links.connect(a, c).equals("range"), "maximum span enforced");
                check(links.connect(a, b).equals("connected") && links.connect(b, c).equals("connected"), "connect via relay");
                check(links.connect(terminal(level, iv, IV), c).equals("different_network"), "reject cross-network cable");
                check(SignalLinks.terminal(level, OUT, OTHER, output) == null, "foreign player cannot select an endpoint");
                check(links.reachable(level, ev).contains(output.id()) && output.emit(UUID.randomUUID(), 15, 0), "EV sends over wire");
                check(links.cut(ev.id(), b.anchor(), c.anchor()), "cut selected cable");
                for (var pos : List.of(BOUNDARY, OVER, RADIO, FAR)) check(port(level, pos).bind(iv, OWNER), "bind IV " + pos);
                var radio = links.reachable(level, iv);
                check(radio.contains(port(level, BOUNDARY).id()) && !radio.contains(port(level, OVER).id()), "64-block boundary");
                check(radio.contains(port(level, FAR).id()), "wireless repeater extends range");
                check(port(level, RADIO).detach(OWNER) && !links.reachable(level, iv).contains(port(level, FAR).id()),
                        "relay removal drops remote endpoint");
                check(port(level, RADIO).bind(iv, OWNER) && links.reachable(level, iv).contains(port(level, FAR).id()),
                        "radio path restored");
                setupPipes(level, server, ev);
                phase++;
                next = time + 8;
                return;
            }
            var gate = (SignalPipeCover) pipe(level, GATE).getCoverContainer().getCoverAtSide(Direction.EAST);
            var meter = (SignalPipeCover) pipe(level, ENTRY).getCoverContainer().getCoverAtSide(Direction.WEST);
            var branch = (SignalPipeCover) pipe(level, GATE).getCoverContainer().getCoverAtSide(Direction.SOUTH);
            if (phase == 2) {
                check(port(level, OUT).output() == 0, "cut resets a latched redstone output");
                var fluidCover = (SignalPipeCover) pipe(level, FLUID).getCoverContainer().getCoverAtSide(Direction.WEST);
                var fluidHandler = level.getBlockEntity(FLUID).getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.WEST)
                        .orElseThrow(() -> new IllegalStateException("GT fluid inlet missing"));
                var water = new net.minecraftforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1);
                var simulation = net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE;
                var execution = net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
                check(fluidHandler.fill(water, simulation) == 1
                        && fluidCover.sample(SignalPipeCover.Metric.ACCEPTED_IN) == 0, "fluid simulation doesn't count");
                check(fluidHandler.fill(water, execution) == 1
                        && fluidCover.sample(SignalPipeCover.Metric.ACCEPTED_IN, "fluid:minecraft:water") == 1
                        && fluidCover.sample(SignalPipeCover.Metric.FLUID_STORED, "fluid:minecraft:water") == 1,
                        "GT fluid pipe committed and metered real water");
                check(!pipe(level, GATE).isConnected(Direction.EAST), "new gate defaults closed on the GT pipe");
                check(send(level, false) == 1, "closed pipe stopped real material");
                check(meter.sample(SignalPipeCover.Metric.ACCEPTED_IN) == 0, "rejected stack not counted");
                String graph = """
                        {"schema":1,"name":"Native pipe gate","nodes":[
                         {"id":"start","type":"manual","x":0,"y":0,"params":{}},
                         {"id":"gate","type":"pipe_gate","x":200,"y":0,"params":{"asset":"%s","enabled":true}},
                         {"id":"meter","type":"pipe_threshold","x":0,"y":150,"params":{"asset":"%s",
                          "metric":"accepted_in","item":"minecraft:iron_ingot","operator":"at_least","value":1}},
                         {"id":"branch","type":"pipe_switch","x":200,"y":150,"params":{"asset":"%s","destination":"%s","enabled":true}}],
                         "links":[{"from":"start","out":"next","to":"gate","in":"in"},
                          {"from":"meter","out":"next","to":"branch","in":"in"}]}
                        """.formatted(gate.id(), meter.id(), gate.id(), branch.id());
                java.nio.file.Files.writeString(java.nio.file.Path.of(System.getProperty("astra.loop.root"),
                        "signal-workflow.json"), graph);
                slot = WorkflowStore.get(server).create(ev.id(), OWNER);
                slot.draft = WorkflowGraph.read(graph);
                slot.publish(slot.owner, 0L);
                check(WorkflowProgram.manual(slot), "started real graph");
                WorkflowStore.get(server).setDirty();
                phase++;
                next = time + 30;
                return;
            }
            if (phase == 3) {
                check(pipe(level, GATE).isConnected(Direction.EAST), "graph opened native GT route");
                check(send(level, true) == 0, "open pipe allows simulation");
                check(meter.sample(SignalPipeCover.Metric.ACCEPTED_IN) == 0, "simulation not counted");
                check(send(level, false) == 0, "open pipe delivered material");
                check(((ChestBlockEntity)level.getBlockEntity(CHEST)).getItem(0).getCount() == 1, "actual chest received exactly one");
                check(meter.sample(SignalPipeCover.Metric.ACCEPTED_IN) == 1, "meter counted GT handler acceptance");
                var exitMeter = (SignalPipeCover) pipe(level, EXIT).getCoverContainer().getCoverAtSide(Direction.EAST);
                check(exitMeter.sample(SignalPipeCover.Metric.ACCEPTED_OUT, "minecraft:iron_ingot") == 1,
                        "outlet meter counted GT's real destination commit");
                check(meter.sample(SignalPipeCover.Metric.ACCEPTED_IN, "minecraft:iron_ingot") == 1
                        && meter.sample(SignalPipeCover.Metric.ACCEPTED_IN, "minecraft:gold_ingot") == 0
                        && meter.sample(SignalPipeCover.Metric.RATE_IN, "minecraft:iron_ingot") == 1,
                        "meter resolves actual item IDs and records the 20-tick count");
                check(links.snapshot(level, EV).getList("Wires", Tag.TAG_COMPOUND).size() == 4,
                        "wire snapshot contains valid spans only");
                phase++;
                next = time + 26;
                return;
            }
            if (phase == 4) {
                check(!pipe(level, GATE).isConnected(Direction.EAST) && pipe(level, GATE).isConnected(Direction.SOUTH),
                        "meter event and splitter graph disconnect A and connect B: " + slot.log);
                check(send(level, false) == 0, "input took the second path after switching");
                check(((ChestBlockEntity)level.getBlockEntity(CHEST)).getItem(0).getCount() == 1
                        && ((ChestBlockEntity)level.getBlockEntity(SAMPLE_CHEST)).getItem(0).getCount() == 1,
                        "native item routing invalidated the stale first path");
                var branchMeter = (SignalPipeCover) pipe(level, BRANCH).getCoverContainer().getCoverAtSide(Direction.SOUTH);
                check(branchMeter.sample(SignalPipeCover.Metric.ACCEPTED_OUT) == 1, "second outlet metered its own delivery");
                var relay = terminal(level, ev, RELAY);
                var endpoint = new SignalLinks.Anchor(branch.id(), GATE);
                check(links.cut(ev.id(), relay.anchor(), endpoint), "cut active branch's path at relay");
                phase++;
                next = time + 20;
                return;
            }
            check(!pipe(level, GATE).isConnected(Direction.EAST) && !pipe(level, GATE).isConnected(Direction.SOUTH)
                    && send(level, false) == 1, "disconnect closes native GT gate");
            freight(level, false);
            pass(server, "EV wires, IV coverage and relay, isolation, native GT item split, fluid fill and committed metering");
        } catch (Throwable error) {
            LogUtils.getLogger().error("ASTRA SIGNAL FAIL phase " + phase, error);
            server.halt(false);
            next = Integer.MAX_VALUE;
        }
    }

    private static void setupPipes(ServerLevel level, MinecraftServer server, TelemetryAssets.Registered core) {
        Block tin = Block.byItem(ChemicalHelper.get(pipeSmallItem, GTMaterials.Tin, 1).getItem());
        Block bronze = Block.byItem(ChemicalHelper.get(pipeSmallFluid, GTMaterials.Bronze, 1).getItem());
        Block cable = Block.byItem(ChemicalHelper.get(cableGtSingle, GTMaterials.Tin, 1).getItem());
        for (var pos : List.of(ENTRY, GATE, EXIT, BRANCH)) level.setBlockAndUpdate(pos, tin.defaultBlockState());
        for (var pos : List.of(CHEST, SAMPLE_CHEST)) level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(FLUID, bronze.defaultBlockState());
        level.setBlockAndUpdate(CABLE, cable.defaultBlockState());
        pipe(level, ENTRY).setConnection(Direction.EAST, true, false);
        pipe(level, GATE).setConnection(Direction.EAST, true, false);
        pipe(level, EXIT).setConnection(Direction.EAST, true, false);
        pipe(level, BRANCH).setConnection(Direction.SOUTH, true, false);
        var meter = cover(level, server, ENTRY, Direction.WEST, false);
        cover(level, server, EXIT, Direction.EAST, false);
        cover(level, server, BRANCH, Direction.SOUTH, false);
        var gate = cover(level, server, GATE, Direction.EAST, true);
        var branch = cover(level, server, GATE, Direction.SOUTH, true);
        var fluid = cover(level, server, FLUID, Direction.WEST, false);
        var eu = cover(level, server, CABLE, Direction.WEST, false);
        check(fluid.sample(SignalPipeCover.Metric.FLUID_STORED) == 0, "fluid cover reads native tanks");
        check(eu.sample(SignalPipeCover.Metric.PEAK_VOLTAGE) != null, "electrical cover reads native cable");
        check(meter.bind(core, OWNER) && gate.bind(core, OWNER) && branch.bind(core, OWNER), "GT covers bind to the controller");
        var links = SignalLinks.get(server);
        var relay = terminal(level, core, RELAY);
        for (var adapter : List.of(meter, gate, branch)) {
            check(links.connect(relay, new SignalLinks.Terminal(core,
                    new SignalLinks.Anchor(adapter.id(), adapter.position()))).equals("connected"), "wire GT cover");
        }
    }

    private static int send(ServerLevel level, boolean simulate) {
        return level.getBlockEntity(ENTRY).getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.WEST)
                .orElseThrow(() -> new IllegalStateException("GT inlet missing"))
                .insertItem(0, new ItemStack(Items.IRON_INGOT), simulate).getCount();
    }

    private static SignalPipeCover cover(ServerLevel level, MinecraftServer server, BlockPos pos, Direction side, boolean gate) {
        var holder = pipe(level, pos).getCoverContainer();
        var id = WorkflowFacilities.id(gate ? "pipe_signal_gate" : "pipe_signal_meter");
        var definition = GTRegistries.COVERS.get(id);
        check(definition != null && holder.placeCoverOnSide(side,
                new ItemStack(gate ? WorkflowFacilities.GATE.get() : WorkflowFacilities.METER.get()),
                definition, player(server, level, OWNER)), "install GT cover " + pos);
        return (SignalPipeCover) holder.getCoverAtSide(side);
    }

    private static void buildIv(ServerLevel level) throws Exception {
        String[][] shape = {{"TCCC", "TDSK", "TCLC"}, {"TCCC", "RRAR", "TCCC"}, {"TCCC", "TBEQ", "TCCC"}};
        for (int z = 0; z < shape.length; z++) for (int y = 0; y < shape[z].length; y++) {
            for (int x = 0; x < shape[z][y].length(); x++) {
                char part = shape[z][y].charAt(x);
                var block = switch (part) {
                    case 'S' -> LoopFacility.block("immersiveastra:telemetry_core");
                    case 'K' -> LoopFacility.block("immersiveastra:telemetry_processor_iv");
                    case 'T' -> TelemetryCenter.extensionCasing(GTValues.IV);
                    case 'A' -> Blocks.AIR;
                    case 'D' -> TelemetryCenter.DESK.get();
                    case 'R' -> TelemetryCenter.RACK.get();
                    case 'L' -> TelemetryCenter.LIGHT.get();
                    case 'E' -> GTMachines.ENERGY_INPUT_HATCH[GTValues.IV].getBlock();
                    default -> TelemetryCenter.SHELL.get();
                };
                var pos = IV.offset(x - 2, y - 1, z);
                level.setBlockAndUpdate(pos, block.defaultBlockState());
                var machine = MetaMachine.getMachine(level, pos);
                if (machine != null) LoopFacility.facing(machine, part == 'E' ? Direction.SOUTH : Direction.NORTH);
            }
        }
        LoopFacility.energy(level, IV.south(3), Direction.NORTH, GTValues.IV, 1);
        LoopFacility.claim(level, IV, player(level.getServer(), level, OWNER));
    }

    private static void freight(ServerLevel level, boolean resume) {
        var manager = level.getServer().getRecipeManager();
        for (String color : List.of("red", "green")) {
            var old = WorkflowFacilities.id("freight_" + color + "_signal_wire");
            check(!net.minecraftforge.registries.ForgeRegistries.BLOCKS.containsKey(old)
                    && !net.minecraftforge.registries.ForgeRegistries.ITEMS.containsKey(old),
                    "removed logistics wire registration " + color);
            check(manager.byKey(WorkflowFacilities.id("assembler/freight/" + color + "_signal_wire")).isEmpty(),
                    "obsolete wire recipe " + color);
        }
        for (String recipe : List.of("coil", "wire_relay"))
            check(manager.byKey(WorkflowFacilities.id("assembler/workflow/" + recipe)).isPresent(), "recipe " + recipe);
        var source = new BlockPos(400, 95, 400);
        var post = source.east(20);
        var processor = post.east(20);
        var target = processor.east(12);
        for (var pos : List.of(source, post, processor, target)) level.getChunkAt(pos);
        var links = SignalLinks.get(level.getServer());
        if (!resume) {
            place(level, source, cn.minerealms.ImmersiveAstra.freight.FreightBlocks.SEND.get(), OWNER);
            place(level, post, WorkflowSignalPort.RELAY.get(), OWNER);
            place(level, processor, cn.minerealms.ImmersiveAstra.freight.FreightBlocks.PROCESSOR.get(), OWNER);
            place(level, target, cn.minerealms.ImmersiveAstra.freight.FreightBlocks.RECEIVE.get(), OWNER);
            cn.minerealms.ImmersiveAstra.freight.ElevatorFreightRegression.configureGate(level, processor);
            var a = SignalLinks.terminal(level, source, OWNER, null);
            var b = SignalLinks.terminal(level, post, OWNER, port(level, post));
            var c = SignalLinks.terminal(level, processor, OWNER, null);
            var d = SignalLinks.terminal(level, target, OWNER, null);
            check(SignalLinks.terminal(level, source, OTHER, null) == null, "foreign socket");
            check(links.connect(a, c).equals("range"), "reject overlong freight span");
            check(links.connect(a, b).equals("connected") && links.connect(b, c).equals("connected")
                    && links.connect(c, d).equals("connected"), "freight spans");
            check(links.connect(b, a).equals("exists"), "duplicate reversed span");
        }
        check(links.snapshot(level, source).getList("Wires", Tag.TAG_COMPOUND).size() == 3,
                "three live freight spans in server snapshot");
        check(port(level, post).connected(), "freight terminal online");
        var read = new java.util.HashSet<BlockPos>();
        check(FreightWiring.trace(level, processor, OWNER, true, read::add, ignored -> {})
                && read.equals(java.util.Set.of(source)), "only the measurement bus is upstream");
        check(cn.minerealms.ImmersiveAstra.freight.ElevatorFreightRegression.permits(level, target, OWNER),
                "live zero satisfies BELOW");
        if (resume) {
            level.removeBlock(post, false);
            place(level, post, WorkflowSignalPort.RELAY.get(), OWNER);
            check(links.snapshot(level, source).getList("Wires", Tag.TAG_COMPOUND).size() == 1,
                    "rebuilt terminal cannot inherit old connections");
            check(!cn.minerealms.ImmersiveAstra.freight.ElevatorFreightRegression.permits(level, target, OWNER),
                    "broken signal cannot satisfy BELOW");
        }
        LogUtils.getLogger().info("ASTRA FREIGHT WIRING PASS registries, recipes, posts, snapshots, owner, range, resume={}", resume);
    }

    private static void loadChunks(ServerLevel level) {
        for (var pos : List.of(EV, IV, RELAY, OUT, BOUNDARY, OVER, RADIO, FAR, ENTRY, GATE, EXIT, CHEST, FLUID, CABLE,
                BRANCH, SAMPLE_CHEST, EV.east(20))) {
            var chunk = level.getChunkAt(pos).getPos();
            level.setChunkForced(chunk.x, chunk.z, true);
        }
    }

    private static void place(ServerLevel level, BlockPos pos, Block block, UUID owner) {
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        block.setPlacedBy(level, pos, level.getBlockState(pos), player(level.getServer(), level, owner), ItemStack.EMPTY);
    }

    private static ServerPlayer player(MinecraftServer server, ServerLevel level, UUID id) {
        return new ServerPlayer(server, level, new GameProfile(id, "SignalTester"));
    }

    private static TelemetryAssets.Registered reference(ServerLevel level, BlockPos pos) {
        var ref = TelemetryAssets.get(level.getServer()).registered(level, pos);
        check(ref != null, "registered control center at " + pos);
        return ref;
    }

    private static SignalLinks.Terminal terminal(ServerLevel level, TelemetryAssets.Registered ref, BlockPos pos) {
        var endpoint = level.getBlockEntity(pos) instanceof SignalEndpoint device ? device : null;
        var terminal = SignalLinks.terminal(level, pos, ref.owner(), endpoint);
        check(terminal != null, "live terminal at " + pos);
        return terminal;
    }

    private static WorkflowSignalPort.Port port(ServerLevel level, BlockPos pos) {
        return (WorkflowSignalPort.Port) level.getBlockEntity(pos);
    }

    private static IPipeNode<?, ?> pipe(ServerLevel level, BlockPos pos) {
        check(level.getBlockEntity(pos) instanceof IPipeNode<?, ?>, "native GT pipe at " + pos);
        return (IPipeNode<?, ?>) level.getBlockEntity(pos);
    }

    private static void pass(MinecraftServer server, String details) {
        LogUtils.getLogger().info("ASTRA SIGNAL PASS " + details);
        next = Integer.MAX_VALUE;
        server.halt(false);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
}
