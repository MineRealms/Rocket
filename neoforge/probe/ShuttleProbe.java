package test;

import cn.minerealms.ImmersiveAstra.freight.FreightAddress;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorRoutes;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import cn.minerealms.ImmersiveAstra.freight.FreightBlocks;
import cn.minerealms.ImmersiveAstra.freight.FreightData;
import cn.minerealms.ImmersiveAstra.freight.FreightFilter;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import cn.minerealms.ImmersiveAstra.station.StationBerths;
import cn.minerealms.ImmersiveAstra.station.StationService;
import cn.minerealms.ImmersiveAstra.station.StationPassengerPorts;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import cn.minerealms.ImmersiveAstra.station.HeavyCargoBerth;
import com.gregtechceu.gtceu.data.block.GTBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.UUID;

@EventBusSubscriber(modid = "gcyr")
public final class ShuttleProbe {
    private static boolean done;

    @SubscribeEvent
    public static void testIsolated(ServerTickEvent.Post event) {
        if (done || !Boolean.getBoolean("astra.shuttleProbe")) return;
        done = true;
        try {
            var server = event.getServer();
            var space = server.getLevel(SpaceRuntime.SPACE);
            require(space != null, "fixture orbital dimension");
            var a = operator(space, "AstraShuttleA");
            var b = operator(space, "AstraShuttleB");
            claim(space, a);
            claim(space, b);
            test(space, a, b);
            WorkflowProbe.test(server.overworld(), operator(server.overworld(), "AstraWorkflow"));
            System.out.println("ASTRA_PROBE_PASS shuttle custody and workflow recovery");
        } catch (Throwable error) {
            error.printStackTrace();
            System.out.println("ASTRA_PROBE_FAIL");
        }
    }

    private static ServerPlayer operator(ServerLevel level, String name) {
        var server = level.getServer();
        var player = new ServerPlayer(server, level, new GameProfile(UUID.randomUUID(), name), ClientInformation.createDefault());
        player.connection = new ServerGamePacketListenerImpl(server, new Connection(PacketFlow.SERVERBOUND) {
            private final EmbeddedChannel local = new EmbeddedChannel();
            @Override public io.netty.channel.Channel channel() { return local; }
        }, player, CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
            @Override public void send(Packet<?> packet) {}
        };
        return player;
    }

    private static void claim(ServerLevel space, ServerPlayer player) throws ReflectiveOperationException {
        var type = Class.forName("cn.minerealms.ImmersiveAstra.station.StationIndex");
        var index = method(type, "get", ServerLevel.class).invoke(null, space);
        var position = (BlockPos) method(type, "allocate", ServerLevel.class).invoke(index, space);
        require(position != null && Boolean.TRUE.equals(method(type, "claim", UUID.class, BlockPos.class)
                .invoke(index, player.getUUID(), position)), "resolved station fixture");
    }

    public static void test(ServerLevel space, ServerPlayer sourceOperator, ServerPlayer destinationOperator) throws ReflectiveOperationException {
        var origin = station(space, sourceOperator);
        var target = station(space, destinationOperator);
        require(!origin.id.equals(target.id) && !sourceOperator.getUUID().equals(destinationOperator.getUUID()), "distinct station operators");
        supply(space, origin);
        supply(space, target);
        var server = space.getServer();
        var data = FreightData.get(server);
        var source = origin.anchor().offset(0, 1, 4);
        var receiver = target.anchor().offset(0, 1, 4);
        var reverseSource = target.anchor().offset(1, 1, 4);
        var reverseReceiver = origin.anchor().offset(1, 1, 4);
        place(space, sourceOperator, source, true);
        place(space, destinationOperator, receiver, false);
        place(space, destinationOperator, reverseSource, true);
        place(space, sourceOperator, reverseReceiver, false);
        select(data, space, source, "minecraft:copper_ingot");
        select(data, space, reverseSource, "fluid:minecraft:water");
        stock(data, space, source).setStackInSlot(0, parcel(30));
        tank(data, space, reverseSource).fill(new FluidStack(Fluids.WATER, 1800), execute());
        var itemTarget = authorize(space, sourceOperator, source, destinationOperator, receiver);
        var fluidTarget = authorize(space, destinationOperator, reverseSource, sourceOperator, reverseReceiver);
        set(route(data, itemTarget), "maxBatch", 500);
        set(route(data, fluidTarget), "maxBatch", 4000);
        require(data.shuttleClear(server, itemTarget, sourceOperator.getUUID()) == null, "sender cannot execute receiver's route");
        require(Boolean.TRUE.equals(data.shuttleClear(server, itemTarget, destinationOperator.getUUID())), "F1 ready");
        UUID itemOrder = UUID.randomUUID();
        UUID fluidOrder = UUID.randomUUID();
        data = restore(space, data, null, 0);
        require(!data.requestShipment(server, itemTarget, destinationOperator.getUUID(), itemOrder, 291, 1000), "overweight item dispatch");
        require(data.requestShipment(server, itemTarget, destinationOperator.getUUID(), itemOrder, 7, 1200), "item request");
        var verticalPath = BlockPos.containing(StationPassengerPorts.position(origin, StationBerths.Port.F1)).above(8);
        var previous = space.getBlockState(verticalPath);
        space.setBlockAndUpdate(verticalPath, Blocks.IRON_BLOCK.defaultBlockState());
        tick(space, data, itemTarget);
        require(data.shipment(itemOrder, destinationOperator.getUUID()).status().equals("shuttle_berth")
                        && stock(data, space, source).getStackInSlot(0).getCount() == 30,
                "obstructed approach must keep source stock intact");
        space.setBlockAndUpdate(verticalPath, previous);
        tick(space, data, itemTarget);
        require(stage(space, data, itemOrder).equals("LOADING"),
                "item escrow load (" + data.shipment(itemOrder, destinationOperator.getUUID()).status() + ")");
        require(stock(data, space, source).getStackInSlot(0).getCount() == 23, "items withdrawn once");
        require(Boolean.FALSE.equals(data.shuttleClear(server, fluidTarget, sourceOperator.getUUID())), "reverse flight waits for occupied berths");
        require(StationBerths.get(server).claim(origin.id, StationBerths.Port.F1).ship().equals(itemOrder), "source berth held");

        var output = stock(data, space, receiver);
        for (int slot = 0; slot < output.getSlots(); slot++) output.setStackInSlot(slot, new ItemStack(Items.IRON_INGOT, 64));
        output.setStackInSlot(0, parcel(61));
        for (int wait : new int[]{100, 200, 1200, 300, 0}) {
            data = restore(space, data, itemOrder, wait);
            tick(space, data, itemTarget);
        }
        var partial = data.shipment(itemOrder, destinationOperator.getUUID());
        require(partial.signedAmount() == 3 && !partial.received() && !partial.closed(), "partial receipt after restart");
        require(stock(data, space, receiver).getStackInSlot(0).getCount() == 64, "component-sensitive deposit");
        for (int wait : new int[]{2400, 200, 1200, 300, 0}) {
            data = restore(space, data, itemOrder, wait);
            tick(space, data, itemTarget);
        }
        var settled = data.shipment(itemOrder, destinationOperator.getUUID());
        require(settled.closed() && settled.signedAmount() == 3 && settled.status().equals("shuttle_partial_return"), "remaining items returned");
        var returned = stock(data, space, source).getStackInSlot(0);
        require(returned.getCount() == 27 && ItemStack.isSameItemSameComponents(returned, parcel(1)), "item conservation and data components");
        require(data.requestShipment(server, itemTarget, destinationOperator.getUUID(), itemOrder, 7, 1200), "operation replay acknowledged");
        tick(space, data, itemTarget);
        require(stock(data, space, source).getStackInSlot(0).getCount() == 27, "operation replay cannot load again");
        require(!StationBerths.get(server).active(origin.id) && !StationBerths.get(server).active(target.id), "return releases both claims");

        require(!data.requestShipment(server, fluidTarget, sourceOperator.getUUID(), fluidOrder, 2901, 1200), "overweight fluid dispatch");
        require(data.requestShipment(server, fluidTarget, sourceOperator.getUUID(), fluidOrder, 1200, 1200), "reverse fluid request");
        tick(space, data, fluidTarget);
        require(stage(space, data, fluidOrder).equals("LOADING"),
                "reverse liquid escrow load (" + data.shipment(fluidOrder, sourceOperator.getUUID()).status() + ")");
        for (int wait : new int[]{100, 200, 1200, 300, 0, 200, 1200, 300}) {
            data = restore(space, data, fluidOrder, wait);
            tick(space, data, fluidTarget);
        }
        require(data.shipment(fluidOrder, sourceOperator.getUUID()).succeeded(), "fluid signed, shuttle recovered");
        require(tank(data, space, reverseSource).getFluidAmount() == 600 && tank(data, space, reverseReceiver).getFluidAmount() == 1200,
                "fluid conservation across recovery");
        testHeavy(space, sourceOperator, destinationOperator, origin, target);
        for (var pos : new BlockPos[]{source, receiver, reverseSource, reverseReceiver}) space.removeBlock(pos, false);
        System.out.println("ASTRA_SHUTTLE_OK");
    }

    private static void testHeavy(ServerLevel space, ServerPlayer sender, ServerPlayer recipient,
                                  StationService origin, StationService target) throws ReflectiveOperationException {
        for (var s : new StationService[]{origin,target}) {
            if (!s.stacked()) set(s,"deck",0);
            var ring=HeavyCargoBerth.collar(s);
            for (int z=-1; z<=1; z++) for(int y=-1; y<=1; y++) {
                if (y!=0 || z!=0) space.setBlockAndUpdate(ring.offset(0,y,z),
                        GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get().defaultBlockState());
            }
            require(HeavyCargoBerth.ready(space,s),"H1 ring");
        }
        var server=space.getServer();
        var from=origin.anchor().offset(-1,1,4);
        var to=target.anchor().offset(-1,1,4);
        place(space,sender,from,true);
        place(space,recipient,to,false);
        var data=FreightData.get(server);
        select(data,space,from,"fluid:minecraft:water");
        tank(data,space,from).fill(new FluidStack(Fluids.WATER,4000),execute());
        var card=new ItemStack(FreightBlocks.LINKER.get());
        click(space,recipient,card,to);
        click(space,recipient,card,to);
        click(space,sender,card,from);
        click(space,recipient,card,to);
        var port=card.get(DataComponents.CUSTOM_DATA).copyTag().getUUID("ShuttleTarget");
        set(route(data,port),"maxBatch",4000);
        var id=UUID.randomUUID();
        require(data.requestShipment(server,port,recipient.getUUID(),id,3500,1200),"H1 above F1 limit");
        tick(space,data,port);
        require(stage(space,data,id).equals("LOADING"),"H1 load "+data.shipment(id,recipient.getUUID()).status());
        require(StationBerths.get(server).claim(origin.id,StationBerths.Port.H1).ship().equals(id),"H1 held");
        for(int wait:new int[]{100,200,1200,300,0,200,1200,300}) {
            data=restore(space,data,id,wait);
            tick(space,data,port);
        }
        require(data.shipment(id,recipient.getUUID()).succeeded() && tank(data,space,from).getFluidAmount()==500
                && tank(data,space,to).getFluidAmount()==3500,"H1 closed and liquid conserved");
        require(!StationBerths.get(server).active(origin.id) && !StationBerths.get(server).active(target.id),"H1 released");
        space.removeBlock(from,false);
        space.removeBlock(to,false);
        System.out.println("ASTRA_SHUTTLE_HEAVY_OK 3500 mB");
    }

    public static void testLiftBridge(ServerLevel space, ServerPlayer operator, ElevatorRoutes.FreightSite lift,
                                      EnergyHatchPartMachine power) throws ReflectiveOperationException {
        if (StationSystems.ownedStation(operator, space) == null) claim(space, operator);
        var station = station(space, operator);
        supply(space, station);
        require(lift != null && lift.independent() && !station.id.equals(lift.id()), "lift is an independent shuttle stop");
        var liftDock = lift.anchor().offset(30, 3, -12);
        for (var direction : Direction.values()) space.getChunkAt(liftDock.relative(direction, 4));
        var liftSource = lift.orbit().offset(1, 1, -9);
        var liftReceiver = liftSource.east(3);
        var stationSource = station.anchor().offset(-1, 1, 5);
        var stationReceiver = stationSource.west(3);
        place(space, operator, liftSource, true);
        place(space, operator, liftReceiver, false);
        place(space, operator, stationSource, true);
        place(space, operator, stationReceiver, false);
        var data = FreightData.get(space.getServer());
        select(data, space, liftSource, "minecraft:copper_ingot");
        select(data, space, stationSource, "fluid:minecraft:water");
        stock(data, space, liftSource).setStackInSlot(0, parcel(9));
        tank(data, space, stationSource).fill(new FluidStack(Fluids.WATER, 340), execute());
        UUID toStation = authorize(space, operator, liftSource, operator, stationReceiver);
        UUID toLift = authorize(space, operator, stationSource, operator, liftReceiver);
        var actor = operator.getUUID();
        var server = space.getServer();
        require(data.stationLabel(server, toStation, actor).contains(lift.label()), "authorized lift label");
        require(!data.stationLabel(server, toStation, UUID.randomUUID()).contains(lift.label()), "unshared lift name remains private");
        data = restore(space, data, null, 0);
        long energyBefore = power.energyContainer.getEnergyStored();
        data = flyBridge(space, data, toStation, actor, 7);
        require(energyBefore - power.energyContainer.getEnergyStored() == 192_000, "electrical round trip charged at the lift terminal");
        require(stock(data, space, stationReceiver).getStackInSlot(0).getCount() == 7
                && stock(data, space, liftSource).getStackInSlot(0).getCount() == 2, "station bridge item conservation");
        data = flyBridge(space, data, toLift, actor, 120);
        require(tank(data, space, liftReceiver).getFluidAmount() == 120 && tank(data, space, stationSource).getFluidAmount() == 220,
                "reverse elevator bridge fluid conservation");
        var window = method(FreightData.class, "inWindow", int.class, int.class, long.class);
        require(Boolean.TRUE.equals(window.invoke(null, 22, 4, 17000))
                && Boolean.FALSE.equals(window.invoke(null, 22, 4, 22000))
                && Boolean.TRUE.equals(window.invoke(null, -1, 4, 0)), "heavy timetable midnight and defaults");
        for (var pos : new BlockPos[]{liftSource, liftReceiver, stationSource, stationReceiver}) space.removeBlock(pos, false);
        System.out.println("ASTRA_LIFT_SHUTTLE_OK independent GT-powered lift bridge, both directions, port authorization and timetable");
    }

    private static FreightData flyBridge(ServerLevel level, FreightData data, UUID receiver, UUID actor, int amount)
            throws ReflectiveOperationException {
        var server = level.getServer();
        var id = UUID.randomUUID();
        require(data.requestShipment(server, receiver, actor, id, amount, 1600), "exact lift bridge order");
        tick(level, data, receiver);
        require(stage(level, data, id).equals("LOADING"), "lift bridge staging " + data.shipment(id, actor).status());
        for (int wait : new int[]{100, 200, 1200, 300, 0, 200, 1200, 300}) {
            data = restore(level, data, id, wait);
            tick(level, data, receiver);
        }
        require(data.shipment(id, actor).succeeded(), "lift bridge delivery and release");
        return data;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError("Orbital shuttle: " + message);
    }

    private static StationService station(ServerLevel space, ServerPlayer player) {
        var center = StationSystems.ownedStation(player, space);
        require(center != null, "missing fixture station " + player.getUUID());
        return StationSystems.stationAt(space, center);
    }

    private static void supply(ServerLevel space, StationService station) throws ReflectiveOperationException {
        set(station, "online", true);
        set(station, "backbone", true);
        set(station, "energy", 2_000_000);
        var orbit = get(station, "orbit");
        set(orbit, "fuel", 10_000d);
        set(orbit, "oxidizer", 18_000d);
        for (int x = -64; x <= 16; x += 16)
            for (int z = -16; z <= 16; z += 16) space.getChunkAt(station.anchor().offset(x, 0, z));
    }

    private static void place(ServerLevel world, ServerPlayer owner, BlockPos pos, boolean sending) {
        var block = sending ? FreightBlocks.SEND.get() : FreightBlocks.RECEIVE.get();
        world.setBlockAndUpdate(pos, block.defaultBlockState());
        block.setPlacedBy(world, pos, world.getBlockState(pos), owner, new ItemStack(block));
    }

    private static ItemStack parcel(int count) {
        var item = new ItemStack(Items.COPPER_INGOT, count);
        item.set(DataComponents.CUSTOM_NAME, Component.literal("Direct cargo / 52"));
        return item;
    }

    private static UUID authorize(ServerLevel level, ServerPlayer sourceOperator, BlockPos source,
                                  ServerPlayer destinationOperator, BlockPos target) {
        var card = new ItemStack(FreightBlocks.LINKER.get());
        click(level, destinationOperator, card, target);
        click(level, sourceOperator, card, source);
        click(level, destinationOperator, card, target);
        return card.get(DataComponents.CUSTOM_DATA).copyTag().getUUID("ShuttleTarget");
    }

    private static void click(ServerLevel level, ServerPlayer player, ItemStack card, BlockPos pos) {
        boolean before = player.isShiftKeyDown();
        player.setShiftKeyDown(true);
        try {
            var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
            var context = new UseOnContext(level, player, InteractionHand.MAIN_HAND, card, hit);
            require(card.getItem().onItemUseFirst(card, context).consumesAction(), "route card at " + pos.toShortString());
        } finally { player.setShiftKeyDown(before); }
    }

    private static FreightData restore(ServerLevel world, FreightData data, UUID id, int elapsed) throws ReflectiveOperationException {
        var tag = data.save(new CompoundTag(), world.registryAccess());
        var server = world.getServer();
        if (id != null) order(tag, id).getCompound("Shuttle").putLong("Since", server.overworld().getGameTime() - elapsed);
        var berthTag = StationBerths.get(server).save(new CompoundTag(), world.registryAccess());
        var reloaded = (StationBerths) method(StationBerths.class, "load", CompoundTag.class, HolderLookup.Provider.class)
                .invoke(null, berthTag, world.registryAccess());
        server.overworld().getDataStorage().set("immersiveastra_station_berths", reloaded);
        var method = method(FreightData.class, "load", CompoundTag.class, HolderLookup.Provider.class);
        return (FreightData) method.invoke(null, tag, world.registryAccess());
    }

    private static CompoundTag order(CompoundTag tag, UUID id) {
        for (Tag row : tag.getList("Orders", Tag.TAG_COMPOUND)) {
            var order = (CompoundTag) row;
            if (order.getUUID("Id").equals(id)) return order;
        }
        throw new AssertionError("Shuttle order missing " + id);
    }

    private static String stage(ServerLevel world, FreightData data, UUID id) {
        try { return order(data.save(new CompoundTag(), world.registryAccess()), id).getCompound("Shuttle").getString("Stage"); }
        catch (AssertionError missing) { return ""; }
    }

    private static void tick(ServerLevel world, FreightData data, UUID receiver) throws ReflectiveOperationException {
        var route = route(data, receiver);
        method(FreightData.class, "update", net.minecraft.server.MinecraftServer.class, route.getClass())
                .invoke(data, world.getServer(), route);
    }

    private static Object route(FreightData data, UUID receiver) throws ReflectiveOperationException {
        return method(FreightData.class, "route", UUID.class).invoke(data, receiver);
    }

    private static Object port(FreightData data, ServerLevel level, BlockPos pos) throws ReflectiveOperationException {
        return method(FreightData.class, "port", FreightAddress.class).invoke(data, new FreightAddress(level, pos));
    }

    private static void select(FreightData data, ServerLevel level, BlockPos pos, String filter) throws ReflectiveOperationException {
        set(port(data, level, pos), "filter", FreightFilter.parse(filter));
    }

    private static ItemStackHandler stock(FreightData data, ServerLevel level, BlockPos pos) throws ReflectiveOperationException {
        return (ItemStackHandler) get(port(data, level, pos), "stock");
    }

    private static FluidTank tank(FreightData data, ServerLevel level, BlockPos pos) throws ReflectiveOperationException {
        return (FluidTank) get(port(data, level, pos), "tank");
    }

    private static net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction execute() {
        return net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
    }

    private static Method method(Class<?> type, String name, Class<?>... parameters) throws ReflectiveOperationException {
        var method = type.getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method;
    }

    private static Field field(Object object, String name) throws ReflectiveOperationException {
        var field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void set(Object object, String name, Object value) throws ReflectiveOperationException {
        field(object, name).set(object, value);
    }

    private static Object get(Object object, String name) throws ReflectiveOperationException {
        return field(object, name).get(object);
    }
}
