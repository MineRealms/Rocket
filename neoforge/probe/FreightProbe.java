package test;

import cn.minerealms.ImmersiveAstra.freight.*;
import cn.minerealms.ImmersiveAstra.elevator.*;
import cn.minerealms.ImmersiveAstra.hv.*;
import cn.minerealms.ImmersiveAstra.launch.HvLayout;
import cn.minerealms.ImmersiveAstra.launch.LaunchComplexMachine;
import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import cn.minerealms.ImmersiveAstra.station.HeavyCargoBerth;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetrySystems;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.data.block.GTBlocks;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;

/** Runs only on the isolated flight test server. No test dispatch or delivery shortcuts in production. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "gcyr")
public final class FreightProbe {
    private static boolean liftProbeDone;
    private static ServerPlayer liftOperator;

    @net.neoforged.bus.api.SubscribeEvent
    public static void runLiftOnly(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        if (liftProbeDone || !Boolean.getBoolean("astra.liftFreightProbe")) return;
        var world = event.getServer().overworld();
        try {
            if (liftOperator == null) {
                liftOperator = new ServerPlayer(event.getServer(), world, new com.mojang.authlib.GameProfile(
                        UUID.randomUUID(), "AstraLiftFreight"), net.minecraft.server.level.ClientInformation.createDefault());
                liftOperator.connection = new net.minecraft.server.network.ServerGamePacketListenerImpl(event.getServer(),
                        new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND) {
                            private final io.netty.channel.Channel local = new io.netty.channel.embedded.EmbeddedChannel();
                            @Override public io.netty.channel.Channel channel() { return local; }
                        }, liftOperator, net.minecraft.server.network.CommonListenerCookie.createInitial(liftOperator.getGameProfile(), false)) {
                    @Override public void send(net.minecraft.network.protocol.Packet<?> packet) {}
                };
                liftOperator.setPos(6.5, 208, -76.5);
                world.addNewPlayer(liftOperator);
                liftOperator.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
                flight = 2;
            }
            if (lift(world, liftOperator)) {
                liftProbeDone = true;
                System.out.println("ASTRA_PROBE_PASS elevator freight");
            }
        } catch (Throwable error) {
            liftProbeDone = true;
            error.printStackTrace();
            System.out.println("ASTRA_PROBE_FAIL");
        }
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError("Freight: " + message);
    }

    private static ItemStack parcel(int count) {
        var item = new ItemStack(Items.COPPER_INGOT, count);
        item.set(DataComponents.CUSTOM_NAME, Component.literal("S-0 / 301"));
        return item;
    }

    private static void port(ServerLevel world, ServerPlayer owner, BlockPos pos, boolean send) {
        var block = send ? FreightBlocks.SEND.get() : FreightBlocks.RECEIVE.get();
        world.setBlockAndUpdate(pos, block.defaultBlockState());
        block.setPlacedBy(world, pos, world.getBlockState(pos), owner, new ItemStack(block));
    }

    private static FreightData reload(FreightData data, ServerLevel world) {
        try {
            var load = FreightData.class.getDeclaredMethod("load", CompoundTag.class, HolderLookup.Provider.class);
            load.setAccessible(true);
            return (FreightData) load.invoke(null, data.save(new CompoundTag(), world.registryAccess()), world.registryAccess());
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }

    private static CompoundTag savedPort(FreightData data, ServerLevel world, BlockPos pos) {
        for (Tag value : data.save(new CompoundTag(), world.registryAccess()).getList("Ports", Tag.TAG_COMPOUND)) {
            var node = (CompoundTag) value;
            if (node.getBoolean("Present") && new FreightAddress(world, pos).equals(FreightAddress.read(node.getCompound("Address"))))
                return node;
        }
        throw new AssertionError("Port not saved " + pos);
    }

    public static void test(ServerLevel level, ServerPlayer player) {
        var data = FreightData.get(level.getServer());
        var source = new BlockPos(9, 221, -9);
        var target = source.east();
        port(level, player, source, true);
        port(level, player, target, false);
        var input = level.getCapability(Capabilities.ItemHandler.BLOCK, source, Direction.UP);
        var output = level.getCapability(Capabilities.ItemHandler.BLOCK, target, Direction.UP);
        var tank = level.getCapability(Capabilities.FluidHandler.BLOCK, source, Direction.DOWN);
        var drain = level.getCapability(Capabilities.FluidHandler.BLOCK, target, Direction.DOWN);
        check(input != null && output != null && tank != null && drain != null, "missing port capabilities");
        check(input.insertItem(0, parcel(9), true).isEmpty() && input.getStackInSlot(0).isEmpty(), "simulated insertion");
        check(input.insertItem(0, parcel(9), false).isEmpty() && input.extractItem(0, 1, false).isEmpty()
                && output.insertItem(0, parcel(3), false).getCount() == 3, "port direction");
        check(tank.fill(new FluidStack(Fluids.WATER, 1200), FluidAction.EXECUTE) == 1200
                && tank.drain(1, FluidAction.EXECUTE).isEmpty()
                && drain.fill(new FluidStack(Fluids.WATER, 1), FluidAction.EXECUTE) == 0, "fluid direction");
        check(FreightFilter.parse("fluid:minecraft:water").matches(tank.getFluidInTank(0))
                && FreightFilter.parse("minecraft:copper_ingot").matches(input.getStackInSlot(0))
                && FreightFilter.parse("fluid:#minecraft:water").registered()
                && FreightFilter.parse("NOT A KEY") == null, "filter parsing");
        var before = savedPort(data, level, source);
        check(before.equals(savedPort(reload(data, level), level, source)), "port NBT round trip");
        level.removeBlock(source, false);
        level.removeBlock(target, false);
        check(input.getStackInSlot(0).isEmpty() && tank.getTankCapacity(0) == 0, "stale capability after removal");
        System.out.println("ASTRA_FREIGHT_PORTS_OK");
    }

    private static int flight;
    private static int elapsed;
    private static UUID request, receiver;
    private static BlockPos pad, source, destination;
    private static LaunchComplexMachine machine;
    private static ReturnDockMachine dock;
    private static EnergyHatchPartMachine power;
    private static boolean reserved, atOrbit, checkedPower;
    private static int amount;

    private static void place(ServerLevel world, ServerPlayer owner, BlockPos pos, Block block, boolean controller) {
        var snapshot = controller ? BlockSnapshot.create(world.dimension(), world, pos) : null;
        world.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
        if (!controller) return;
        var machine = MetaMachine.getMachine(world, pos);
        check(machine != null, "controller placement " + block);
        machine.setFrontFacing(Direction.NORTH);
        machine.setOwnerUUID(owner.getUUID());
        TelemetryAssets.placed(new BlockEvent.EntityPlaceEvent(snapshot, world.getBlockState(pos.below()), owner));
        check(TelemetryAssets.get(world.getServer()).registered(world, pos) != null, "controller registration");
    }

    private static void build(ServerLevel level, ServerPlayer owner, HvVehicle type) {
        boolean heavy = type == HvVehicle.H40;
        pad = new BlockPos(heavy ? 82 : -56, 208, 8);
        var layout = HvLayout.pad(type);
        var controller = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("immersiveastra:gt_" + type.assetDirectory + "_launch_pad")).orElseThrow();
        for (var cell : layout.cells()) {
            var pos = pad.offset(cell.x() - layout.controllerX(), cell.y() - 1, cell.z());
            Block block = switch (cell.symbol()) {
                case 'C' -> GTBlocks.CASING_STEEL_SOLID.get();
                case 'I' -> GTMachines.ITEM_IMPORT_BUS[GTValues.HV].getBlock();
                case 'F' -> GTMachines.FLUID_IMPORT_HATCH[GTValues.HV].getBlock();
                case 'O' -> GTMachines.ITEM_EXPORT_BUS[GTValues.HV].getBlock();
                case 'E' -> GTMachines.ENERGY_INPUT_HATCH[GTValues.HV].getBlock();
                default -> Blocks.AIR;
            };
            if (!block.defaultBlockState().isAir() || !level.isEmptyBlock(pos)) place(level, owner, pos, block, false);
        }
        place(level, owner, pad, controller, true);
        machine = (LaunchComplexMachine) MetaMachine.getMachine(level, pad);
        var space = level.getServer().getLevel(SpaceRuntime.SPACE);
        var center = StationSystems.ownedStation(owner, space);
        var station = StationSystems.stationAt(space, center);
        check(station != null && station.ready() && station.orbiting("earth"), "space station unavailable");
        if (heavy) {
            var collar = HeavyCargoBerth.collar(station);
            for (int z = -1; z <= 1; z++) for (int y = -1; y <= 1; y++)
                if (z != 0 || y != 0) space.setBlockAndUpdate(collar.offset(0, y, z), GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get().defaultBlockState());
            check(HeavyCargoBerth.ready(space, station), "heavy orbital collar");
            source = center.north(2);
            destination = pad.north(19);
            port(space, owner, source, true);
            buildDock(level, owner, destination.north());
        } else {
            source = pad.north(3);
            destination = center.south(2);
            port(level, owner, source, true);
            port(space, owner, destination, false);
        }
    }

    private static void buildDock(ServerLevel world, ServerPlayer player, BlockPos core) {
        BlockPos hatch = null;
        for (int z = 0; z < 13; z++) {
            var rows = ReturnDock.heavyAisle(z);
            for (int y = 0; y < rows.length; y++) for (int x = 0; x < rows[y].length(); x++) {
                var pos = core.offset(x - 6, y - 1, z);
                char symbol = rows[y].charAt(x);
                if (symbol == 'B') { port(world, player, pos, false); continue; }
                if (symbol == 'P' && hatch == null) hatch = pos;
                var block = switch (symbol) {
                    case 'P', 'C' -> pos.equals(hatch) ? GTMachines.ENERGY_INPUT_HATCH[GTValues.IV].getBlock() : GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get();
                    case 'D' -> GTBlocks.CASING_STAINLESS_CLEAN.get();
                    case 'L' -> TelemetrySystems.LIGHT.get();
                    default -> Blocks.AIR;
                };
                if (!block.defaultBlockState().isAir() || !world.isEmptyBlock(pos)) place(world, player, pos, block, false);
            }
        }
        place(world, player, core, ReturnDock.heavyDefinition().getBlock(), true);
        dock = (ReturnDockMachine)MetaMachine.getMachine(world, core);
        power = (EnergyHatchPartMachine)MetaMachine.getMachine(world, hatch);
    }

    private static void click(ServerLevel world, ServerPlayer player, ItemStack linker, BlockPos pos) {
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var context = new UseOnContext(world, player, InteractionHand.MAIN_HAND, linker, hit);
        check(linker.getItem().onItemUseFirst(linker, context).consumesAction(), "link rejected at " + pos);
    }

    private static void configure(ServerLevel level, ServerPlayer player, HvVehicle type) {
        boolean heavy = type == HvVehicle.H40;
        var input = (ItemBusPartMachine) MetaMachine.getMachine(level, pad.west(type.foundationWidth() / 2));
        input.getInventory().setStackInSlot(0, new ItemStack(Propulsion.flightKit(type, HvPropulsion.CHEMICAL)));
        order(level, player, heavy);
    }

    private static void order(ServerLevel level, ServerPlayer player, boolean heavy) {
        var world = level.getServer().getLevel(SpaceRuntime.SPACE);
        var data = FreightData.get(level.getServer());
        var from = heavy ? world : level;
        var to = heavy ? level : world;
        amount = heavy ? 125 : 7;
        if (heavy) check(from.getCapability(Capabilities.FluidHandler.BLOCK, source, Direction.DOWN)
                .fill(new FluidStack(Fluids.WATER, amount), FluidAction.EXECUTE) == amount, "fluid supply");
        else check(from.getCapability(Capabilities.ItemHandler.BLOCK, source, Direction.UP)
                .insertItem(0, parcel(amount), false).isEmpty(), "item supply");
        var linker = new ItemStack(FreightBlocks.LINKER.get());
        click(from, player, linker, source);
        click(level, player, linker, pad);
        click(to, player, linker, destination);
        receiver = savedPort(data, to, destination).getUUID("Id");
        try {
            // The menu writes this field from a client ghost slot. Keep that one edit local to the probe.
            var route = FreightData.class.getDeclaredMethod("route", UUID.class);
            route.setAccessible(true);
            var row = route.invoke(data, receiver);
            var filter = row.getClass().getDeclaredField("filter");
            filter.setAccessible(true);
            filter.set(row, FreightFilter.parse(heavy ? "fluid:minecraft:water" : "minecraft:copper_ingot"));
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
        request = UUID.randomUUID();
        var actor = player.getUUID();
        check(!data.requestShipment(level.getServer(), receiver, UUID.randomUUID(), request, amount, 2400), "stranger placed order");
        check(data.requestShipment(level.getServer(), receiver, actor, request, amount, 2400), "order rejected");
        if (flight >= 2) {
            var lift = ElevatorRoutes.freightSite(level.getServer(), pad);
            check(lift != null && lift.independent() && data.stationLabel(level.getServer(), receiver).contains(lift.label()),
                    "freight view did not identify its physical lift");
            check(data.requestShipment(level.getServer(), receiver, actor, request, amount, 2400)
                    && !data.requestShipment(level.getServer(), receiver, actor, request, amount + 1, 2400), "elevator operation replay");
            return;
        }
        var station = StationSystems.stationAt(world, heavy ? source : destination);
        check(station != null && data.stationBusy(level.getServer(), station.id), "pending freight not protected");
        String display = heavy ? "广寒 货运港" : "天宫一号";
        try {
            int result = level.getServer().getCommands().getDispatcher().execute("ia station " + station.id
                    + " rename " + display, player.createCommandSourceStack().withPermission(0));
            check(result == 1 && display.equals(station.name()), "rename");
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { throw new AssertionError(e); }
        check(data.stationLabel(level.getServer(), receiver).contains(display), "freight station display");
        check(data.displayViews(level.getServer(), actor::equals).stream().anyMatch(v ->
                v.id().equals(receiver) && v.name().contains(display)), "renamed route view");
        if (!heavy) TelemetryProbe.test(level, player);
        System.out.println("ASTRA_ROUTE_NAME_OK " + display + " " + station.id);
        check(data.requestShipment(level.getServer(), receiver, actor, request, amount, 2400)
                && !data.requestShipment(level.getServer(), receiver, actor, request, amount + 1, 2400), "operation replay");
    }

    /** Call once each server tick after the crew has returned from the fully commissioned S-0. */
    public static boolean testFlights(ServerLevel level, ServerPlayer player) {
        if (flight >= 2) return lift(level, player);
        boolean heavy = flight == 1;
        var type = heavy ? HvVehicle.H40 : HvVehicle.C20;
        if (++elapsed == 1) { build(level, player, type); return false; }
        var server = level.getServer();
        var space = server.getLevel(SpaceRuntime.SPACE);
        var data = FreightData.get(server);
        var actor = player.getUUID();
        if (elapsed > 300) throw new AssertionError("Cargo timeout " + type + " pad=" + machine.isFormed() +
                " status=" + machine.status() + " dock=" + (dock != null && dock.isFormed()) + " " + data.views(actor::equals));
        if (!machine.isFormed() && machine.checkPatternWithTryLock()) machine.onStructureFormed();
        if (heavy && !dock.isFormed() && dock.checkPatternWithTryLock()) dock.onStructureFormed();
        if (!machine.isFormed() || heavy && !dock.isFormed()) return false;
        if (request == null) { configure(level, player, type); return false; }
        var order = data.shipment(request, actor);
        check(order != null && (!order.closed() || order.succeeded()), "dispatch failed " + order);
        if (order.vehicle() == null) return false;
        if (!reserved) {
            var save = reload(data, level);
            check(save.shipment(request, actor).equals(order) && !order.received(), "reservation persistence");
            check(save.views(actor::equals).stream().anyMatch(v -> v.id().equals(receiver) && v.pending() == amount), "manifest persistence");
            reserved = true;
        }
        var craft = machine.craft();
        if (craft != null) {
            check(craft.vehicle() == type && craft.isFreight() && !craft.isCrewed(), "incorrect carrier");
            if (craft.level() == space) atOrbit = true;
            for (int t = 0; t < 120 && !craft.staged() && !craft.isRemoved() && !craft.landed(); t++) craft.tick();
            if (heavy && craft.landed() && !checkedPower) {
                check(craft.landedAtFreightDock() && !data.signedShipment(order.vehicle(), actor), "unpowered dock released cargo");
                check(power.energyContainer.addEnergy(32768) == 32768, "dock charging");
                checkedPower = true;
            }
        }
        if (!order.closed()) return false;
        check(atOrbit && data.signedShipment(order.vehicle(), actor) && data.pickedUpShipment(order.vehicle(), actor),
                "missing flight or cargo signature");
        check(!data.signedShipment(order.vehicle(), UUID.randomUUID()), "leaked signature");
        var save = reload(data, level);
        check(save.shipment(request, actor).succeeded() && save.signedShipment(order.vehicle(), actor), "receipt lost on save");
        check(save.views(actor::equals).stream().anyMatch(v -> v.id().equals(receiver) && v.delivered() == amount
                && v.pending() == 0 && v.trips() == 1), "duplicate or incomplete delivery");
        if (heavy) {
            check(checkedPower && power.energyContainer.getEnergyStored() == 0, "dock EU accounting");
            var tank = level.getCapability(Capabilities.FluidHandler.BLOCK, destination, Direction.DOWN);
            var fluid = tank.drain(16000, FluidAction.EXECUTE);
            check(fluid.is(Fluids.WATER) && fluid.getAmount() == amount && tank.drain(1, FluidAction.EXECUTE).isEmpty(), "fluid delivery");
        } else {
            var bus = space.getCapability(Capabilities.ItemHandler.BLOCK, destination, Direction.UP);
            var actual = bus.extractItem(0, 64, false);
            check(ItemStack.matches(actual, parcel(amount)) && bus.extractItem(0, 1, false).isEmpty(), "parcel components or amount");
        }
        System.out.println("ASTRA_FREIGHT_FLIGHT_OK " + type + " amount=" + amount);
        request = null;
        elapsed = 0;
        reserved = atOrbit = false;
        flight++;
        return false;
    }
    private static ElevatorTerminalMachine liftBase, liftOrbit;
    private static ElevatorRoutes lifts;
    private static boolean sawEmptyLeg, sawCargoLeg;
    private static long sentAt;
    private static boolean descending, returnCase, clogged, returningLeg;
    private static BlockPos orbitTerminal;
    private static UUID liftReceiver;
    private static BlockPos orbitalEnergy;
    private static boolean bridgeCheck;

    private static ElevatorTerminalMachine terminal(ServerLevel world, ServerPlayer owner, BlockPos core, boolean base)
            throws ReflectiveOperationException {
        var layout = base ? ElevatorTerminalLayout.GROUND : ElevatorTerminalLayout.ORBIT;
        var slice = ElevatorTerminalLayout.class.getDeclaredMethod("slice", int.class);
        slice.setAccessible(true);
        for (int z = 0; z < (base ? 33 : 17); z++) {
            var rows = (String[]) slice.invoke(layout, z);
            for (int y = 0; y < rows.length; y++) for (int x = 0; x < rows[y].length(); x++) {
                var pos = core.offset(x - (base ? 13 : 10), y - 1, z);
                char cell = rows[y].charAt(x);
                if (cell != 'C' && cell != 'P' && cell != 'R') continue;
                if (!base && orbitalEnergy == null && cell == 'P') {
                    world.setBlock(pos, GTMachines.ENERGY_INPUT_HATCH[GTValues.IV].getBlock().defaultBlockState(), Block.UPDATE_CLIENTS);
                    orbitalEnergy = pos;
                } else {
                    var casing = cell == 'C' ? GTBlocks.CASING_STEEL_SOLID.get() : GTBlocks.CASING_STAINLESS_CLEAN.get();
                    world.setBlock(pos, casing.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
        var name = base ? "space_elevator_ground_terminal" : "space_elevator_orbit_terminal";
        var block = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("immersiveastra:" + name)).orElseThrow();
        world.setBlockAndUpdate(core, block.defaultBlockState());
        var terminal = (ElevatorTerminalMachine) MetaMachine.getMachine(world, core);
        terminal.setFrontFacing(Direction.NORTH);
        terminal.setOwnerUUID(owner.getUUID());
        return terminal;
    }

    private static boolean lift(ServerLevel ground, ServerPlayer player) {
        var server = ground.getServer();
        var space = server.getLevel(SpaceRuntime.SPACE);
        var center = StationSystems.ownedStation(player, space);
        var station = center == null ? null : StationSystems.stationAt(space, center);
        var data = FreightData.get(server);
        var actor = player.getUUID();
        try {
            if (++elapsed == 1) {
                pad = new BlockPos(6, 205, -72);
                liftBase = terminal(ground, player, pad, true);
                source = pad.north(3);
                port(ground, player, source, true);
                return false;
            }
            if (elapsed > 4300) throw new AssertionError("Lift timeout " + liftBase.isFormed() + "/" + (liftOrbit != null && liftOrbit.isFormed())
                    + " " + data.views(actor::equals));
            if (request == null) {
                if (!liftBase.isFormed() && liftBase.checkPatternWithTryLock()) liftBase.onStructureFormed();
                if (!liftBase.isFormed()) return false;
                if (liftOrbit == null) {
                    var get = ElevatorRoutes.class.getDeclaredMethod("get", ServerLevel.class);
                    get.setAccessible(true);
                    lifts = (ElevatorRoutes)get.invoke(null, ground);
                    var allocate = ElevatorRoutes.class.getDeclaredMethod("allocateIndependent", ServerPlayer.class,
                            ServerLevel.class, BlockPos.class, ElevatorTerminalLayout.class);
                    allocate.setAccessible(true);
                    allocate.invoke(lifts, player, space, pad, ElevatorTerminalLayout.GROUND);
                    var routes = lifts.save(new CompoundTag(), ground.registryAccess()).getList("Routes", Tag.TAG_COMPOUND);
                    CompoundTag route = null;
                    for (var entry : routes) {
                        var candidate = (CompoundTag)entry;
                        if (candidate.getLong("Ground") == pad.asLong()) route = candidate;
                    }
                    check(route != null && route.hasUUID("Id") && (station == null ? !route.hasUUID("Service")
                            : route.getUUID("Service").equals(station.id)), "independent route association");
                    var site = BlockPos.of(route.getLong("Site"));
                    var orbit = BlockPos.of(route.getLong("Orbit"));
                    orbitTerminal = orbit;
                    destination = orbit.offset(4, 1, -4);
                    var allocation = ElevatorRoutes.siteAt(space,site.getX(),site.getZ());
                    check(allocation != null && allocation.id().equals(route.getUUID("Id"))
                            && (center == null || allocation.area().hasClearance(new cn.minerealms.ImmersiveAstra.core.station.StationRegions.Area(
                                    center.getX(),center.getZ()))), "independent orbit site spacing");
                    liftOrbit = terminal(space, player, orbit, false);
                    port(space, player, destination, false);
                }
                if (!liftOrbit.isFormed() && liftOrbit.checkPatternWithTryLock()) liftOrbit.onStructureFormed();
                if (!liftOrbit.isFormed()) return false;
                var lift = ElevatorRoutes.freightSite(server, pad);
                check(lift != null && lift.independent() && ElevatorRoutes.freightSnapshot(server, lift),
                        "light elevator not paired");
                order(ground, player, false);
                signalRelay(ground, space, player, source, destination);
                sentAt = ground.getGameTime();
                System.out.println("ASTRA_LIFT_FREIGHT_SENT " + request);
                return false;
            }
            var row = data.shipment(request, actor);
            check(row != null && row.vehicle() == null && (!row.closed() || row.succeeded()
                    || returnCase && row.status().equals("elevator_partial_return")), "elevator order " + row);
            if (returnCase) {
                if (!verifyLiftReturn(ground, space, data, row)) return false;
                if (!bridgeCheck) {
                    var energy = (EnergyHatchPartMachine) MetaMachine.getMachine(space, orbitalEnergy);
                    check(energy != null && energy.energyContainer.addEnergy(350_000) >= 208_000, "independent lift energy input");
                    ShuttleProbe.testLiftBridge(space, player, ElevatorRoutes.freightSite(server, pad), energy);
                    bridgeCheck = true;
                }
                return true;
            }
            if (!row.closed()) {
                if (elapsed % 20 != 0) return false;
                for (var entry : lifts.save(new CompoundTag(), ground.registryAccess()).getList("Routes", Tag.TAG_COMPOUND)) {
                    for (var item : ((CompoundTag)entry).getList("Orders", Tag.TAG_COMPOUND)) {
                        var lease = (CompoundTag)item;
                        if (!lease.getUUID("Id").equals(request)) continue;
                        check((lease.getInt("Lane") & 1) == 1, "elevator reserved passenger lane");
                        if (lease.getBoolean("Up") != descending) sawCargoLeg = true;
                        else sawEmptyLeg = true;
                    }
                }
                return false;
            }
            long duration = ground.getGameTime() - sentAt;
            check(sawCargoLeg && duration >= (descending ? 560 : 1120) && (descending || sawEmptyLeg),
                    "empty leg, loaded leg or docking time omitted " + duration);
            check(!ElevatorRoutes.loadedLeg(server, request, !descending)
                    && reload(data, ground).shipment(request, actor).succeeded(), "lift lease or receipt");
            if (!descending) {
                var bus = space.getCapability(Capabilities.ItemHandler.BLOCK, destination, Direction.UP);
                check(ItemStack.matches(bus.extractItem(0, 64, false), parcel(amount))
                        && bus.extractItem(0, 1, false).isEmpty(), "elevator item components or count");
                System.out.println("ASTRA_LIFT_FREIGHT_UP_OK ticks=" + duration + " amount=" + amount);
                descending = true;
                sawEmptyLeg = sawCargoLeg = false;
                source = orbitTerminal.offset(7, 1, -4);
                destination = pad.offset(7, 0, -4);
                port(space, player, source, true);
                port(ground, player, destination, false);
                var tank = space.getCapability(Capabilities.FluidHandler.BLOCK, source, Direction.DOWN);
                check(tank.fill(new FluidStack(Fluids.WATER, 145), FluidAction.EXECUTE) == 145, "elevator fluid source");
                var linker = new ItemStack(FreightBlocks.LINKER.get());
                click(space, player, linker, source);
                click(ground, player, linker, pad);
                click(ground, player, linker, destination);
                var target = savedPort(data, ground, destination).getUUID("Id");
                liftReceiver = target;
                var routeRecord = method(FreightData.class, "route", UUID.class).invoke(data, target);
                field(routeRecord, "filter", FreightFilter.parse("fluid:minecraft:water"));
                field(routeRecord, "maxBatch", 16000);
                request = UUID.randomUUID();
                amount = 125;
                check(!data.requestShipment(server, target, actor, request, 8001, 2000), "UV accepted oversized fluid load");
                check(data.requestShipment(server, target, actor, request, amount, 2000), "fluid downlink request");
                sentAt = ground.getGameTime();
                return false;
            }
            var tank = ground.getCapability(Capabilities.FluidHandler.BLOCK, destination, Direction.DOWN);
            var fluid = tank.drain(amount, FluidAction.EXECUTE);
            var remaining = space.getCapability(Capabilities.FluidHandler.BLOCK, source, Direction.DOWN);
            check(fluid.is(Fluids.WATER) && fluid.getAmount() == amount && tank.drain(1, FluidAction.EXECUTE).isEmpty()
                    && remaining.getFluidInTank(0).getAmount() == 20, "elevator downlink conserves fluid");
            System.out.println("ASTRA_LIFT_FREIGHT_DOWN_OK ticks=" + duration + " amount=" + amount);
            check(remaining.fill(new FluidStack(Fluids.WATER, amount), FluidAction.EXECUTE) == amount, "refill return fixture");
            request = UUID.randomUUID();
            check(data.requestShipment(server, liftReceiver, actor, request, amount, 2400), "backpressure request");
            returnCase = true;
            return false;
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }

    private static boolean verifyLiftReturn(ServerLevel ground, ServerLevel space, FreightData data, FreightData.ShipmentView row)
            throws ReflectiveOperationException {
        var server = ground.getServer();
        if (!clogged && ElevatorRoutes.loadedLeg(server, request, false)) {
            var port = method(FreightData.class, "port", FreightAddress.class).invoke(data, new FreightAddress(ground, destination));
            var field = port.getClass().getDeclaredField("tank");
            field.setAccessible(true);
            var tank = (net.neoforged.neoforge.fluids.capability.templates.FluidTank) field.get(port);
            check(tank.fill(new FluidStack(Fluids.WATER, 15980), FluidAction.EXECUTE) == 15980, "blocked return fixture");
            clogged = true;
        }
        if (clogged && ElevatorRoutes.loadedLeg(server, request, true) && row.signedAmount() == 20) returningLeg = true;
        if (!row.closed()) {
            if (row.signedAmount() == 20 && row.status().equals("elevator_partial")) {
                var pending = FreightData.class.getDeclaredField("orders");
                pending.setAccessible(true);
                var order = ((java.util.Map<?, ?>) pending.get(data)).get(liftReceiver);
                // Move the deadline forward after real partial unloading; both cargo legs still run normally.
                field(order, "unloadDeadline", ground.getGameTime());
            }
            return false;
        }
        var target = ground.getCapability(Capabilities.FluidHandler.BLOCK, destination, Direction.DOWN);
        var sourceTank = space.getCapability(Capabilities.FluidHandler.BLOCK, source, Direction.DOWN);
        check(clogged && returningLeg && row.signedAmount() == 20 && !row.received()
                        && target.getFluidInTank(0).getAmount() == 16000 && sourceTank.getFluidInTank(0).getAmount() == 125,
                "actual partial unload plus remaining reverse cabin freight");
        check(!ElevatorRoutes.loadedLeg(server, request, true) && !ElevatorRoutes.loadedLeg(server, request, false),
                "return leg released its lane");
        System.out.println("ASTRA_LIFT_FREIGHT_OK full ascent, descent, partial unload, actual return, conservation");
        return true;
    }

    private static void signalRelay(ServerLevel ground, ServerLevel space, ServerPlayer player, BlockPos source, BlockPos destination)
            throws ReflectiveOperationException {
        BlockPos inputWire = source.west();
        BlockPos tx = source.west(2);
        BlockPos outputWire = destination.west();
        BlockPos rx = destination.west(2);
        var relay = FreightBlocks.RELAY.get();
        for (var entry : java.util.Map.of(ground, tx, space, rx).entrySet()) {
            entry.getKey().setBlockAndUpdate(entry.getValue(), relay.defaultBlockState());
            relay.setPlacedBy(entry.getKey(), entry.getValue(), relay.defaultBlockState(), player, new ItemStack(relay));
        }
        var transmitter = ground.getBlockEntity(tx);
        var receiver = space.getBlockEntity(rx);
        field(transmitter, "channel", "elevator_probe");
        field(receiver, "channel", "elevator_probe");
        field(receiver, "relayReceiver", true);
        var data = FreightData.get(ground.getServer());
        var supply = method(FreightData.class, "port", FreightAddress.class).invoke(data, new FreightAddress(ground, source));
        field(supply, "filter", FreightFilter.parse("minecraft:copper_ingot"));
        var signal = Class.forName("cn.minerealms.ImmersiveAstra.freight.FreightSignal");
        var tile = Class.forName("cn.minerealms.ImmersiveAstra.freight.FreightPortBlockEntity");
        var heartbeat = method(signal, "heartbeat", tile, ServerLevel.class);
        var permit = method(signal, "permits", ServerLevel.class, BlockPos.class, UUID.class);
        var operator = player.getUUID();
        var coil = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("immersiveastra", "signal_wire_coil")), 8);
        player.setShiftKeyDown(false);
        click(ground, player, coil, source);
        click(ground, player, coil, tx);
        click(space, player, coil, rx);
        click(space, player, coil, destination);
        check(ground.isEmptyBlock(inputWire) && space.isEmptyBlock(outputWire), "wire span occupied a block");
        heartbeat.invoke(null, transmitter, ground);
        check(Boolean.TRUE.equals(permit.invoke(null, space, destination, operator)), "relay failed across dimensions");
        check(Boolean.FALSE.equals(permit.invoke(null, space, destination, UUID.randomUUID())), "foreign dispatcher read freight signal");
        field(transmitter, "owner", UUID.randomUUID());
        check(Boolean.FALSE.equals(permit.invoke(null, space, destination, operator)), "stale sender ownership retained signal");
        field(transmitter, "owner", operator);
        var operation = Class.forName("cn.minerealms.ImmersiveAstra.freight.FreightSignal$Operation");
        for (var value : operation.getEnumConstants()) if (value.toString().equals("BELOW")) field(receiver, "operation", value);
        click(ground, player, coil, tx);
        player.setShiftKeyDown(true);
        click(ground, player, coil, source);
        player.setShiftKeyDown(false);
        check(Boolean.FALSE.equals(permit.invoke(null, space, destination, operator)), "broken wire treated as stock zero");
        click(ground, player, coil, source);
        click(ground, player, coil, tx);
        field(receiver, "threshold", 64);
        check(Boolean.TRUE.equals(permit.invoke(null, space, destination, operator)), "restored relay did not recover");
        var id = savedPort(data, space, destination).getUUID("Id");
        field(method(FreightData.class, "route", UUID.class).invoke(data, id), "requireSignal", true);
        System.out.println("ASTRA_LIFT_SIGNAL_OK owner channel disconnect reconnect");
    }

    private static java.lang.reflect.Method method(Class<?> owner, String name, Class<?>... parameters)
            throws ReflectiveOperationException {
        var result = owner.getDeclaredMethod(name, parameters);
        result.setAccessible(true);
        return result;
    }

    private static void field(Object object, String name, Object value) throws ReflectiveOperationException {
        var target = object.getClass().getDeclaredField(name);
        target.setAccessible(true);
        target.set(object, value);
    }

}
