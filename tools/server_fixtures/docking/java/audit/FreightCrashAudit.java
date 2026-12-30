package cn.minerealms.ImmersiveAstra.freight;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.storage.StorageCells;
import cn.minerealms.ImmersiveAstra.station.StationBerths;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

/** Independent orders held at different save boundaries in one disposable world.
 * The fixture injects route/vehicle states, never a second inventory on resume. */
public final class FreightCrashAudit {
    private static UUID id(int i) {
        return UUID.nameUUIDFromBytes(("freight-recovery-" + i).getBytes(StandardCharsets.UTF_8));
    }
    private static final UUID OWNER = id(-1), STATION = id(-2);
    private static final BlockPos START = new BlockPos(2, 176, 2);
    private static BlockPos pos(int i) { return START.south(i); }
    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError("freight recovery " + reason);
    }

    static ItemStack named(int count) {
        var stack = new ItemStack(Items.IRON_INGOT, count);
        stack.setHoverName(Component.literal("Escrow"));
        return stack;
    }

    private static FreightPort place(ServerLevel level, BlockPos pos, UUID owner, boolean sending) {
        var block = (sending ? FreightBlocks.SEND : FreightBlocks.RECEIVE).get();
        check(level.setBlockAndUpdate(pos, block.defaultBlockState()), "place " + pos);
        var be = (FreightPortBlockEntity)level.getBlockEntity(pos);
        be.claim(owner);
        return be.port();
    }

    private static FreightPort bus(ServerLevel level, BlockPos pos) {
        return ((FreightPortBlockEntity)level.getBlockEntity(pos)).port();
    }

    private static void prepareFluid(FreightPort source, FreightPort target, CompoundTag order) {
        var stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("ae2:fluid_storage_cell_1k")));
        var cell = StorageCells.getCellInventory(stack, null);
        var key = AEFluidKey.of(Fluids.WATER);
        var actor = IActionSource.empty();
        check(cell != null && cell.insert(key, 5000, Actionable.MODULATE, actor) == 5000, "AE2 fill");
        int pulled = (int)cell.extract(key, 3000, Actionable.MODULATE, actor);
        check(pulled == 3000 && source.tank.fill(key.toStack(pulled), FluidAction.EXECUTE) == pulled, "AE2 supply");
        cell.persist();
        source.receive(List.of(stack));
        var fluid = source.tank.drain(pulled, FluidAction.EXECUTE);
        order.put("Fluid", fluid.writeToNBT(new CompoundTag()));
        check(target.tank.fill(key.toStack(15000), FluidAction.EXECUTE) == 15000, "fluid backpressure");
    }

    private static void order(ServerLevel level, int i, ListTag routes, ListTag orders, ListTag requests) {
        var source = place(level, pos(i), OWNER, true);
        var target = place(level, pos(i).east(2), OWNER, false);
        var route = new FreightData.Route(target.id, OWNER);
        route.sources.add(source.id);
        route.carrier = source.address;
        route.filter = FreightFilter.parse(i == 2 ? "fluid:minecraft:water" : "minecraft:iron_ingot");
        route.transport = (i == 1 || i == 2 || i == 7) ? FreightData.Transport.ELEVATOR : FreightData.Transport.ROCKET;
        route.lastOrder = id(i);

        var row = new CompoundTag();
        row.putUUID("Id", id(i));
        row.putUUID("Source", source.id);
        row.putUUID("Route", target.id);
        row.putUUID("Station", STATION);
        row.putString("Phase", switch (i) {
            case 0 -> "RESERVED";
            case 1, 2, 7 -> "FLYING";
            case 5 -> "DELIVERED";
            default -> "REFUND";
        });
        if (i == 2) prepareFluid(source, target, row);
        else {
            source.receive(List.of(i == 1 || i == 5 ? named(7) : new ItemStack(Items.IRON_INGOT, 7)));
            var selection = source.select(route.filter, 7);
            var cargo = new ListTag();
            for (var stack : selection) cargo.add(stack.save(new CompoundTag()));
            row.put("Cargo", cargo);
            source.take(selection);
            if (i == 1) {
                target.receive(List.of(named(61)));
                for (int j = 1; j < FreightPort.SLOTS; j++) target.stock.setStackInSlot(j, new ItemStack(Items.DIRT, 64));
            }
            if (i == 3) {
                for (int j = 0; j < FreightPort.SLOTS; j++) source.stock.setStackInSlot(j, new ItemStack(Items.DIRT, 64));
            }
            if (i == 5) { // Old rocket saves kept this same cargo on a signed order.
                target.receive(List.of(named(7)));
                route.delivered = 7;
                route.trips = 1;
            }
            if (i == 6) row.putUUID("RefundPort", place(level, pos(i).east(4), id(-3), true).id);
        }
        routes.add(route.save());
        orders.add(row);
        var request = new CompoundTag();
        request.putUUID("Id", id(i));
        request.putUUID("Owner", OWNER);
        request.putUUID("Route", target.id);
        request.putInt("Amount", i == 2 ? 3000 : 7);
        request.putLong("Expires", level.getGameTime() + 72000);
        request.putString("Filter", route.filter.toString());
        request.putString("Transport", route.transport.name());
        request.putBoolean("Received", i == 5);
        requests.add(request);
    }

    // Keep fault injection out of production API. Only the fixture enters the
    // transition between a simulated elevator arrival and receipt settlement.
    static Object invoke(FreightData data, String name, Object... args) throws Exception {
        for (var m : FreightData.class.getDeclaredMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == args.length) {
                m.setAccessible(true);
                return m.invoke(data, args);
            }
        }
        throw new NoSuchMethodException(name);
    }

    static Object order(FreightData data, FreightData.Route route) throws Exception {
        var f = FreightData.class.getDeclaredField("orders");
        f.setAccessible(true);
        return ((Map<?,?>)f.get(data)).get(route.destination);
    }

    static int amount(Object pending) throws Exception {
        if(pending==null)return 0;
        var method=pending.getClass().getDeclaredMethod("amount");
        method.setAccessible(true);
        return (int)method.invoke(pending);
    }

    // Only the vehicle state is staged. These are the same named stacks that
    // the powered ME bridge pulled into the sender in FreightGridAudit.
    static void stageGridOrder(MinecraftServer server,FreightPort source,FreightPort target,UUID operation)
            throws Exception {
        var level=server.overworld();
        var route=new FreightData.Route(target.id,source.owner);
        route.sources.add(source.id);
        route.carrier=source.address;
        route.filter=FreightFilter.parse("minecraft:iron_ingot");
        route.transport=FreightData.Transport.ELEVATOR;
        route.lastOrder=operation;
        var selected=source.select(route.filter,11);
        check(selected.size()==1&&selected.get(0).getCount()==11
                &&FreightData.sameCargo(named(1),selected.get(0)),"ME shipment stack");
        var cargo=new ListTag();
        for(var stack:selected)cargo.add(stack.save(new CompoundTag()));
        source.take(selected);
        target.receive(List.of(named(61)));
        for(int i=1;i<FreightPort.SLOTS;i++)target.stock.setStackInSlot(i,new ItemStack(Items.DIRT,64));
        var row=new CompoundTag();
        row.putUUID("Id",operation);
        row.putUUID("Route",target.id);
        row.putUUID("Source",source.id);
        row.putUUID("Station",STATION);
        row.putString("Phase","FLYING");
        row.put("Cargo",cargo);
        var request=new CompoundTag();
        request.putUUID("Id",operation);
        request.putUUID("Route",target.id);
        request.putUUID("Owner",source.owner);
        request.putInt("Amount",11);
        request.putLong("Expires",level.getGameTime()+72000);
        request.putString("Filter",route.filter.toString());
        request.putString("Transport",route.transport.name());
        var tag=FreightData.get(server).save(new CompoundTag());
        tag.getList("Routes",Tag.TAG_COMPOUND).add(route.save());
        tag.getList("Orders",Tag.TAG_COMPOUND).add(row);
        tag.getList("Shipments",Tag.TAG_COMPOUND).add(request);
        var data=(FreightData)invoke(null, "load", tag);
        level.getDataStorage().set("immersiveastra_freight",data);
        route=FreightData.get(server).route(target.id);
        var pending=order(data,route);
        check((boolean)invoke(data,"liftAuthorized",route,pending),"grid authorization");
        check(!(boolean)invoke(data,"liftUnload",server,route,pending),"grid partial unload");
        // Save only the new ledger identity, leaving the chunk's original owner.
        // A rollback must not expose the old owner's signed items to a new bus.
        data.place(target.address,id(-9),false);
        data.setDirty();
    }

    static FreightPort gridDestination(FreightData data,UUID operation) throws Exception {
        var field=FreightData.class.getDeclaredField("routes");
        field.setAccessible(true);
        for(var entry:((Map<?,?>)field.get(data)).values()){
            var route=(FreightData.Route)entry;
            if(operation.equals(route.lastOrder))return data.port(route.destination);
        }
        throw new AssertionError("missing grid order");
    }

    public static void prepare(MinecraftServer server) throws Exception {
        var level = server.overworld();
        var routes = new ListTag();
        var orders = new ListTag();
        var requests = new ListTag();
        for (int i = 0; i <= 7; i++) order(level, i, routes, orders, requests);
        var tag = FreightData.get(server).save(new CompoundTag());
        tag.put("Routes", routes);
        tag.put("Orders", orders);
        tag.put("Shipments", requests);
        var data = (FreightData)invoke(null, "load", tag);
        level.getDataStorage().set("immersiveastra_freight", data);
        check(FreightData.get(server) == data, "world ledger");
        for (int i = 1; i <= 2; i++) {
            var route = data.route(bus(level, pos(i).east(2)).id);
            check(!(boolean)invoke(data, "liftUnload", server, route, order(data, route)), "partial unload " + i);
        }
        // Stop between a complete signature and the separate elevator lane release.
        var complete = data.route(bus(level, pos(7).east(2)).id);
        check((boolean)invoke(data, "liftUnload", server, complete, order(data, complete)), "full lift signature");
        for (int i = 3; i <= 4; i++) {
            var route = data.route(bus(level, pos(i).east(2)).id);
            invoke(data, "refund", route, order(data, route));
        }
        data.setDirty();
        var berths = StationBerths.get(server);
        check(berths.reserveShuttle(STATION, id(0), StationBerths.Port.F1), "shuttle claim");
        check(!berths.reserveShuttle(STATION, id(1), StationBerths.Port.F1), "shuttle collision");
        check(berths.reserve(STATION, id(5), StationBerths.Port.H1) == StationBerths.Port.H1, "second berth");
        berths.moor(STATION, id(5));
        verify(level, data, false);
    }

    private static void verify(ServerLevel level, FreightData data, boolean settled) throws Exception {
        for (int i = 0; i <= 7; i++) {
            var source = bus(level, pos(i));
            var target = bus(level, pos(i).east(2));
            var route = data.route(target.id);
            var pending = order(data, route);
            int left = amount(pending);
            var receipt = data.shipment(id(i), OWNER);
            int signed = switch (i) { case 1 -> 3; case 2 -> 1000; case 5, 7 -> 7; default -> 0; };
            check(receipt != null && receipt.signedAmount() == signed && receipt.received() == (i == 5 || i == 7)
                    && route.delivered == signed, "receipt " + i);
            check(data.shipment(id(i), id(-3)) == null, "foreign receipt");
            check(route.trips == (i == 5 || i == 7 ? 1 : 0), "duplicate trip " + i);
            boolean refunded = i == 4 || settled && (i < 5 || i == 7);
            check(receipt.closed() == refunded && (pending == null) == refunded, "closure " + i);
            int remaining = (i == 2 ? 3000 : 7) - signed;
            check(left == (refunded ? 0 : remaining) && source.count(route.filter) == (refunded ? remaining : 0),
                    "custody " + i + " outstanding=" + left);
            int before = i == 1 ? 61 : i == 2 ? 15000 : 0;
            check(target.count(route.filter) == before + signed, "destination " + i);
            if (i == 1 || i == 5) {
                check(FreightData.sameCargo(named(1), target.stock.getStackInSlot(0)), "component destination " + i);
                if (refunded) check(FreightData.sameCargo(named(1), source.stock.getStackInSlot(0)), "component refund");
            }
            if (i == 2) {
                var cell = StorageCells.getCellInventory(source.stock.getStackInSlot(0), null);
                check(cell != null && cell.extract(AEFluidKey.of(Fluids.WATER), 5000, Actionable.SIMULATE,
                        IActionSource.empty()) == 2000, "AE2 residual");
            }
        }
        check(bus(level, pos(6).east(4)).empty(), "foreign redirect");
    }

    private static void mismatchedTile(ServerLevel level, FreightData data) {
        var at = pos(0).east(10);
        var original = place(level, at, OWNER, true);
        original.stock.setStackInSlot(0, named(3));
        check(data.place(original.address, OWNER, true) == original, "same owner duplicate address");
        var foreign = data.place(original.address, id(-9), true);
        foreign.stock.setStackInSlot(0, named(5));
        check(!original.present && bus(level, at) == null, "rollback leaked another owner's bus");
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        level.setBlockAndUpdate(at, air);
        check(!foreign.present && foreign.stock.getStackInSlot(0).getCount() == 5
                && original.stock.getStackInSlot(0).getCount() == 3, "mismatched removal dropped escrow");
        check(place(level, at, OWNER, true) == original, "original owner reattachment");
        level.setBlockAndUpdate(at, air);
        check(original.empty() && foreign.stock.getStackInSlot(0).getCount() == 5,
                "normal removal did not release only the matching inventory");
        check(place(level, at, id(-9), true) == foreign && foreign.stock.getStackInSlot(0).getCount() == 5,
                "second owner reattachment");
        System.out.println("RECOVERY_AUDIT BUS PASS stale tile, replacement, owner reattachment, normal removal");
    }

    public static void resume(MinecraftServer server) throws Exception {
        var level = server.overworld();
        var data = FreightData.get(server);
        var berths = StationBerths.get(server);
        check(berths.port(STATION, id(0)) == StationBerths.Port.F1
                && berths.claim(STATION, StationBerths.Port.H1).moored(), "berth reload");
        verify(level, data, false);
        for (int i = 1; i <= 2; i++) {
            var route = data.route(bus(level, pos(i).east(2)).id);
            invoke(data, "completeLiftReturn", route, order(data, route));
        }
        var complete = data.route(bus(level, pos(7).east(2)).id);
        var pending = order(data, complete);
        check((boolean)invoke(data, "liftUnload", server, complete, pending), "signature replay");
        check(complete.trips == 1 && complete.delivered == 7, "lift applied twice");
        invoke(data, "close", complete, pending, "delivered");
        bus(level, pos(3)).stock.setStackInSlot(0, ItemStack.EMPTY);
        // Order 0 no longer has a valid station. Its reservation must unwind.
        for (int i = 0; i < 3; i++) invoke(data, "update", server);
        verify(level, data, true);
        check(berths.port(STATION, id(0)) == null && berths.port(STATION, id(5)) == StationBerths.Port.H1,
                "release orphan shuttle only");
        check(data.refunds(OWNER).containsKey(id(6)) && data.refunds(id(-3)).isEmpty(), "blocked redirect");
        mismatchedTile(level, data);
        System.out.println("RECOVERY_AUDIT FREIGHT PASS orders=8 custom=7 water=5000 berths=2 liftReplay=1");
    }
}
