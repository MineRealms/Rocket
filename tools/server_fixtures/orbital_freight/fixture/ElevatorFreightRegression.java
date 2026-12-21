package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.elevator.ElevatorTrips;
import cn.minerealms.ImmersiveAstra.station.StationData;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

import java.util.UUID;

/** Drives dedicated freight lanes in the same fixture world as the passenger journeys. */
public final class ElevatorFreightRegression {
    private static int stage;
    private static long started;
    private static UUID order, receiver;
    private static BlockPos groundSource, groundReceiver, topSource, topReceiver;
    private static boolean sawFreight;

    public static boolean tick(ServerLevel ground, ServerLevel orbit, ServerPlayer operator, StationData.Station uv) {
        if (stage == 3) return true;
        var server = ground.getServer();
        var freight = FreightData.get(server);
        var actor = operator.getUUID();
        if (stage == 0) {
            require(uv.status == StationData.Status.READY && !uv.isHeavyElevator() && uv.owns(actor), "ordinary elevator ready");
            groundSource = uv.elevatorGround().offset(-22, 0, -7);
            groundReceiver = groundSource.south(6);
            topReceiver = uv.anchor().offset(18, 1, -16);
            topSource = topReceiver.south(4);
            place(ground, groundSource, FreightBlocks.SEND.get(), actor);
            place(orbit, topReceiver, FreightBlocks.RECEIVE.get(), actor);
            place(orbit, topSource, FreightBlocks.SEND.get(), actor);
            place(ground, groundReceiver, FreightBlocks.RECEIVE.get(), actor);
            FreightPort sourcePort = freight.port(new FreightAddress(ground, groundSource));
            sourcePort.filter = FreightFilter.parse("minecraft:copper_ingot");
            require(items(ground, groundSource).insertItem(0, parcel(17), false).isEmpty(), "ground stock insertion");
            receiver = link(ground, orbit, operator, groundSource, topReceiver, uv.elevatorGround(), sourcePort.filter);
            relay(ground, orbit, actor, groundSource, topReceiver);
            freight.route(receiver).requireSignal = true;
            freight.route(receiver).maxBatch = 500;
            order = UUID.randomUUID();
            require(!freight.requestShipment(server, receiver, actor, order, 291, 2400), "UV item capacity");
            require(freight.requestShipment(server, receiver, actor, order, 14, 2400), "upward order");
            started = ground.getGameTime();
            stage = 1;
            return false;
        }

        var receipt = freight.shipment(order, actor);
        require(receipt != null && (!receipt.closed() || receipt.succeeded()), "freight shipment state " + receipt);
        require(ground.getGameTime() - started < 1900, "elevator freight time limit " + receipt);
        if (ElevatorTrips.get(server).snapshot(uv).stream().anyMatch(cabin -> (cabin.lane() & 1) != 0 && cabin.remaining() > 0))
            sawFreight = true;
        if (!receipt.closed()) return false;

        long elapsed = ground.getGameTime() - started;
        require(sawFreight && elapsed >= 500, "freight did not use physical cabin legs");
        if (stage == 1) {
            var delivered = items(orbit, topReceiver).extractItem(0, 64, false);
            require(delivered.getCount() == 14 && ItemStack.isSameItemSameTags(delivered, parcel(1))
                    && items(ground, groundSource).getStackInSlot(0).getCount() == 3, "items and tags conserved on ascent");
            require(!freight.requestShipment(server, receiver, actor, order, 15, 2400), "replay rejected with changed amount");
            require(freight.requestShipment(server, receiver, actor, order, 14, 2400), "receipt idempotency");
            var fluid = FreightFilter.parse("fluid:minecraft:water");
            freight.port(new FreightAddress(orbit, topSource)).filter = fluid;
            require(tank(orbit, topSource).fill(new FluidStack(Fluids.WATER, 132), FluidAction.EXECUTE) == 132, "orbital tank input");
            receiver = link(orbit, ground, operator, topSource, groundReceiver, uv.elevatorGround(), fluid);
            freight.route(receiver).maxBatch = 16000;
            order = UUID.randomUUID();
            require(!freight.requestShipment(server, receiver, actor, order, 8001, 2400), "UV fluid capacity");
            require(freight.requestShipment(server, receiver, actor, order, 125, 2400), "downward order");
            started = ground.getGameTime();
            sawFreight = false;
            stage = 2;
            LogUtils.getLogger().info("ASTRA_ELEVATOR_FREIGHT_UP PASS 14 tagged items in {} ticks", elapsed);
            return false;
        }
        var delivered = tank(ground, groundReceiver).drain(999, FluidAction.EXECUTE);
        require(delivered.getFluid().isSame(Fluids.WATER) && delivered.getAmount() == 125
                && tank(orbit, topSource).getFluidInTank(0).getAmount() == 7 && receipt.signedAmount() == 125,
                "liquid conserved on descent and signed");
        require(items(orbit, topReceiver).getStackInSlot(0).isEmpty(), "no repeated delivery from replayed order");
        try { bridge(orbit, operator, uv); }
        catch (ReflectiveOperationException error) { throw new AssertionError("elevator bridge verification", error); }
        stage = 3;
        LogUtils.getLogger().info("ASTRA_ELEVATOR_FREIGHT PASS UV up/down, item tags, fluids, guarded relay and signed receipts");
        return true;
    }

    private static void bridge(ServerLevel level, ServerPlayer operator, StationData.Station lift) throws ReflectiveOperationException {
        var server = level.getServer();
        var actor = operator.getUUID();
        var station = StationData.get(server).reserve(actor, "Shuttle bridge verifier");
        station.status = StationData.Status.READY;
        station.energy = 500_000;
        station.fuel = 1800;
        station.oxidizer = 4000;
        lift.energy = Math.max(lift.energy, 500_000);
        for (var anchor : new BlockPos[]{station.anchor(), lift.anchor(), ElevatorTrips.shuttleController(lift)}) {
            for (int x = -64; x <= 48; x += 16) for (int z = -32; z <= 32; z += 16)
                level.getChunkAt(anchor.offset(x, 0, z));
        }
        var liftSend = lift.anchor().offset(24, 2, -12);
        var liftReceive = liftSend.south(4);
        var stationSend = station.anchor().offset(4, 1, 5);
        var stationReceive = stationSend.east(4);
        place(level, liftSend, FreightBlocks.SEND.get(), actor);
        place(level, liftReceive, FreightBlocks.RECEIVE.get(), actor);
        place(level, stationSend, FreightBlocks.SEND.get(), actor);
        place(level, stationReceive, FreightBlocks.RECEIVE.get(), actor);
        var data = FreightData.get(server);
        var sender = data.port(new FreightAddress(level, liftSend));
        var reverse = data.port(new FreightAddress(level, stationSend));
        sender.filter = FreightFilter.parse("minecraft:copper_ingot");
        reverse.filter = FreightFilter.parse("fluid:minecraft:water");
        sender.stock.setStackInSlot(0, parcel(11));
        reverse.tank.fill(new FluidStack(Fluids.WATER, 180), FluidAction.EXECUTE);
        UUID toStation = shuttleLink(level, operator, liftSend, stationReceive);
        UUID toLift = shuttleLink(level, operator, stationSend, liftReceive);
        require(data.stationLabel(server, toStation, actor).contains(lift.label()), "shuttle route identifies the lift");
        data = reloadBridge(level, data, null, 0);
        double before = lift.energy;
        data = flyBridge(level, data, toStation, actor, 9);
        require(before - lift.energy == 192_000, "shuttle paid its electrical round trip at the lift");
        require(data.port(new FreightAddress(level, stationReceive)).stock.getStackInSlot(0).getCount() == 9
                && data.port(new FreightAddress(level, liftSend)).stock.getStackInSlot(0).getCount() == 2,
                "item shuttle conserved lift and station stock");
        data = flyBridge(level, data, toLift, actor, 120);
        require(data.port(new FreightAddress(level, liftReceive)).tank.getFluidAmount() == 120
                && data.port(new FreightAddress(level, stationSend)).tank.getFluidAmount() == 60, "reverse fluid shuttle");
        require(FreightData.inWindow(22, 4, 17000) && !FreightData.inWindow(22, 4, 22000)
                && FreightData.inWindow(-1, 4, 0) && FreightData.agedPriority(3, 2400) == 5,
                "heavy cargo hours, midnight rollover and waiting priority");
        for (var pos : new BlockPos[]{liftSend, liftReceive, stationSend, stationReceive}) level.removeBlock(pos, false);
        LogUtils.getLogger().info("ASTRA_ELEVATOR_SHUTTLE PASS lift power, item shipment, reverse fluid shipment, timetable");
    }

    private static UUID shuttleLink(ServerLevel level, ServerPlayer operator, BlockPos source, BlockPos destination) {
        var card = new ItemStack(FreightBlocks.LINKER.get());
        boolean shifted = operator.isShiftKeyDown();
        operator.setShiftKeyDown(true);
        try {
            click(level, operator, destination, card);
            click(level, operator, source, card);
            click(level, operator, destination, card);
        } finally { operator.setShiftKeyDown(shifted); }
        return FreightData.get(level.getServer()).port(new FreightAddress(level, destination)).id;
    }

    private static FreightData flyBridge(ServerLevel level, FreightData data, UUID receiver, UUID owner, int count)
            throws ReflectiveOperationException {
        var server = level.getServer();
        var order = UUID.randomUUID();
        require(data.requestShipment(server, receiver, owner, order, count, 1600), "exact shuttle order");
        var tick = FreightData.class.getDeclaredMethod("update", MinecraftServer.class, FreightData.Route.class);
        tick.setAccessible(true);
        tick.invoke(data, server, data.route(receiver));
        require(data.shipment(order, owner).status().equals("shuttle_loading"),
                "shuttle staged " + data.shipment(order, owner).status());
        for (int wait : new int[]{100, 200, 1200, 300, 0, 200, 1200, 300}) {
            data = reloadBridge(level, data, order, wait);
            tick.invoke(data, server, data.route(receiver));
        }
        require(data.shipment(order, owner).succeeded(), "bridge signed and returned");
        return data;
    }

    private static FreightData reloadBridge(ServerLevel level, FreightData data, UUID order, int wait)
            throws ReflectiveOperationException {
        var saved = data.save(new CompoundTag());
        if (order != null) for (var value : saved.getList("Orders", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) value;
            if (order.equals(row.getUUID("Id")))
                row.getCompound("Shuttle").putLong("Since", level.getServer().overworld().getGameTime() - wait);
        }
        var load = FreightData.class.getDeclaredMethod("load", CompoundTag.class);
        load.setAccessible(true);
        return (FreightData) load.invoke(null, saved);
    }

    private static UUID link(ServerLevel from, ServerLevel to, ServerPlayer player, BlockPos source, BlockPos target,
                             BlockPos controller, FreightFilter filter) {
        var card = new ItemStack(FreightBlocks.LINKER.get());
        boolean shifted = player.isShiftKeyDown();
        player.setShiftKeyDown(false);
        try {
            click(from, player, source, card);
            click(from.getServer().overworld(), player, controller, card);
            click(to, player, target, card);
        } finally { player.setShiftKeyDown(shifted); }
        var data = FreightData.get(to.getServer());
        var port = data.port(new FreightAddress(to, target));
        var route = data.route(port.id);
        require(route != null && route.transport == FreightData.Transport.ELEVATOR && filter.equals(route.filter), "linked lift route");
        return port.id;
    }

    private static void click(ServerLevel level, ServerPlayer player, BlockPos pos, ItemStack card) {
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var context = new UseOnContext(level, player, InteractionHand.MAIN_HAND, card, hit) {};
        require(card.getItem().onItemUseFirst(card, context).consumesAction(), "freight linker at " + pos.toShortString());
    }

    public static void configureGate(ServerLevel level, BlockPos processor) {
        var tile = (FreightPortBlockEntity) level.getBlockEntity(processor);
        tile.metric = FreightSignal.Metric.IN_TRANSIT;
        tile.operation = FreightSignal.Operation.BELOW;
        tile.threshold = 1;
        tile.setChanged();
    }

    public static boolean permits(ServerLevel level, BlockPos target, UUID owner) {
        return FreightSignal.permits(level, target, owner);
    }

    private static void relay(ServerLevel ground, ServerLevel orbit, UUID owner, BlockPos source, BlockPos target) {
        var red = source.west();
        var green = target.east();
        var sender = place(ground, red.west(), FreightBlocks.RELAY.get(), owner);
        var receiver = place(orbit, green.east(), FreightBlocks.RELAY.get(), owner);
        require(sender != null && receiver != null, "LuV transmit and receive controllers");
        sender.channel = receiver.channel = "lift_freight_fixture";
        receiver.relayReceiver = true;
        receiver.operation = FreightSignal.Operation.BELOW;
        receiver.threshold = 128;
        var coil = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("immersiveastra", "signal_wire_coil"));
        var player = net.minecraftforge.common.util.FakePlayerFactory.get(ground,
                new com.mojang.authlib.GameProfile(owner, "WireTester"));
        var stack = new ItemStack(coil, 8);
        player.setShiftKeyDown(false);
        click(ground, player, source, stack);
        click(ground, player, sender.getBlockPos(), stack);
        click(orbit, player, receiver.getBlockPos(), stack);
        click(orbit, player, target, stack);
        require(ground.isEmptyBlock(red) && orbit.isEmptyBlock(green), "wire spans leave air intact");
        FreightSignal.heartbeat(sender, ground);
        require(FreightSignal.permits(orbit, target, owner), "live relay across dimensions");
        require(!FreightSignal.permits(orbit, target, UUID.randomUUID()), "different freight owner cannot read relay");
        sender.channel = "other_channel";
        require(!FreightSignal.permits(orbit, target, owner), "changed channel invalidates previous heartbeat");
        sender.channel = receiver.channel;
        click(ground, player, sender.getBlockPos(), stack);
        player.setShiftKeyDown(true);
        click(ground, player, source, stack);
        player.setShiftKeyDown(false);
        require(!FreightSignal.permits(orbit, target, owner), "disconnected coil must not read as zero");
        click(ground, player, source, stack);
        click(ground, player, sender.getBlockPos(), stack);
        require(FreightSignal.permits(orbit, target, owner), "relay reopened after wiring repair");
        LogUtils.getLogger().info("ASTRA_ELEVATOR_SIGNAL PASS cross-dimension LuV relay, channel and owner isolation, disconnect and recovery");
    }

    private static FreightPortBlockEntity place(ServerLevel level, BlockPos pos, Block block, UUID owner) {
        level.getChunkAt(pos);
        require(level.isEmptyBlock(pos), "fixture keeps structural cells untouched " + pos.toShortString());
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        if (level.getBlockEntity(pos) instanceof FreightPortBlockEntity tile) {
            tile.claim(owner);
            return tile;
        }
        return null;
    }

    private static net.minecraftforge.items.IItemHandler items(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos).getCapability(ForgeCapabilities.ITEM_HANDLER).orElseThrow(
                () -> new IllegalStateException("missing item bus"));
    }

    private static net.minecraftforge.fluids.capability.IFluidHandler tank(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos).getCapability(ForgeCapabilities.FLUID_HANDLER).orElseThrow(
                () -> new IllegalStateException("missing liquid bus"));
    }

    private static ItemStack parcel(int count) {
        return new ItemStack(Items.COPPER_INGOT, count).setHoverName(Component.literal("X-60 copper batch"));
    }

    private static void require(boolean yes, String reason) {
        if (!yes) throw new AssertionError("Elevator freight: " + reason);
    }

    private ElevatorFreightRegression() {}
}
