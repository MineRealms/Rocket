package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes;
import cn.minerealms.ImmersiveAstra.hv.HvContent;
import cn.minerealms.ImmersiveAstra.hv.HvEntities;
import cn.minerealms.ImmersiveAstra.hv.HvMissionPurpose;
import cn.minerealms.ImmersiveAstra.hv.HvProgramData;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.hv.gt.HvGroundMachine;
import cn.minerealms.ImmersiveAstra.lunar.LunarContent;
import cn.minerealms.ImmersiveAstra.station.LoopStation;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationBerths;
import cn.minerealms.ImmersiveAstra.station.StationService;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import cn.minerealms.ImmersiveAstra.workflow.LoopLogistics;
import cn.minerealms.ImmersiveAstra.workflow.OrbitalLoopProgram;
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
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.UUID;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;

@Mod.EventBusSubscriber(modid=IA.MODID)
public final class OrbitalLoopFixture {
    private static final UUID OWNER = UUID.nameUUIDFromBytes("OfflinePlayer:Dev".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    private static final BlockPos PAD = new BlockPos(128,81,128);
    private static final BlockPos REFIT = new BlockPos(135, 81, 118);
    private static final BlockPos PRESS = new BlockPos(118,82,120);
    private static boolean supplyDemo() {return "supplydemo".equals(System.getProperty("astra.loop.stage"));}

    static boolean heavy() { return System.getProperty("astra.loop.stage", "").startsWith("heavy"); }
    private static boolean c20Refit() { return "c20refit".equals(System.getProperty("astra.loop.stage")); }

    private static final BlockPos SEND = new BlockPos(119,81,120);
    private static final BlockPos RECEIVE = new BlockPos(122,82,120);
    private static final BlockPos DOCK = new BlockPos(147,81,114);
    private static final BlockPos DOCK_POWER = DOCK.east(heavy() ? 3 : 2);
    private static final BlockPos FLUID_SUPPLY = new BlockPos(104, 81, 120);
    private static final BlockPos FLUID_CUSTODY = FLUID_SUPPLY.east();
    private static int dockWait, readyTicks, faultStep;
    private static UUID faultRequest, refitRequest;
    private static int refitStep;
    private static final UUID H1_OCCUPANT = UUID.randomUUID();
    private static int contentionTicks;
    private static int custodyRestartStage, swapTick, batchProgress;
    private static boolean sawReserve, sawCancel, sawFailedUnload, sawReturn;
    private static long expiryAt;
    private static final FreightFilter LAMINATE = FreightFilter.parse("immersiveastra:pressure_laminate");
    private static final FreightFilter PANEL = FreightFilter.parse("immersiveastra:orbital_thermal_panel");
    private static final UUID FLUID_HANDOFF = UUID.nameUUIDFromBytes(
            "custody-fixture/transfer-water".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    private static boolean built, prepared, finished, observedOrbitInventory, observedProduction;
    private static ServerLevel orbit;
    private static StationData.Station station;
    private static LoopStation.Installation installation;
    private static FreightPort groundSend, groundReceive, orbitSend, orbitReceive;
    private static FreightPort publicSupply, publicPickup, factoryInput, factoryOutput;
    private static FreightData.Route up, down;
    private static UUID center;
    private static final HashSet<UUID> flown = new HashSet<>();
    private static final HashSet<String> stateTransitions = new HashSet<>();

    @SubscribeEvent public static void resetAbortedPowerCheck(net.minecraftforge.event.server.ServerStartedEvent event) {
        if (!"resume".equals(System.getProperty("astra.loop.stage"))) return;
        var level=event.getServer().overworld();
        level.getChunk(DOCK_POWER);
        var hatch=(com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine)MetaMachine.getMachine(level,DOCK_POWER);
        long previous=hatch.energyContainer.getEnergyStored();
        hatch.energyContainer.removeEnergy(previous);
        LogUtils.getLogger().info("ORBITAL_LOOP RESTORED dockPriorTestEnergy={} cleared before starting native supply",previous);
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        String stage = System.getProperty("astra.loop.stage");
        if (stage == null || stage.startsWith("s50") || stage.startsWith("commissioning")
                || stage.equals("showcase") || stage.equals("pipeworkshop") || stage.equals("hatches")
                || stage.equals("elevatorcrew") || stage.equals("auditfixes") || stage.startsWith("signal")
                || finished || event.phase != TickEvent.Phase.END || event.getServer().getTickCount()<45) return;
        var server = event.getServer();
        var ground = server.overworld();
        try {
            if (stage.equals("custodyresume")) {
                verifyCustodyResume(server, ground);
                return;
            }
            if (!built) {
                if (stage.equals("heavyresume")) {
                    restoreHeavy(server, ground);
                    prepared = true;
                } else if (stage.equals("resume")) {
                    restore(server,ground);
                    prepared=true;
                } else {
                    build(server,ground);
                }
                built = true;
                return;
            }
            var pad = (HvGroundMachine) MetaMachine.getMachine(ground,PAD);
            LoopFacility.form(pad);
            LoopFacility.form(LoopFacility.center(ground));
            var registered = TelemetryAssets.get(server).registered(ground,LoopFacility.CORE);
            if (dedicatedDock()) LoopFacility.form((ReturnDockMachine) MetaMachine.getMachine(ground,DOCK));
            boolean annexes = registered != null && LoopLogistics.ready(ground,registered);
            if (!pad.isFormed() || !LoopFacility.center(ground).powered() || !annexes || dedicatedDock() && !((ReturnDockMachine) MetaMachine.getMachine(ground,DOCK)).isFormed()) {
                if (server.getTickCount()%60 == 0) {
                    var dock = dedicatedDock() ? (ReturnDockMachine) MetaMachine.getMachine(ground, DOCK) : null;
                    LogUtils.getLogger().info("ORBITAL_LOOP FORM pad={} padMismatch={} center={} centerMismatch={} annexes={} dockMismatch={}",
                        pad.isFormed(),pad.getMultiblockState().error,LoopFacility.center(ground).powered(),
                        LoopFacility.center(ground).getMultiblockState().error,annexes,
                        dock == null ? "-" : dock.getMultiblockState().error);
                }
                check(server.getTickCount()<300,"ground multiblocks did not come online");
                return;
            }
            if (!prepared) {
                center = registered.id();
                prepare(server,ground,pad,stage);
                prepared = true;
            }
            if ("ready".equals(stage)) {
                if (++readyTicks >= 40) {
                    check(pad.energy().energyContainer.getEnergyStored()>0,"ready launch hatch receiving physical EU");
                    check(pad.fluid(0).tank.getFluidInTank(0).getAmount()>0,"ready launch hatch receiving actual fuel");
                    check(pad.fluid(1).tank.getFluidInTank(0).getAmount()>0,"ready launch hatch receiving actual liquid oxygen");
                    var hatch = (com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine) MetaMachine.getMachine(ground,DOCK_POWER);
                    check(hatch.energyContainer.getEnergyStored()>0,"ready recovery hatch receiving physical EU");
                    finish(server,"initialized and awaiting manual start");
                }
                return;
            }
            if (stage.equals("faults")) {
                testDispatchFaults(server, pad);
                return;
            }
            LoopPad.power(pad);
            if (stage.equals("heavycontention") && contentionTicks < 40) {
                var berths = StationBerths.get(server);
                var port = StationBerths.Port.H1;
                var claim = berths.claim(station.id, port);
                check(claim != null && claim.moored() && claim.ship().equals(H1_OCCUPANT), "H1 occupancy preserved");
                check(up.delivered == 0 && orbitReceive.count(LAMINATE) == 0, "no early handoff");
                var craft = pad.craft();
                if (craft != null && craft.loaded() && "carrier_busy".equals(up.status)) {
                    check(berths.reserve(station.id, craft.getUUID(), port) == null, "no double booking");
                    berths.release(station.id, craft.getUUID());
                    check(berths.claim(station.id, port).equals(claim), "loser cannot evict holder");
                    if (++contentionTicks == 40) {
                        berths.release(station.id, H1_OCCUPANT);
                        LogUtils.getLogger().info("H1_CONTENTION PASS loaded H40 waited for reserved berth");
                    }
                }
                check(server.getTickCount()<3600,"H40 never waited at H1: "+up.status+" / "+pad.status());
            }
            if (dedicatedDock()) {
                testLanding(ground,pad);
                if (dockWait>=20 && groundReceive.count(PANEL)>0 && !ground.isEmptyBlock(DOCK_POWER.north())) {
                    ground.removeBlock(DOCK_POWER.north(),false);
                }
            }
            if (refitStep != 0) {
                advanceRefit(server, ground, pad);
                return;
            }
            var ledger = FreightData.get(server);
            var orders = ledger.save(new CompoundTag()).getList("Orders", Tag.TAG_COMPOUND);
            for (var entry : orders) {
                var order = (CompoundTag) entry;
                if (order.hasUUID("Ship")) flown.add(order.getUUID("Ship"));
                var state = order.getString("Phase");
                var tag = order.getUUID("Route") + " " + state;
                if (stateTransitions.add(tag)) LogUtils.getLogger().info("ORBITAL_LOOP ORDER {}",order);
            }
            if (!observedOrbitInventory && orbitReceive.count(LAMINATE)>0) {
                observedOrbitInventory=true;
                LogUtils.getLogger().info("ORBITAL_LOOP ORBITAL RECEIPT laminate={}", orbitReceive.count(LAMINATE));
            }
            if (!observedProduction && orbitSend.count(PANEL)>0) {
                observedProduction=true;
                LogUtils.getLogger().info("ORBITAL_LOOP IV ASSEMBLY PRODUCED panels={}", orbitSend.count(PANEL));
            }
            int finalStock = receiverStock(ground);
            if (server.getTickCount()%200 == 0) {
                var press = (SimpleTieredMachine) MetaMachine.getMachine(ground,PRESS);
                var bay = (com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine)
                        MetaMachine.getMachine(orbit,installation.controller());
                LogUtils.getLogger().info("ORBITAL_LOOP t={} pad={} up={}/{} down={}/{} source={} orbit-in={} orbit-out={} received={} destinationStock={} press={}/{} assembly={}/{} graph={}",
                        server.getTickCount(),pad.status(),up.status,up.delivered,down.status,down.delivered,
                        groundSend.count(LAMINATE),orbitReceive.count(LAMINATE),orbitSend.count(PANEL),
                        groundReceive.count(PANEL),finalStock,press.recipeLogic.getProgress(),press.recipeLogic.getDuration(),
                        bay.recipeLogic.getProgress(),bay.recipeLogic.getDuration(),OrbitalLoopProgram.status(server,center));
            }
            if (up.trips==1 && down.trips==1 && finalStock==4
                    && ("transport".equals(stage) || OrbitalLoopProgram.completed(server,center))) {
                check(up.delivered==2 && down.delivered==4,"exact single shipments");
                if (supplyDemo()) {
                    var lamp = ground.getBlockState(LoopFacility.CORE.north(5));
                    check(lamp.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT), "delivery lit physical lamp");
                }
                check(observedOrbitInventory && observedProduction,"orbital intermediate inventories were observed");
                check((custody() ? publicSupply.count(LAMINATE) : groundSend.count(LAMINATE))==2
                                && orbitReceive.count(LAMINATE)==0 && orbitSend.count(PANEL)==0,
                        "source and orbital buffers balanced after recovery");
                if (custody()) {
                    check(groundSend.count(LAMINATE)==0 && groundReceive.count(PANEL)==0
                            && factoryOutput.count(PANEL)==0 && factoryInput.count(LAMINATE)==0,
                            "all protected buffers balanced after public handoff");
                }
                var carrier = heavy() ? HvVehicle.H40 : HvVehicle.C20;
                var completed = HvProgramData.get(server).missions().stream()
                        .filter(m -> m.vehicle == carrier && m.purpose==HvMissionPurpose.FREIGHT && m.orbit && m.landed && m.collected && !m.crewed).count();
                check(completed==2,"two completed uncrewed " + carrier.display + " missions: " + completed);
                check(HvProgramData.get(server).missions().stream().filter(m -> m.vehicle == carrier && m.cargoReceived).count() == 2,
                        "both missions persist physical receipts");
                check(pad.spentFuel()>0 && pad.spentOxygen()>0 && pad.spentEu()>0,"physical flight resources consumed");
                check(server.getPlayerList().getPlayers().isEmpty(),"dedicated loop was unattended");
                check(orbit.hasChunkAt(installation.controller()),"orbit processing chunk is loaded");
                if (dedicatedDock()) {
                    check(dockWait>=20,"craft did not land and hold at the physical dock");
                    var hatch = (com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine) MetaMachine.getMachine(ground,DOCK_POWER);
                    check(hatch.energyContainer.getEnergyStored()<(heavy() ? 32768 : ReturnDock.UNLOAD_EU),"dock charged for unloading");
                    int capsules = 0;
                    var inventory = pad.output().getInventory();
                    for (int slot=0;slot<inventory.getSlots();slot++) {
                        var stack = inventory.getStackInSlot(slot);
                        if (stack.is(heavy() ? HvContent.H40_RECOVERED.get() : ReturnDock.RECOVERED_CAPSULE.get())) capsules += stack.getCount();
                    }
                    check(capsules==1,"reusable capsule recovered exactly once");
                }
                if (heavy() || c20Refit()) {
                    beginRefit(ground, pad);
                    return;
                }
                finish(server,"completed=2 cargo=2 pressure_laminate up, 4 orbital_thermal_panel down"
                        + " finalStock=" + finalStock + " fuel=" + pad.spentFuel() + " oxygen=" + pad.spentOxygen()
                        + " padEU=" + pad.spentEu() + " shipIds=" + flown);
            }
            check(server.getTickCount()<12000,"timed out: " + up.status + ", " + down.status + ", " + pad.status());
        } catch (Throwable exception) {
            finished = true;
            LogUtils.getLogger().error("ORBITAL_LOOP FAIL",exception);
            server.halt(false);
        }
    }

    private static void restoreHeavy(MinecraftServer server, ServerLevel ground) throws Exception {
        station = StationData.get(server).all().stream().filter(s -> s.owner.equals(OWNER)).findFirst().orElseThrow();
        orbit = server.getLevel(StationService.host(server));
        installation = LoopStation.existing(station);
        var ledger = FreightData.get(server);
        groundSend = ledger.port(new FreightAddress(ground, SEND));
        groundReceive = ledger.port(new FreightAddress(ground, receivePosition()));
        orbitReceive = ledger.port(new FreightAddress(orbit, installation.receive()));
        orbitSend = ledger.port(new FreightAddress(orbit, installation.send()));
        up = ledger.route(orbitReceive.id);
        down = ledger.route(groundReceive.id);
        check(up.trips == 1 && up.delivered == 2, "verified original H40 uplink in the saved world");
        var hub = TelemetryAssets.get(server).registered(ground, LoopFacility.CORE);
        check(hub != null, "restored telemetry center by its saved address");
        center = hub.id();
        ground.getChunk(PAD);
        if (TelemetryAssets.get(server).registered(ground, PAD) == null) {
            // Older development snapshots predate LP-3 telemetry registration.
            var builder = new ServerPlayer(server, ground, new GameProfile(OWNER, "Dev")) {
                @Override public void displayClientMessage(Component message, boolean overlay) {}
            };
            LoopFacility.claim(ground, PAD, builder);
        }
        check(TelemetryAssets.get(server).registered(ground, PAD) != null, "LP-3 has a telemetry registration");
        LoopStation.loadChunks(orbit, station);
        var pad = (HvGroundMachine) MetaMachine.getMachine(ground, PAD);
        LoopFacility.form(pad);
        check(pad.isFormed(), "freight pad reformed");
        HvEntities.flightSteps = craft -> craft.missionPurpose() == HvMissionPurpose.FREIGHT ? 96 : 1;
        checkFlightLedger();
        if (down.trips == 0) {
            var craft = pad.craft();
            check(craft != null && craft.landedAtFreightDock() && down.delivered == 0 && receiverStock(ground) == 0,
                    "saved return is still on the original flight at the unpowered dock");
            var receipt = HvProgramData.get(server).mission(craft.missionId());
            check(receipt.cargoPickedUp && !receipt.cargoReceived, "restart preserves onboard custody");
            observedOrbitInventory = true;
            observedProduction = true;
            var inputs = pad.input().getInventory();
            for (int slot = 0; slot < inputs.getSlots(); slot++) {
                if (inputs.getStackInSlot(slot).is(HvContent.H40_KIT.get())) inputs.extractItemInternal(slot, 1, false);
            }
            return;
        }
        check(down.trips == 1 && down.delivered == 4 && receiverStock(ground) == 4 && pad.craft() == null,
                "restored ground warehouse keeps exactly four orbital products");
        var input = pad.input().getInventory();
        for (int slot = 0; slot < input.getSlots(); slot++) {
            if (input.getStackInSlot(slot).is(HvContent.H40_KIT.get())) input.extractItemInternal(slot, 1, false);
        }
        beginRefit(ground, pad);
    }

    private static void restore(MinecraftServer server, ServerLevel ground) {
        checkTelemetryRecipes();
        var ledger=FreightData.get(server);
        var registered=TelemetryAssets.get(server).registered(ground,LoopFacility.CORE);
        center=registered.id();
        station=StationData.get(server).all().stream().filter(candidate -> candidate.owner.equals(OWNER)).findFirst().orElseThrow();
        orbit=server.getLevel(StationService.host(server));
        installation=LoopStation.existing(station);
        groundSend=ledger.port(new FreightAddress(ground,SEND));
        groundReceive=ledger.port(new FreightAddress(ground,receivePosition()));
        orbitReceive=ledger.port(new FreightAddress(orbit,installation.receive()));
        orbitSend=ledger.port(new FreightAddress(orbit,installation.send()));
        up=ledger.route(orbitReceive.id);
        down=ledger.route(groundReceive.id);
        check(up.delivered==2 && down.delivered==0 && down.trips==0,"resumed source shipment delivered, return pending");
        check(groundSend.count(LAMINATE)==2 && orbitSend.count(PANEL)==0 && groundReceive.count(PANEL)==0,"retained exact intermediate and final inventories");
        var orders=ledger.save(new CompoundTag()).getList("Orders",Tag.TAG_COMPOUND);
        check(orders.size()==1,"resumed exactly one active saved return");
        var order=orders.getCompound(0);
        check(order.getString("Phase").equals("RETURNING") && order.getBoolean("FromOrbit"),"restored cargo stayed on the original return flight");
        var pad=(HvGroundMachine) MetaMachine.getMachine(ground,PAD);
        var craft=pad.craft();
        check(craft!=null && craft.getUUID().equals(order.getUUID("Ship")) && craft.landedAtFreightDock(),"exact saved craft landed at dock");
        check(!HvProgramData.get(server).mission(craft.missionId()).cargoReceived,"unpowered receipt remains false after restart");
        observedOrbitInventory=true;
        observedProduction=true;
        StationService.keepForWorkflow(server,station);
        LogUtils.getLogger().info("ORBITAL_LOOP RESUMED persistedOrder={} persistedMission={} ship={} dock={} graph={}",
                order.getUUID("Id"),craft.missionId(),craft.getUUID(),DOCK,OrbitalLoopProgram.status(server,center));
    }

    private static void build(MinecraftServer server, ServerLevel ground) throws Exception {
        checkTelemetryRecipes();
        if (heavy()) checkFlightLedger();
        var owner = new ServerPlayer(server,ground,new GameProfile(OWNER,"Dev")) {
            @Override public void displayClientMessage(Component message, boolean overlay) {}
        };
        for (int x=6; x<=10; x++) for (int z=6; z<=10; z++) {
            ground.setChunkForced(x,z,true);
            ground.getChunk(x,z);
        }
        for (int x=101; x<=151; x++) for (int z=107; z<=127; z++) {
            ground.setBlockAndUpdate(new BlockPos(x,79,z),Blocks.POLISHED_ANDESITE.defaultBlockState());
        }
        ground.setDefaultSpawnPos(new BlockPos(109,80,108),0);
        ground.setDayTime(6000);
        ground.getGameRules().getRule(GameRules.RULE_SPAWN_RADIUS).set(0,server);
        ground.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,server);
        LoopPad.setupPad(ground,PAD);
        LoopFacility.claim(ground,PAD,owner);
        LoopFacility.build(ground,owner);
        LoopLogistics.build(ground);
        ground.setBlockAndUpdate(PRESS,GTMachines.FORMING_PRESS[GTValues.EV].getBlock().defaultBlockState());
        var press = (SimpleTieredMachine) MetaMachine.getMachine(ground,PRESS);
        press.setFrontFacing(Direction.NORTH);
        press.setOutputFacingItems(Direction.DOWN);
        press.setAutoOutputItems(true);
        LoopFacility.energy(ground,PRESS.south(),Direction.NORTH,GTValues.EV,1);
        if (supplyDemo() || heavy()) {
            press.setOutputFacingItems(Direction.EAST);
            var tin = ChemicalHelper.get(com.gregtechceu.gtceu.api.data.tag.TagPrefix.pipeSmallItem, GTMaterials.Tin, 1);
            ground.setBlockAndUpdate(PRESS.east(), net.minecraft.world.level.block.Block.byItem(tin.getItem()).defaultBlockState());
            var pipe = (com.gregtechceu.gtceu.api.pipenet.IPipeNode<?,?>) ground.getBlockEntity(PRESS.east());
            pipe.setConnection(Direction.WEST, true, false);
            pipe.setConnection(Direction.DOWN, true, false);
            ground.setDefaultSpawnPos(LoopFacility.CORE.north(3).below(), 0);
            server.setDefaultGameType(net.minecraft.world.level.GameType.CREATIVE);
        } else LoopFacility.hopper(ground,PRESS.below(),Direction.EAST);
        if (dedicatedDock()) {
            buildDock(ground,owner);
        } else {
            LoopFacility.hopper(ground,RECEIVE.below(),Direction.DOWN);
            ground.setBlockAndUpdate(RECEIVE.below(2),Blocks.CHEST.defaultBlockState());
        }
        if (custody()) {
            publicSupply = port(ground, SEND, true);
            groundSend = port(ground, SEND.east(2), true);
            publicPickup = port(ground, DOCK.east(6).south(), false);
            LoopFacility.hopper(ground, publicPickup.address.pos().below(), Direction.DOWN);
            ground.setBlockAndUpdate(publicPickup.address.pos().below(2), Blocks.CHEST.defaultBlockState());
        } else groundSend = port(ground,SEND,true);
        if (supplyDemo() || heavy()) {
            var pipe = (com.gregtechceu.gtceu.api.pipenet.IPipeNode<?,?>) ground.getBlockEntity(PRESS.east());
            pipe.setConnection(Direction.WEST, true, false);
            pipe.setConnection(Direction.DOWN, true, false);
        }
        groundReceive = port(ground,receivePosition(),false);
        var progress = HvProgramData.get(server);
        progress.certifyGround(OWNER);
        progress.progress(OWNER).guidance = true;
        progress.progress(OWNER).orbital = true;
        if (heavy()) {
            var earlier = progress.create(OWNER, UUID.randomUUID(), HvVehicle.C20, ground.dimension(), PAD);
            earlier.purpose = HvMissionPurpose.FREIGHT;
            earlier.phase = "LANDED";
            earlier.active = false;
            earlier.flight = earlier.orbit = earlier.landed = earlier.collected = earlier.cargoReceived = true;
        }
        progress.setDirty();
        station = StationData.get(server).reserve(OWNER,"Orbital Thermal Materials");
        orbit = server.getLevel(StationService.host(server));
        check(orbit != null,"registered orbital dimension");
        installation = LoopStation.build(orbit,station);
        if (heavy()) {
            var collar = cn.minerealms.ImmersiveAstra.station.HeavyCargoBerth.collar(station);
            for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
                if (y == 0 && z == 0) continue;
                orbit.setBlockAndUpdate(collar.offset(0, y, z), com.gregtechceu.gtceu.common.data.GTBlocks
                        .CASING_TUNGSTENSTEEL_ROBUST.get().defaultBlockState());
            }
            check(cn.minerealms.ImmersiveAstra.station.HeavyCargoBerth.ready(orbit, station), "H40 collar pattern");
        }
        if ("heavycontention".equals(System.getProperty("astra.loop.stage"))) {
            var berths = StationBerths.get(server);
            check(berths.reserve(station.id,H1_OCCUPANT,StationBerths.Port.H1)!=null,"pre-book H1");
            berths.moor(station.id,H1_OCCUPANT);
        }
        orbitReceive = port(orbit,installation.receive(),false);
        orbitSend = port(orbit,installation.send(),true);
        if (custody()) LoopStation.secure(orbit,installation,OWNER);
        if (!"ready".equals(System.getProperty("astra.loop.stage"))) {
            HvEntities.flightSteps = craft -> craft.missionPurpose()==HvMissionPurpose.FREIGHT ? 96 : 1;
        }
        LogUtils.getLogger().info("ORBITAL_LOOP BUILT owner={} orbit={} station={} core={} orbitalInput={} orbitalOutput={}",
                OWNER,orbit.dimension().location(),station.id,station.core(),installation.receive(),installation.send());
    }

    private static void prepare(MinecraftServer server,ServerLevel ground,HvGroundMachine pad,String stage) throws Exception {
        var ledger = FreightData.get(server);
        groundSend.filter = LAMINATE;
        orbitSend.filter = PANEL;
        if (custody()) prepareCustody(server, ground);
        var viaPad = new FreightAddress(ground,PAD);
        check(ledger.link(groundSend,orbitReceive,OWNER,viaPad,FreightData.Transport.ROCKET),"uplink");
        check(ledger.link(orbitSend,groundReceive,OWNER,viaPad,FreightData.Transport.ROCKET),"downlink");
        up = ledger.route(orbitReceive.id);
        down = ledger.route(groundReceive.id);
        setBatch(up,2);
        setBatch(down,4);
        up.priority=2;
        down.priority=1;
        var press = (SimpleTieredMachine) MetaMachine.getMachine(ground,PRESS);
        if (!stage.equals("faults")) {
            check(press.importItems.insertItemInternal(0,new ItemStack(HvContent.TANK_PANEL.get(),2),false).isEmpty(),"ground tank panels");
            check(press.importItems.insertItemInternal(1,ChemicalHelper.get(plate,GTMaterials.Titanium,4),false).isEmpty(),"ground titanium");
            check(press.importItems.insertItemInternal(2,ChemicalHelper.get(plate,GTMaterials.Polytetrafluoroethylene,2),false).isEmpty(),"ground PTFE");
        }
        if (custody()) {
            check(factoryInput.stock.insertItem(0, ChemicalHelper.get(plate, GTMaterials.Copper, 4), false).isEmpty(), "copper stocked");
            check(factoryInput.stock.insertItem(1, ChemicalHelper.get(plate, GTMaterials.Aluminium, 4), false).isEmpty(), "aluminium stocked");
            ((cn.minerealms.ImmersiveAstra.station.StationCustodyHatch) MetaMachine.getMachine(orbit, installation.input())).materialChanged();
        } else LoopStation.inputs(orbit,installation,1);
        for (int slot=0;slot<(heavy() || c20Refit() ? 2 : 4);slot++) {
            check(pad.input().getInventory().insertItemInternal(slot,new ItemStack(heavy() ? HvContent.H40_KIT.get() : LunarContent.C20_KIT.get()),false).isEmpty(),"pad physical rocket kit");
        }
        check(groundSend.count(LAMINATE)==0 && orbitSend.count(PANEL)==0 && receiverStock(ground)==0,"only recipe inputs were seeded");
        ledger.setDirty();
        if (stage.equals("ready")) {
            readySupplies(ground,pad);
        }
        if (stage.equals("transport")) {
            check(ledger.toggle(orbitReceive.id,OWNER) && ledger.toggle(groundReceive.id,OWNER),"legacy automatic transport verification");
        } else if (custody()) {
            var graph = OrbitalLoopProgram.custodyTemplate(station.id, orbitReceive.id, groundReceive.id,
                    publicSupply.id, groundSend.id, factoryInput.id, factoryOutput.id, orbitSend.id, publicPickup.id);
            OrbitalLoopProgram.install(server, center, OWNER, graph, true);
            Files.writeString(Path.of(System.getProperty("astra.loop.root"), "custody-workflow.json"), graph);
        } else if (supplyDemo()) {
            var signal = OrbitalLoopProgram.installDemandSignal(ground, registeredCenter(server), OWNER);
            var graph = OrbitalLoopProgram.demandTemplate(station.id, orbitReceive.id, groundReceive.id, signal);
            OrbitalLoopProgram.install(server,center,OWNER,graph,false);
            Files.writeString(Path.of(System.getProperty("astra.loop.root"),"supplydemo-workflow.json"),graph);
        } else if (!stage.equals("faults")) {
            OrbitalLoopProgram.prepare(server,center,OWNER,station.id,orbitReceive.id,groundReceive.id,!stage.equals("ready"));
            Files.writeString(Path.of(System.getProperty("astra.loop.root"),stage + "-workflow.json"),
                    OrbitalLoopProgram.template(station.id.toString(),orbitReceive.id.toString(),groundReceive.id.toString()));
        }
        LogUtils.getLogger().info("ORBITAL_LOOP READY center={} up={} down={} press={} pad={} groundReceipt={} finalStock={}",
                center,orbitReceive.id,groundReceive.id,PRESS,PAD,receivePosition(),
                custody() ? publicPickup.address.pos().below(2) : dedicatedDock() ? receivePosition() : RECEIVE.below(2));
    }

    private static void prepareCustody(MinecraftServer server, ServerLevel ground) {
        var ledger = FreightData.get(server);
        var cachedTile = (FreightPortBlockEntity) ground.getBlockEntity(groundSend.address.pos());
        var itemCapability = cachedTile.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER, Direction.NORTH);
        var fluidCapability = cachedTile.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.FLUID_HANDLER, null);
        var cachedItems = itemCapability.orElseThrow(IllegalStateException::new);
        var cachedFluids = fluidCapability.orElseThrow(IllegalStateException::new);
        var cachedMenu = groundSend.menuInventory();
        check(cachedItems.isItemValid(0, new ItemStack(AstraIndustryRecipes.PRESSURE_LAMINATE.get())), "pre-bind inventory access");

        for (var port : java.util.List.of(publicSupply, publicPickup, groundSend, groundReceive, orbitSend, orbitReceive)) {
            check(ledger.bindBus(port.address.level(server), port.address.pos(), OWNER, center,
                    port == publicSupply || port == publicPickup).changed(), "bind bus " + port.address);
        }
        for (var pos : java.util.List.of(installation.input(), installation.output())) {
            var machine = (cn.minerealms.ImmersiveAstra.station.StationCustodyHatch) MetaMachine.getMachine(orbit, pos);
            check(ledger.bindIndustrial(machine, orbit, center, OWNER), "bind protected GT hatch " + pos
                    + " owner=" + machine.getOwnerUUID() + " controllers=" + machine.getControllers().size()
                    + " eligible=" + machine.eligible(OWNER) + " busy=" + machine.batchInProgress());
            var tile = orbit.getBlockEntity(pos);
            for (var face : Direction.values()) sealed(tile, face);
            sealed(tile, null);
        }
        factoryInput = ledger.port(new FreightAddress(orbit, installation.input()));
        factoryOutput = ledger.port(new FreightAddress(orbit, installation.output()));
        for (var face : Direction.values()) sealed(cachedTile, face);
        sealed(cachedTile, null);
        var laminate = new ItemStack(AstraIndustryRecipes.PRESSURE_LAMINATE.get());
        check(!itemCapability.isPresent() && !fluidCapability.isPresent(), "capability caches invalidated");
        check(cachedItems.insertItem(0, laminate, false).getCount() == 1, "retained item handler cannot insert");
        check(cachedFluids.fill(new net.minecraftforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1000),
                net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE) == 0, "retained fluid handler cannot fill");
        cachedMenu.setStackInSlot(0, laminate);
        check(groundSend.count(LAMINATE) == 0, "retained menu cannot update protected inventory");

        var water = FreightFilter.parse("fluid:minecraft:water");
        var open = port(ground, FLUID_SUPPLY, true);
        var closed = port(ground, FLUID_CUSTODY, true);
        check(ledger.bindBus(ground, open.address.pos(), OWNER, center, true).changed(), "bind fluid handoff");
        check(ledger.bindBus(ground, closed.address.pos(), OWNER, center, false).changed(), "bind protected fluid bus");
        var waterStack = new net.minecraftforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1000);
        check(open.externalTank().fill(waterStack, net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE) == 1000, "public tank filled");
        UUID operation = FLUID_HANDOFF;
        check(ledger.handoff(server, center, OWNER, operation, open.id, closed.id, water.toString(), 750).equals("accepted"), "fluid committed");
        check(ledger.handoff(server, center, OWNER, operation, open.id, closed.id, water.toString(), 750).equals("accepted"), "fluid receipt replay");
        check(!ledger.handoff(server, center, OWNER, operation, open.id, closed.id, water.toString(), 250).equals("accepted"), "different command cannot reuse receipt");
        check(open.count(water)==250 && closed.count(water)==750, "same operation did not move fluid again");
        check(ledger.bindBus(ground, closed.address.pos(), OWNER, center, true) == FreightData.BusBinding.NOT_EMPTY,
                "nonempty protected tank cannot be unlocked");
        ground.removeBlock(closed.address.pos(), false);
        check(!closed.present && closed.count(water)==750, "removed protected tank retains stock");
        check(port(ground, closed.address.pos(), true).id.equals(closed.id) && closed.count(water)==750, "replacement restored protected tank");
        cn.minerealms.ImmersiveAstra.workflow.OrbitalLoopProgram.verifyInspector(ground, center, groundSend.address.pos());
        LogUtils.getLogger().info("CUSTODY PASS blocked all faces, cached handlers and old menus; accounted fluid and restored removed endpoint");
    }

    private static void verifyCustodyResume(MinecraftServer server, ServerLevel ground) {
        var ledger = FreightData.get(server);
        if (custodyRestartStage == 0) {
            verifyCustodySave(server, ground);
            center = TelemetryAssets.get(server).registered(ground, LoopFacility.CORE).id();
            station = StationData.get(server).all().stream().filter(candidate -> candidate.owner.equals(OWNER)).findFirst().orElseThrow();
            orbit = server.getLevel(StationService.host(server));
            installation = LoopStation.existing(station);
            LoopStation.loadChunks(orbit, station);
            StationService.keepForWorkflow(server, station);
            factoryInput = ledger.port(new FreightAddress(orbit, installation.input()));
            factoryOutput = ledger.port(new FreightAddress(orbit, installation.output()));
            check(factoryOutput != null && factoryOutput.sealed && factoryOutput.count(PANEL) == 0, "saved protected output");
            check(factoryInput.stock.insertItem(0, ChemicalHelper.get(plate, GTMaterials.Copper, 4), false).isEmpty(), "resume copper");
            check(factoryInput.stock.insertItem(1, ChemicalHelper.get(plate, GTMaterials.Aluminium, 4), false).isEmpty(), "resume aluminium");
            check(factoryInput.stock.insertItem(2, new ItemStack(AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 2), false).isEmpty(),
                    "resume laminate");
            ((cn.minerealms.ImmersiveAstra.station.StationCustodyHatch) MetaMachine.getMachine(orbit, installation.input())).materialChanged();
            custodyRestartStage++;
        }
        var bay = (cn.minerealms.ImmersiveAstra.station.StationIndustrialBay) MetaMachine.getMachine(orbit, installation.controller());
        LoopFacility.form(bay);
        if (custodyRestartStage == 1 && bay.recipeLogic.getProgress() >= 5 && !bay.recipeLogic.isIdle()) {
            batchProgress = bay.recipeLogic.getProgress();
            LoopStation.swapOutput(orbit, installation, OWNER, false);
            check(!factoryOutput.present, "dismantled warehouse persisted offline");
            swapTick = server.getTickCount();
            custodyRestartStage++;
        }
        if (custodyRestartStage == 2 && server.getTickCount() - swapTick >= 25) {
            check(bay.recipeLogic.getProgress() == batchProgress, "batch waits while output is a passive GT bus");
            var passive = (com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine)
                    MetaMachine.getMachine(orbit, installation.output());
            check(passive.getInventory().getStackInSlot(0).isEmpty(), "no protected output reached passive GT");
            LoopStation.swapOutput(orbit, installation, OWNER, true);
            var replacement = (cn.minerealms.ImmersiveAstra.station.StationCustodyHatch)
                    MetaMachine.getMachine(orbit, installation.output());
            check(ledger.bindIndustrial(replacement, orbit, center, OWNER), "protect replacement output while resuming");
            check(ledger.port(new FreightAddress(orbit, installation.output())) == factoryOutput, "same output ledger after restoration");
            custodyRestartStage++;
        }
        if (custodyRestartStage == 3 && factoryOutput.count(PANEL) == 4) {
            finish(server, "custody restart preserved exact handoff, resumed protected GT batch after replacing the output warehouse");
        }
        check(server.getTickCount() < 1600, "custody restart timed out at phase " + custodyRestartStage
                + ", recipe progress " + bay.recipeLogic.getProgress() + "/" + bay.recipeLogic.getDuration());
    }

    private static void verifyCustodySave(MinecraftServer server, ServerLevel ground) {
        var ledger = FreightData.get(server);
        var registered = TelemetryAssets.get(server).registered(ground, LoopFacility.CORE);
        check(registered != null, "saved telemetry core");
        var water = FreightFilter.parse("fluid:minecraft:water");
        var supply = ledger.port(new FreightAddress(ground, FLUID_SUPPLY));
        var protectedTank = ledger.port(new FreightAddress(ground, FLUID_CUSTODY));
        check(supply != null && protectedTank != null && protectedTank.sealed && protectedTank.present
                && registered.id().equals(protectedTank.center), "restored custody mode");
        ground.getChunk(protectedTank.address.pos());
        sealed(ground.getBlockEntity(protectedTank.address.pos()), null);
        check(supply.count(water) == 250 && protectedTank.count(water) == 750, "fluids restored");
        check(ledger.handoff(server, registered.id(), OWNER, FLUID_HANDOFF, supply.id, protectedTank.id, water.toString(), 750)
                .equals("accepted"), "receipt restored and replayed without attempting to withdraw");
        check(supply.count(water) == 250 && protectedTank.count(water) == 750, "restart replay is idempotent");
        check(ledger.handoff(server, registered.id(), OWNER, UUID.randomUUID(), supply.id, protectedTank.id, water.toString(), 251)
                .equals("handoff_short"), "short supply moves no partial amount");
        check(ledger.handoff(server, UUID.randomUUID(), OWNER, UUID.randomUUID(), supply.id, protectedTank.id, water.toString(), 1)
                .equals("handoff_invalid"), "foreign networks cannot move vault stock");
        var savedWater = protectedTank.tank.getFluid().copy();
        var fullTank = savedWater.copy();
        fullTank.setAmount(15_900);
        protectedTank.tank.setFluid(fullTank);
        check(ledger.handoff(server, registered.id(), OWNER, UUID.randomUUID(), supply.id, protectedTank.id, water.toString(), 250)
                .equals("handoff_full"), "full destination moves no partial amount");
        check(supply.count(water) == 250 && protectedTank.count(water) == 15_900, "blocked handoff leaves both sides intact");
        protectedTank.tank.setFluid(savedWater);
        check(ledger.workflowBuses(registered.id()).stream().filter(bus -> !bus.industrial().isEmpty()).count() == 2,
                "protected GT registrations restored");
        check(server.getPlayerList().getPlayers().isEmpty(), "restart test is unattended");
    }

    private static void sealed(net.minecraft.world.level.block.entity.BlockEntity tile, Direction face) {
        check(!tile.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER, face).isPresent()
                && !tile.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.FLUID_HANDLER, face).isPresent(),
                "protected item and fluid capability for face " + face);
    }

    private static boolean custody() { return "custody".equals(System.getProperty("astra.loop.stage")); }

    private static void readySupplies(ServerLevel ground,HvGroundMachine pad) throws Exception {
        var energy = pad.energy().getPos();
        LoopFacility.energy(ground,energy.north(),Direction.SOUTH,GTValues.IV,2);
        var fuel = pad.fluid(0).getPos();
        var oxidizer = pad.fluid(1).getPos();
        LoopFacility.tank(ground,fuel.north(),Direction.SOUTH,"gtceu:light_fuel");
        LoopFacility.tank(ground,oxidizer.north(),Direction.SOUTH,"gtceu:liquid_oxygen");
        LoopFacility.energy(ground,DOCK_POWER.north(),Direction.SOUTH,GTValues.HV,2);
        var equipmentPos=new BlockPos(108,80,110);
        ground.setBlockAndUpdate(equipmentPos,Blocks.CHEST.defaultBlockState());
        var equipment=(ChestBlockEntity)ground.getBlockEntity(equipmentPos);
        var tablet=new ItemStack(cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenter.PAD.get());
        var link=new CompoundTag();
        link.putString("Dimension",ground.dimension().location().toString());
        link.putLong("Pos",LoopFacility.CORE.asLong());
        link.putUUID("Center",center);
        tablet.getOrCreateTag().put("Telemetry",link);
        equipment.setItem(0,tablet);
        equipment.setItem(1,new ItemStack(FreightBlocks.LINKER.get()));
        LoopFacility.sign(ground,new BlockPos(109,80,110),"货运闭环","右键遥测核心","工作流 → 手动运行","先上传再加工");
        LoopFacility.sign(ground,DOCK.north(3).west(3),"返回卸货站","成品接收总线","舱体回收到发射台","可在装配机翻新");
        LoopFacility.sign(ground,PRESS.north(2),"地面 EV 成型机","舱板、钛板、PTFE","生产耐压层板","下方漏斗接发货");
        LoopFacility.sign(orbit,station.core().north(2).west(),"轨道热控材料站","GCYR 地球轨道","IV 装配舱","铜板、铝板、层板");
    }

    private static void setBatch(FreightData.Route route,int amount) {
        route.low=route.target=route.maxBatch=route.minimum=amount;
        route.waitSeconds=3;
    }

    private static FreightPort port(ServerLevel level,BlockPos pos,boolean sending) {
        level.getChunk(pos);
        level.setBlockAndUpdate(pos,(sending ? FreightBlocks.SEND : FreightBlocks.RECEIVE).get().defaultBlockState());
        var block = (FreightPortBlockEntity) level.getBlockEntity(pos);
        block.claim(OWNER);
        return block.port();
    }

    private static boolean dedicatedDock() {
        return !"transport".equals(System.getProperty("astra.loop.stage"));
    }

    private static BlockPos receivePosition() {
        return dedicatedDock() ? DOCK.south() : RECEIVE;
    }

    private static void buildDock(ServerLevel level,ServerPlayer owner) {
        int radius = heavy() ? 6 : 4;
        int tier = heavy() ? GTValues.IV : GTValues.HV;
        var casing = heavy() ? com.gregtechceu.gtceu.common.data.GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get()
                : com.gregtechceu.gtceu.common.data.GTBlocks.CASING_STEEL_SOLID.get();
        for (int z=0;z<(heavy() ? 13 : ReturnDock.DEPTH);z++) {
            var aisle=heavy() ? ReturnDock.heavyAisle(z) : ReturnDock.aisle(z);
            for (int y=0;y<aisle.length;y++) {
                for (int x=0;x<aisle[y].length();x++) {
                    char cell=aisle[y].charAt(x);
                    if (cell==' ') continue;
                    var pos=DOCK.offset(x-radius,y-1,z);
                    var block=switch (cell) {
                        case 'A' -> Blocks.AIR;
                        case 'S' -> (heavy() ? ReturnDock.heavyDefinition() : ReturnDock.definition()).getBlock();
                        case 'B' -> FreightBlocks.RECEIVE.get();
                        case 'D' -> com.gregtechceu.gtceu.common.data.GTBlocks.CASING_STAINLESS_CLEAN.get();
                        case 'L' -> cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenter.LIGHT.get();
                        case 'P' -> pos.equals(DOCK_POWER) ? GTMachines.ENERGY_INPUT_HATCH[tier].getBlock() : casing;
                        default -> casing;
                    };
                    level.setBlockAndUpdate(pos,block.defaultBlockState());
                    var machine=MetaMachine.getMachine(level,pos);
                    if (machine!=null) LoopFacility.facing(machine,Direction.NORTH);
                }
            }
        }
        LoopFacility.claim(level,DOCK,owner);
        check(TelemetryAssets.controls(level,DOCK,OWNER),"recovery dock is claimed via standard ownership");
    }

    private static void testDispatchFaults(MinecraftServer server, HvGroundMachine pad) throws Exception {
        var ledger = FreightData.get(server);
        var list = ledger.save(new CompoundTag()).getList("Orders", Tag.TAG_COMPOUND);
        var order = list.isEmpty() ? new CompoundTag() : list.getCompound(0);
        var phase = order.getString("Phase");
        var receipt = faultRequest == null ? null : ledger.shipment(faultRequest, OWNER);
        long now = server.overworld().getGameTime();
        switch (faultStep) {
            case 0 -> {
                cn.minerealms.ImmersiveAstra.workflow.WorkflowRegression.start(server, center, OWNER, PAD);
                groundSend.stock.setStackInSlot(0, new ItemStack(AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 2));
                faultRequest = UUID.randomUUID();
                check(ledger.requestShipment(server, up.destination, OWNER, faultRequest, 2, 100), "create expiring dispatch");
                faultStep++;
            }
            case 1 -> {
                if (phase.equals("RESERVED")) {
                    sawReserve = true;
                    check(groundSend.count(LAMINATE) == 0, "two items reserved in cargo escrow");
                }
                check(!phase.equals("FLYING"), "flight started before fuel was supplied");
                if (receipt.closed() && list.isEmpty()) {
                    check(sawReserve && receipt.status().equals("request_expired") && groundSend.count(LAMINATE) == 2,
                            "reserved shipment expired and refunded exactly two items");
                    expiryAt = now;
                    faultStep++;
                    LogUtils.getLogger().info("ASTRA_FREIGHT_REGRESSION PASS expiry reserved=2 refunded=2");
                }
            }
            case 2 -> {
                LoopPad.power(pad);
                check(HvProgramData.get(server).missions().stream().noneMatch(mission -> mission.owner.equals(OWNER)), "expired work launched after fuel was added");
                if (now < expiryAt + 50) return;
                faultRequest = UUID.randomUUID();
                check(ledger.requestShipment(server, up.destination, OWNER, faultRequest, 2, 7200), "request subsequent dispatch");
                faultStep++;
            }
            case 3 -> {
                if (!sawCancel && phase.equals("RESERVED")) {
                    cn.minerealms.ImmersiveAstra.workflow.WorkflowRegression.cancelReserved(server, center, OWNER, faultRequest);
                    sawCancel = true;
                }
                if (receipt.closed() && list.isEmpty()) {
                    check(sawCancel && groundSend.count(LAMINATE) == 2, "cancelled reserved cargo returned once");
                    faultRequest = UUID.randomUUID();
                    check(ledger.requestShipment(server, up.destination, OWNER, faultRequest, 2, 7200), "replacement exact shipment accepted");
                    faultStep++;
                    LogUtils.getLogger().info("ASTRA_FREIGHT_REGRESSION PASS explicit cancellation refunded=2");
                }
            }
            case 4 -> {
                LoopPad.power(pad);
                if (phase.equals("FLYING")) {
                    orbit.removeBlock(installation.receive().below(), false);
                    for (int slot = 0; slot < orbitReceive.stock.getSlots(); slot++) {
                        orbitReceive.stock.setStackInSlot(slot, new ItemStack(Blocks.DIRT, 64));
                    }
                    faultStep++;
                }
            }
            case 5 -> {
                if (!sawFailedUnload && order.contains("UnloadDeadline")) {
                    check(up.status.equals("destination_full") && !receipt.received(), "full receiver has no receipt");
                    sawFailedUnload = true;
                    orbit.removeBlock(installation.receive(), false);
                    ledger.remove(orbit, new FreightAddress(orbit, installation.receive()));
                    LogUtils.getLogger().info("ASTRA_FREIGHT_REGRESSION OBSERVED full and then removed receiver");
                }
                if (phase.equals("RETURN_TO_SOURCE")) sawReturn = true;
                if (receipt.closed() && list.isEmpty()) {
                    check(sawFailedUnload && sawReturn && !receipt.received() && up.delivered == 0
                            && groundSend.count(LAMINATE) == 2 && receipt.status().equals("returned_to_source"),
                            "blocked uplink returned the entire cargo without signing");
                    faultStep++;
                    LogUtils.getLogger().info("ASTRA_FREIGHT_REGRESSION PASS blocked uplink returned=2 signed=0");
                }
            }
            case 6 -> {
                if (!cn.minerealms.ImmersiveAstra.elevator.ElevatorRegression.done()) return;
                cn.minerealms.ImmersiveAstra.workflow.WorkflowRegression.finish(server);
                finish(server, "faults: expiry and physical return, workflow and elevator regressions");
            }
            default -> throw new IllegalStateException("Unexpected regression step");
        }
        check(server.getTickCount() < 15_000, "freight fault cases timed out at step " + faultStep + ": " + up.status);
    }

    private static void testLanding(ServerLevel level,HvGroundMachine pad) throws Exception {
        var craft=pad.craft();
        if (craft==null || !craft.landedAtFreightDock() || dockWait>=20) return;
        var recovery = (ReturnDockMachine) MetaMachine.getMachine(level, DOCK);
        check(recovery != null && craft.blockPosition().equals(recovery.landing()), "physical dock landing coordinates");
        check(groundReceive.count(PANEL)==0,"unpowered dock must hold cargo on board");
        var mission = HvProgramData.get(level.getServer()).mission(craft.missionId());
        check(mission != null && mission.cargoPickedUp && !mission.cargoReceived,
                "pickup occurred and signed remains false until powered ground unloading");
        OrbitalLoopProgram.verifyPendingGroundReceipt(level.getServer(), center, OWNER, PAD, craft.getUUID());
        if (dockWait==0) LogUtils.getLogger().info("ORBITAL_LOOP DOCK LANDING ship={} pos={} received=0 power=0",craft.getUUID(),craft.blockPosition());
        if (++dockWait==20) {
            if ("checkpoint".equals(System.getProperty("astra.loop.stage"))) {
                finish(level.getServer(), "checkpoint at unpowered dock with return cargo held");
                return;
            }
            LoopFacility.energy(level,DOCK_POWER.north(),Direction.SOUTH,heavy() ? GTValues.IV : GTValues.HV,1);
            LogUtils.getLogger().info("ORBITAL_LOOP DOCK POWER enabled {} EU/t through the native hatch",
                    GTValues.V[heavy() ? GTValues.IV : GTValues.HV]);
        }
    }

    private static int receiverStock(ServerLevel level) {
        if (dedicatedDock() && !custody()) return groundReceive.count(PANEL);
        var chest = (ChestBlockEntity) level.getBlockEntity(custody() ? publicPickup.address.pos().below(2) : RECEIVE.below(2));
        int count=0;
        for (int slot=0;slot<chest.getContainerSize();slot++) {
            var stack = chest.getItem(slot);
            if (stack.is(AstraIndustryRecipes.ORBITAL_THERMAL_PANEL.get())) count += stack.getCount();
        }
        return count;
    }

    private static void beginRefit(ServerLevel ground, HvGroundMachine pad) throws Exception {
        int tier = heavy() ? GTValues.IV : GTValues.HV;
        ground.setBlockAndUpdate(REFIT, GTMachines.ASSEMBLER[tier].getBlock().defaultBlockState());
        var refit = (SimpleTieredMachine) MetaMachine.getMachine(ground, REFIT);
        LoopFacility.facing(refit, Direction.NORTH);
        LoopFacility.energy(ground, REFIT.south(), Direction.NORTH, tier, 1);
        ItemStack recovered = ItemStack.EMPTY;
        var output = pad.output().getInventory();
        for (int slot = 0; slot < output.getSlots(); slot++) {
            if (output.getStackInSlot(slot).is(heavy() ? HvContent.H40_RECOVERED.get() : ReturnDock.RECOVERED_CAPSULE.get()))
                recovered = output.extractItemInternal(slot, 1, false);
        }
        check(!recovered.isEmpty(), "recovered capsule from the powered dock");
        check(refit.importItems.insertItemInternal(0, recovered, false).isEmpty(), "inserted returned capsule");
        check(refit.importItems.insertItemInternal(1, new ItemStack(LunarContent.THERMAL_SHIELD.get(), heavy() ? 2 : 1), false).isEmpty(),
                "inserted thermal shields");
        check(refit.importItems.insertItemInternal(2, new ItemStack(HvContent.SEAL.get(), heavy() ? 8 : 2), false).isEmpty(),
                "inserted replacement seals");
        refitStep = 1;
        LogUtils.getLogger().info("ORBITAL_LOOP {} FIRST CYCLE upper=2 return=4 recoveredCapsule=1", pad.vehicle().display);
    }

    private static void advanceRefit(MinecraftServer server, ServerLevel ground, HvGroundMachine pad) {
        var machine = (SimpleTieredMachine) MetaMachine.getMachine(ground, REFIT);
        var ledger = FreightData.get(server);
        int amount = heavy() ? 300 : 2;
        if (refitStep == 1 || refitStep == 2) {
            var item = refitStep == 1 ? (heavy() ? HvContent.H40_CAPSULE.get() : LunarContent.C20_CAPSULE.get())
                    : (heavy() ? HvContent.H40_KIT.get() : LunarContent.C20_KIT.get());
            for (int slot = 0; slot < machine.exportItems.getSlots(); slot++) {
                if (!machine.exportItems.getStackInSlot(slot).is(item)) continue;
                var part = machine.exportItems.extractItemInternal(slot, 1, false);
                if (refitStep == 1) {
                    check(machine.importItems.insertItemInternal(0, new ItemStack(heavy() ? HvContent.H40_STAGE1.get() : LunarContent.C20_STAGE1.get()), false).isEmpty(), "new booster");
                    check(machine.importItems.insertItemInternal(1, new ItemStack(heavy() ? HvContent.H40_STAGE2.get() : LunarContent.C20_STAGE2.get()), false).isEmpty(), "new upper stage");
                    check(machine.importItems.insertItemInternal(2, part, false).isEmpty(), "actual refurbished capsule reused");
                    if (heavy()) {
                        var avionics = net.minecraft.world.item.crafting.Ingredient
                                .of(com.gregtechceu.gtceu.data.recipe.CustomTags.IV_CIRCUITS).getItems()[0].copy();
                        avionics.setCount(4);
                        check(machine.importItems.insertItemInternal(3, avionics, false).isEmpty(), "IV avionics");
                    } else {
                        check(machine.importItems.insertItemInternal(3, new ItemStack(LunarContent.C20_SERVICE.get()), false).isEmpty(), "service stage");
                        check(machine.importItems.insertItemInternal(4, new ItemStack(LunarContent.C20_ESCAPE.get()), false).isEmpty(), "escape stage");
                        check(machine.importItems.insertItemInternal(5, new ItemStack(HvContent.ORBITAL_DATA.get()), false).isEmpty(), "orbital data");
                    }
                    LogUtils.getLogger().info("ORBITAL_LOOP {} REFIT returned capsule used in native kit recipe", pad.vehicle().display);
                } else {
                    check(pad.input().getInventory().extractItemInternal(0, 1, true).isEmpty(), "pad kit stock consumed");
                    check(pad.input().getInventory().insertItemInternal(0, part, false).isEmpty(), "refit kit fed to launch pad");
                    orbit.removeBlock(installation.receive().below(), false);
                    for (int remaining = amount - groundSend.count(LAMINATE), index = 1; remaining > 0; index++) {
                        int stocked = Math.min(remaining, 64);
                        check(groundSend.stock.insertItem(index, new ItemStack(AstraIndustryRecipes.PRESSURE_LAMINATE.get(), stocked),
                                false).isEmpty(), "heavy batch provisioned");
                        remaining -= stocked;
                    }
                    up.maxBatch = amount;
                    refitRequest = UUID.randomUUID();
                    check(ledger.requestShipment(server, up.destination, OWNER, refitRequest, amount, 14000),
                            "refitted carrier accepted the physical shipment");
                }
                refitStep++;
                break;
            }
        } else {
            var signed = ledger.shipment(refitRequest, OWNER);
            if (signed.closed()) {
                check(signed.received() && signed.amount() == amount && orbitReceive.count(LAMINATE) == amount,
                        "refurbished capsule flew and delivered its full manifest");
                var mission = HvProgramData.get(server).missions().stream()
                        .filter(m -> signed.vehicle().equals(m.entity)).findFirst().orElseThrow();
                check(mission.vehicle == pad.vehicle() && mission.collected && mission.cargoReceived,
                        "refitted flight and shipment both persisted as completed");
                finish(server, pad.vehicle().display + " cycle pressure_laminate up=" + (2 + amount)
                        + " orbital_thermal_panel down=4 refurbished_reflight=1");
            }
        }
        check(server.getTickCount() < 18000, "refit timed out at step " + refitStep);
    }

    private static void checkFlightLedger() {
        var database = new HvProgramData();
        var operator = UUID.randomUUID();
        database.certifyVacuum(operator);
        var previous = database.create(operator, UUID.randomUUID(), HvVehicle.C20,
                net.minecraft.world.level.Level.OVERWORLD, PAD);
        previous.purpose = HvMissionPurpose.FREIGHT;
        previous.active = false;
        previous.landed = previous.collected = previous.flight = previous.orbit = true;
        check(!database.canCertifyCrew(operator), "ordinary freight does not qualify for crew certification");
        previous.purpose = HvMissionPurpose.UNCREWED_TEST;
        check(database.canCertifyCrew(operator) && database.certifyCrew(operator) != null,
                "completed uncrewed test qualifies for crew certification");
        for (int i = 0; i < 18; i++) {
            var hull = database.create(operator, UUID.randomUUID(), HvVehicle.C20,
                    net.minecraft.world.level.Level.OVERWORLD, PAD);
            hull.purpose = HvMissionPurpose.CONSTRUCTION;
            hull.phase = "ORBIT";
            hull.docked = hull.operationComplete = true;
        }
        check(database.capacity(), "docked construction hulls free the concurrent flight limit");
        for (int i = 0; i < 16; i++) {
            var active = database.create(operator, UUID.randomUUID(), HvVehicle.C20,
                    net.minecraft.world.level.Level.OVERWORLD, PAD);
            active.phase = "ASCENT1";
        }
        check(!database.capacity(), "16 active flights still exhaust the limit");
    }

    private static void checkTelemetryRecipes() {
        var db = com.gregtechceu.gtceu.common.data.GTRecipeTypes.ASSEMBLER_RECIPES.db();
        var recipeType = com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP;
        var circuit = com.gregtechceu.gtceu.common.data.GTItems.PROGRAMMED_CIRCUIT.asStack();
        String[] outputs = {"shell", "desks", "racks"};
        for (int index = 0; index < outputs.length; index++) {
            com.gregtechceu.gtceu.common.item.IntCircuitBehaviour.setCircuitConfiguration(circuit, index + 6);
            var materials = new java.util.ArrayList<Object>();
            materials.add(circuit.copy());
            if (index == 0) materials.add(com.gregtechceu.gtceu.common.data.GTBlocks.CASING_STEEL_SOLID.asStack(4));
            else {
                materials.add(new ItemStack(cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenter.SHELL.get(), 6));
                materials.add(com.gregtechceu.gtceu.common.data.GTItems.INTEGRATED_CIRCUIT_HV.asStack());
            }
            var id = net.minecraft.resources.ResourceLocation.parse("immersiveastra:assembler/telemetry/" + outputs[index]);
            check(db.find(java.util.Map.of(recipeType, materials), recipe -> id.equals(recipe.id)) != null,
                    "GT recipe lookup contains " + id);
        }
        LogUtils.getLogger().info("ASTRA_RECIPE_REGRESSION PASS telemetry shell, desk and rack use distinct selectors");
    }

    private static TelemetryAssets.Registered registeredCenter(MinecraftServer server) {
        return TelemetryAssets.get(server).registered(center);
    }

    private static void finish(MinecraftServer server,String result) {
        finished=true;
        LogUtils.getLogger().info("ORBITAL_LOOP PASS {}",result);
        server.halt(false);
    }

    private static void check(boolean ok,String message) {
        if (!ok) throw new IllegalStateException(message);
    }
}
