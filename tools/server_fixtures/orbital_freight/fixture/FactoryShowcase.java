package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes;
import cn.minerealms.ImmersiveAstra.hv.HvContent;
import cn.minerealms.ImmersiveAstra.hv.HvEntities;
import cn.minerealms.ImmersiveAstra.hv.HvMissionPurpose;
import cn.minerealms.ImmersiveAstra.hv.gt.HvGroundMachine;
import cn.minerealms.ImmersiveAstra.lunar.LunarContent;
import cn.minerealms.ImmersiveAstra.station.LoopStation;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenter;
import cn.minerealms.ImmersiveAstra.workflow.FactoryShowcaseProgram;
import cn.minerealms.ImmersiveAstra.workflow.LoopLogistics;
import cn.minerealms.ImmersiveAstra.workflow.WorkflowFacilities;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class FactoryShowcase {
    private static final UUID OWNER = UUID.nameUUIDFromBytes("OfflinePlayer:Dev".getBytes(StandardCharsets.UTF_8));
    private static final BlockPos PRESS_A = new BlockPos(118, 82, 120);
    private static final BlockPos PRESS_B = new BlockPos(113, 82, 122);
    private static final BlockPos PAD = new BlockPos(128, 81, 128);
    private static final BlockPos DISPATCH = new BlockPos(121, 81, 120);
    private static final BlockPos DOCK = new BlockPos(147, 81, 114);
    private static final BlockPos PRODUCT = new BlockPos(153, 79, 115);
    private static final BlockPos SAMPLES = PRODUCT.east(4);
    private static final BlockPos LAMP = new BlockPos(155, 82, 115);
    private static final BlockPos PAUSE_SIGNAL = new BlockPos(109, 81, 116);
    private static final BlockPos LEVER = PAUSE_SIGNAL.west();
    private static final BlockPos ORBIT_RACK = new BlockPos(36869, 129, 36885);

    private static final FreightFilter LAMINATE = FreightFilter.parse("immersiveastra:pressure_laminate");
    private static final FreightFilter PANEL = FreightFilter.parse("immersiveastra:orbital_thermal_panel");
    private static UUID center;
    private static FreightPort pressA, pressB, dispatch, factoryInput;
    private static FreightData.Route up, down;
    private static FreightFilter copper, aluminium;
    private static long startingUp, startingDown;
    private static int products, samples, began;
    private static boolean didSetup, released, sawLamp, finished;

    private FactoryShowcase() {}

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (!"showcase".equals(System.getProperty("astra.loop.stage")) || event.phase != TickEvent.Phase.END
                || event.getServer().getTickCount() < 45 || finished) return;
        var server = event.getServer();
        var ground = server.overworld();
        int tick = server.getTickCount();
        try {
            if (!didSetup) {
                setup(server, ground);
                didSetup = true;
                return;
            }
            if (!released) {
                check(up.delivered == startingUp && dispatch.count(LAMINATE) == 0
                        && !up.status.equals("requested") && !up.status.equals("reserved"),
                        "service lever held automatic dispatch");
                if (pressA.count(LAMINATE) >= 4 && pressB.count(LAMINATE) >= 4
                        && factoryInput.count(copper) >= 8 && factoryInput.count(aluminium) >= 8) {
                    var lever = ground.getBlockState(LEVER);
                    ((LeverBlock) lever.getBlock()).pull(lever, ground, LEVER);
                    released = true;
                    began = tick;
                    LogUtils.getLogger().info("FACTORY READY two physical presses and both orbital feeders supplied stock");
                }
                check(tick < 2400, "waiting for physical presses or orbital raw materials");
                return;
            }
            int production = count(ground, PRODUCT);
            int qa = count(ground, SAMPLES);
            sawLamp |= ground.getBlockState(LAMP).getValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT);
            if (tick % 200 == 0) {
                var pad = (HvGroundMachine) MetaMachine.getMachine(ground, PAD);
                var ship = pad.craft();
                String resources = ship == null ? "-" : ship.fuelLoaded() + "/" + ship.oxygenLoaded() + "/" + ship.batteryLoaded();
                LogUtils.getLogger().info("FACTORY t={} up={} down={} production={} qa={} copper={} aluminium={} fuel/LOX/EU={} programs={}",
                        tick, up.status, down.status, production - products, qa - samples,
                        factoryInput.count(copper), factoryInput.count(aluminium), resources, FactoryShowcaseProgram.status(server, center));
            }
            if (up.delivered >= startingUp + 2 && down.delivered == startingDown + 4
                    && production == products + 3 && qa == samples + 1 && sawLamp
                    && FactoryShowcaseProgram.sorted(server, center) == 1
                    && !up.status.equals("paused") && !up.status.equals("delivered")) {
                check(server.getPlayerList().getPlayers().isEmpty(), "the showcase ran entirely unattended");
                finished = true;
                LogUtils.getLogger().info("FACTORY SHOWCASE PASS automatic 2 laminates → 4 panels → 3 production + 1 QA;"
                        + " physical lamp lit and next uplink automatically queued; ground={} orbit={}",
                        LoopFacility.CORE, ORBIT_RACK);
                server.halt(false);
            }
            check(tick - began < 17_000, "showcase did not complete: " + FactoryShowcaseProgram.status(server, center));
        } catch (Throwable error) {
            finished = true;
            LogUtils.getLogger().error("FACTORY SHOWCASE FAIL " + (center == null ? "" : FactoryShowcaseProgram.status(server, center)), error);
            server.halt(false);
        }
    }

    private static void setup(MinecraftServer server, ServerLevel ground) throws Exception {
        var core = TelemetryAssets.get(server).registered(ground, LoopFacility.CORE);
        check(core != null && core.owner().equals(OWNER), "original showcase core and owner");
        center = core.id();
        var operator = new ServerPlayer(server, ground, new GameProfile(OWNER, "Dev"));
        var ledger = FreightData.get(server);
        var station = StationData.get(server).all().stream().filter(s -> s.owner.equals(OWNER) && !s.isElevator())
                .findFirst().orElseThrow();
        var orbit = server.getLevel(StationService.host(server));
        LoopStation.loadChunks(orbit, station);
        StationService.keepForWorkflow(server, station);
        var layout = LoopStation.existing(station);
        var orbitReceive = existing(ledger, orbit, layout.receive());
        var orbitSend = existing(ledger, orbit, layout.send());
        var groundReceive = existing(ledger, ground, DOCK.south());
        dispatch = existing(ledger, ground, DISPATCH);
        var production = existing(ledger, ground, PRODUCT.above(2));
        var factoryOutput = existing(ledger, orbit, layout.output());
        factoryInput = existing(ledger, orbit, layout.input());
        up = ledger.route(orbitReceive.id);
        down = ledger.route(groundReceive.id);
        check(up != null && down != null && !up.enabled && !down.enabled, "exclusive, workflow-driven routes");
        startingUp = up.delivered;
        startingDown = down.delivered;

        for (int x = 107; x <= 123; x++) for (int z = 117; z <= 126; z++) {
            ground.setBlockAndUpdate(new BlockPos(x, 80, z), Blocks.SMOOTH_STONE.defaultBlockState());
        }
        // Keep the existing machine hangars and their service openings intact.
        pressA = existing(ledger, ground, PRESS_A.below().east());
        pressB = publicBus(ground, PRESS_B.below().east(), true);
        var archive = chest(ground, new BlockPos(108, 81, 119));
        archive.setItem(0, archive(pressA, LAMINATE));
        archive.setItem(1, archive(factoryOutput, PANEL));
        var historical = (ChestBlockEntity) ground.getBlockEntity(PRODUCT);
        for (int slot = 0; slot < historical.getContainerSize(); slot++) {
            var stack = historical.removeItemNoUpdate(slot);
            if (!stack.isEmpty()) archive.setItem(2 + slot, stack);
        }
        historical.setChanged();

        makePress(ground, PRESS_A);
        makePress(ground, PRESS_B);
        var samplesPort = publicBus(ground, SAMPLES.above(2), false);
        LoopFacility.hopper(ground, SAMPLES.above(), Direction.DOWN);
        chest(ground, SAMPLES);
        products = count(ground, PRODUCT);
        samples = count(ground, SAMPLES);
        sign(ground, PRESS_A.north(3), "A 线｜EV 成型", "三格原料箱", "漏斗 → 公开总线", "耐压层板优先供货");
        sign(ground, PRESS_B.north(3), "B 线｜EV 成型", "并行生产层板", "A 线不足时补位");
        sign(ground, PRODUCT.above(2).north(2), "成品出口", "每批三块热控板", "漏斗 → 生产库");
        sign(ground, SAMPLES.above(2).north(2), "质检出口", "每批保留一块", "信号灯亮 15 秒");

        var copperPlate = ChemicalHelper.get(plate, GTMaterials.Copper, 64);
        var aluminiumPlate = ChemicalHelper.get(plate, GTMaterials.Aluminium, 64);
        String copperItem = ForgeRegistries.ITEMS.getKey(copperPlate.getItem()).toString();
        String aluminiumItem = ForgeRegistries.ITEMS.getKey(aluminiumPlate.getItem()).toString();
        copper = FreightFilter.parse(copperItem);
        aluminium = FreightFilter.parse(aluminiumItem);
        var copperPort = orbitalFeed(orbit, ORBIT_RACK, copperPlate, "铜板备料");
        var aluminiumPort = orbitalFeed(orbit, ORBIT_RACK.east(3), aluminiumPlate, "铝板备料");

        var pausePort = FactoryShowcaseProgram.installSignal(ground, PAUSE_SIGNAL, operator, core, false);
        ground.setBlockAndUpdate(LEVER.below(), Blocks.SMOOTH_STONE.defaultBlockState());
        ground.setBlockAndUpdate(LEVER, Blocks.LEVER.defaultBlockState()
                .setValue(LeverBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR)
                .setValue(LeverBlock.POWERED, true));
        var completePort = FactoryShowcaseProgram.installSignal(ground, LAMP.below(), operator, core, true);
        ground.setBlockAndUpdate(LAMP, Blocks.REDSTONE_LAMP.defaultBlockState());
        sign(ground, LEVER.north(), "调度维护开关", "开 = 停止新任务", "关 = 自动派单", "在途任务继续执行");
        sign(ground, new BlockPos(109, 81, 109), "工厂示范", "遥测主控 105/81/111", "01 调度 02 备料", "03 地面分拣");
        putTools(ground);

        var pad = (HvGroundMachine) MetaMachine.getMachine(ground, PAD);
        LoopFacility.form(pad);
        check(pad.isFormed(), "LP-2 is formed and available");
        var power = pad.energy().getPos();
        pad.onStructureInvalid();
        ground.setBlockAndUpdate(power, GTMachines.ENERGY_INPUT_HATCH[GTValues.IV].getBlock().defaultBlockState());
        LoopFacility.facing(MetaMachine.getMachine(ground, power), Direction.NORTH);
        LoopFacility.form(pad);
        check(pad.isFormed(), "LP-2 is formed with the IV charging hatch");
        LoopFacility.energy(ground, power.north(), Direction.SOUTH, GTValues.IV, 2);
        LoopFacility.tank(ground, pad.fluid(0).getPos().north(), Direction.SOUTH, "gtceu:light_fuel");
        LoopFacility.tank(ground, pad.fluid(1).getPos().north(), Direction.SOUTH, "gtceu:liquid_oxygen");
        LoopFacility.energy(ground, DOCK.east(2).north(), Direction.SOUTH, GTValues.HV, 2);
        var kits = new ItemStack(LunarContent.C20_KIT.get(), 12);
        for (int slot = 0; slot < pad.input().getInventory().getSlots() && !kits.isEmpty(); slot++) {
            kits = pad.input().getInventory().insertItemInternal(slot, kits, false);
        }
        check(kits.isEmpty(), "stocked the launch pad with physical C-20 kits");
        check(LoopLogistics.ready(ground, core), "flight and logistics extensions are online");
        LoopFacility.form((cn.minerealms.ImmersiveAstra.station.StationIndustrialBay) MetaMachine.getMachine(orbit, layout.controller()));
        check(((cn.minerealms.ImmersiveAstra.station.StationIndustrialBay) MetaMachine.getMachine(orbit, layout.controller())).isFormed(),
                "the extra stations leave the protected bay formed");

        FactoryShowcaseProgram.install(server, core, new FactoryShowcaseProgram.Network(station.id, view(ledger, pressA),
                view(ledger, pressB), view(ledger, dispatch), view(ledger, orbitReceive), view(ledger, copperPort),
                view(ledger, aluminiumPort), view(ledger, factoryInput), view(ledger, factoryOutput), view(ledger, orbitSend),
                view(ledger, groundReceive), view(ledger, production), view(ledger, samplesPort), copperItem, aluminiumItem,
                pausePort, completePort), Path.of(System.getProperty("astra.loop.root"), "workflows"));
        ground.setDefaultSpawnPos(new BlockPos(108, 81, 108), 45);
        server.setDefaultGameType(GameType.CREATIVE);
        HvEntities.flightSteps = rocket -> rocket.missionPurpose() == HvMissionPurpose.FREIGHT ? 96 : 1;
        ledger.setDirty();
    }

    private static void makePress(ServerLevel level, BlockPos pos) throws Exception {
        if (!(MetaMachine.getMachine(level, pos) instanceof SimpleTieredMachine)) {
            level.setBlockAndUpdate(pos, GTMachines.FORMING_PRESS[GTValues.EV].getBlock().defaultBlockState());
        }
        var machine = (SimpleTieredMachine) MetaMachine.getMachine(level, pos);
        machine.setFrontFacing(Direction.NORTH);
        machine.setOutputFacingItems(Direction.DOWN);
        machine.setAutoOutputItems(true);
        LoopFacility.energy(level, pos.south(), Direction.NORTH, GTValues.EV, 1);
        LoopFacility.hopper(level, pos.below(), Direction.EAST);
        feed(level, pos.above(), Direction.DOWN, new ItemStack(HvContent.TANK_PANEL.get(), 16));
        feed(level, pos.west(), Direction.EAST, ChemicalHelper.get(plate, GTMaterials.Titanium, 32));
        feed(level, pos.east(), Direction.WEST, ChemicalHelper.get(plate, GTMaterials.Polytetrafluoroethylene, 16));
    }

    private static FreightPort orbitalFeed(ServerLevel orbit, BlockPos pos,
                                            ItemStack material, String title) {
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            BlockPos tile = pos.offset(x, -1, z);
            if (orbit.isEmptyBlock(tile)) orbit.setBlockAndUpdate(tile, Blocks.SMOOTH_STONE.defaultBlockState());
        }
        var port = publicBus(orbit, pos, true);
        feed(orbit, pos.above(), Direction.DOWN, material);
        sign(orbit, pos.north(), title, "箱 → 漏斗 → 公开仓", "自动补至八块");
        return port;
    }

    private static void feed(ServerLevel level, BlockPos hopper, Direction facing, ItemStack load) {
        LoopFacility.hopper(level, hopper, facing);
        chest(level, hopper.above()).setItem(0, load);
    }

    private static ChestBlockEntity chest(ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
        return (ChestBlockEntity) level.getBlockEntity(pos);
    }

    private static void sign(ServerLevel level, BlockPos pos, String... lines) {
        if (level.isEmptyBlock(pos.below())) level.setBlockAndUpdate(pos.below(), Blocks.SMOOTH_STONE.defaultBlockState());
        LoopFacility.sign(level, pos, lines);
    }

    private static void putTools(ServerLevel ground) {
        var tools = chest(ground, new BlockPos(108, 81, 107));
        tools.setItem(0, new ItemStack(WorkflowFacilities.INSPECTOR.get()));
        tools.setItem(1, new ItemStack(WorkflowFacilities.LINK.get()));
        tools.setItem(2, new ItemStack(TelemetryCenter.PAD.get()));
        var book = new ItemStack(Items.WRITTEN_BOOK);
        var pages = new ListTag();
        for (String text : List.of(
                "轨道工厂自动化示范\n\n右键遥测主控打开工作流。三个程序都已经启动，由定时节点驱动。",
                "地面 105 / 81 / 111 遥测主控\n\n118 / 82 / 120 A 成型线\n113 / 82 / 122 B 备用线\n108 / 81 / 116 维护开关",
                "轨道材料站\n\ngcyr:overworld_orbit\n36869 / 129 / 36885 铜板仓\n36872 / 129 / 36885 铝板仓",
                "返航站 147 / 81 / 114\n\n153 / 79 / 115 生产库\n157 / 79 / 115 质检箱\n每批三块入库，一块留样。灯亮代表该批分拣完成。")) {
            pages.add(StringTag.valueOf(Component.Serializer.toJson(Component.literal(text))));
        }
        CompoundTag bookTag = book.getOrCreateTag();
        bookTag.put("pages", pages);
        bookTag.putString("title", "轨道工厂操作手册");
        bookTag.putString("author", "MineRealms");
        tools.setItem(3, book);
        sign(ground, new BlockPos(107, 81, 107), "巡检器与手册", "从这个箱子取用");
    }

    private static FreightPort existing(FreightData freight, ServerLevel level, BlockPos pos) {
        level.getChunk(pos);
        var result = freight.port(new FreightAddress(level, pos));
        check(result != null && result.present, "warehouse present " + level.dimension().location() + " " + pos);
        return result;
    }

    private static FreightPort publicBus(ServerLevel level, BlockPos pos, boolean sending) {
        level.getChunk(pos);
        level.setBlockAndUpdate(pos, (sending ? FreightBlocks.SEND : FreightBlocks.RECEIVE).get().defaultBlockState());
        var tile = (FreightPortBlockEntity) level.getBlockEntity(pos);
        tile.claim(OWNER);
        var freight = FreightData.get(level.getServer());
        check(freight.bindBus(level, pos, OWNER, center, true).changed(), "public buffer at " + pos);
        return existing(freight, level, pos);
    }

    private static FreightData.BusView view(FreightData ledger, FreightPort port) {
        return ledger.workflowBuses(center).stream().filter(v -> v.id().equals(port.id)).findFirst().orElseThrow();
    }

    private static ItemStack archive(FreightPort port, FreightFilter material) {
        var selected = port.select(material, 64);
        if (selected.isEmpty()) return ItemStack.EMPTY;
        check(selected.size() == 1, "archive starting contents");
        port.take(selected);
        return selected.get(0);
    }

    private static int count(ServerLevel level, BlockPos pos) {
        var inventory = (ChestBlockEntity) level.getBlockEntity(pos);
        int total = 0;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (PANEL.matches(stack)) total += stack.getCount();
        }
        return total;
    }

    private static void check(boolean success, String context) {
        if (!success) throw new IllegalStateException(context);
    }
}
