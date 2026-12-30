package cn.minerealms.ImmersiveAstra.freight;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.storage.StorageCells;
import appeng.blockentity.storage.DriveBlockEntity;
import cn.minerealms.ImmersiveAstra.belt.salvage.SalvageAudit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import java.util.UUID;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

/** Real AE2 grid, production ME bridges and IA buses. No synthetic orders or grid mocks. */
public final class FreightGridAudit {
    private static final BlockPos DRIVE = new BlockPos(8, 196, 8);
    private static final FreightFilter IRON = FreightFilter.parse("minecraft:iron_ingot");
    private static final FreightFilter WATER = FreightFilter.parse("fluid:minecraft:water");
    private static final AEItemKey ITEM = AEItemKey.of(FreightCrashAudit.named(1));
    private static final AEFluidKey FLUID = AEFluidKey.of(Fluids.WATER);
    private static final UUID ORDER=UUID.nameUUIDFromBytes("powered-grid-order".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    private static int step, next;
    private static boolean forced, done;
    private static ServerPlayer user;

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError("AE2 grid " + reason);
    }

    private static BlockState block(String id) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("ae2:" + id)).orElseThrow().defaultBlockState();
    }

    private static void put(ServerLevel level, BlockPos pos, BlockState state) {
        check(level.isEmptyBlock(pos) && level.setBlockAndUpdate(pos,state), "occupied fixture position " + pos);
        state.getBlock().setPlacedBy(level,pos,state,user,new ItemStack(state.getBlock()));
    }

    private static ItemStack filled(String type, AEKey key, long amount) {
        var stack = new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("ae2:" + type + "_storage_cell_1k")).orElseThrow());
        var cell = StorageCells.getCellInventory(stack,null);
        check(cell != null && cell.insert(key,amount,Actionable.MODULATE,IActionSource.empty()) == amount, "fill " + type);
        cell.persist();
        return stack;
    }

    private static FreightPort port(ServerLevel level, Direction side) {
        var be = (FreightPortBlockEntity)level.getBlockEntity(DRIVE.relative(side,2));
        var port = be == null ? null : be.port();
        check(port != null && port.owner.equals(user.getUUID()) && port.sending == (side == Direction.WEST), "port ownership " + side);
        return port;
    }

    private static void build(ServerLevel level) {
        put(level,DRIVE,block("drive"));
        var drive = (DriveBlockEntity)level.getBlockEntity(DRIVE);
        var slots = drive.getInternalInventory();
        check(slots.insertItem(0,filled("item",ITEM,17),false).isEmpty(), "insert item cell");
        check(slots.insertItem(1,filled("fluid",FLUID,5000),false).isEmpty(), "insert fluid cell");
        for (var side : new Direction[]{Direction.WEST, Direction.EAST}) {
            put(level,DRIVE.relative(side),FreightAe2.BRIDGE.get().defaultBlockState()
                    .setValue(HorizontalDirectionalBlock.FACING,side));
            var bus = (side == Direction.WEST ? FreightBlocks.SEND : FreightBlocks.RECEIVE).get();
            put(level,DRIVE.relative(side,2),bus.defaultBlockState());
        }
    }

    private static void contents(ServerLevel level, int items, int water) throws Exception {
        var drive = (DriveBlockEntity)level.getBlockEntity(DRIVE);
        var a = drive.getCellInventory(0).extract(ITEM,100,Actionable.SIMULATE,IActionSource.empty());
        var b = drive.getCellInventory(1).extract(FLUID,10000,Actionable.SIMULATE,IActionSource.empty());
        check(a == items && b == water, "drive expected " + items + "/" + water + ", found " + a + "/" + b);
        var source = port(level,Direction.WEST);
        var data=FreightData.get(level.getServer());
        var receipt=data.shipment(ORDER,user.getUUID());
        int inTransit=receipt!=null&&!receipt.closed()?receipt.amount()-receipt.signedAmount():0;
        var target=inTransit>0?FreightCrashAudit.gridDestination(data,ORDER):port(level,Direction.EAST);
        int filler=inTransit>0?61:0;
        check(a + source.count(IRON) + target.count(IRON) + inTransit == 17+filler, "item conservation");
        check(b + source.count(WATER) + target.count(WATER) == 5000, "fluid conservation");
    }

    private static boolean online(MinecraftServer server, ServerLevel level, FreightPort source, FreightPort target) {
        var host = (IActionHost)level.getBlockEntity(DRIVE.west());
        var node = host.getActionableNode();
        return node != null && node.isActive() && node.meetsChannelRequirements()
                && node.getGrid().getEnergyService().isNetworkPowered()
                && FreightIntegration.sameNetwork(server,source,target);
    }

    private static void verifyOrder(MinecraftServer server,FreightPort source,FreightPort target,boolean resume)
            throws Exception {
        var data=FreightData.get(server);
        var route=data.route(target.id);
        var pending=FreightCrashAudit.order(data,route);
        var receipt=data.shipment(ORDER,user.getUUID());
        check(receipt!=null&&!receipt.closed()&&!receipt.received()&&receipt.amount()==11
                &&receipt.signedAmount()==3&&FreightCrashAudit.amount(pending)==8
                &&route.delivered==3&&route.trips==0,"grid partial receipt");
        check(!target.present&&source.count(IRON)==0&&target.count(IRON)==64
                &&FreightData.sameCargo(ITEM.toStack(1),target.stock.getStackInSlot(0)),"grid partial custody");
        var tile=(FreightPortBlockEntity)server.overworld().getBlockEntity(target.address.pos());
        var replacement=data.port(target.address);
        check(tile.port()==null&&replacement!=null&&replacement.present&&replacement.empty()
                &&!replacement.owner.equals(target.owner)&&!FreightData.online(server,replacement)
                &&data.shipment(ORDER,replacement.owner)==null,"mismatched tile leaked receipt or stock");
        check(!(boolean)FreightCrashAudit.invoke(data,"liftAuthorized",route,pending)
                &&FreightIntegration.unload(server,target)==0,"revoked receiving port");
        if(!resume)return;
        FreightCrashAudit.invoke(data,"completeLiftReturn",route,pending);
        check(source.count(IRON)==8&&FreightCrashAudit.amount(pending)==0
                &&FreightData.sameCargo(ITEM.toStack(1),source.stock.getStackInSlot(0))
                &&target.count(IRON)==64&&FreightCrashAudit.order(data,route)==null,"grid refund");
        var closed=data.shipment(ORDER,user.getUUID());
        check(closed.closed()&&!closed.received()&&closed.signedAmount()==3
                &&closed.status().equals("elevator_partial_return"),"closed partial receipt");
        check(data.requestShipment(server,target.id,user.getUUID(),ORDER,11,1200)
                &&!data.requestShipment(server,target.id,user.getUUID(),ORDER,12,1200)
                &&!data.requestShipment(server,target.id,UUID.randomUUID(),ORDER,11,1200)
                &&closed.equals(data.shipment(ORDER,user.getUUID()))&&FreightCrashAudit.order(data,route)==null
                &&route.delivered==3&&route.trips==0,"grid receipt replay");
        // Remove only the fixture's original inventory, leaving the three signed items.
        target.stock.extractItem(0,61,false);
        for(int i=1;i<FreightPort.SLOTS;i++)target.stock.setStackInSlot(i,ItemStack.EMPTY);
        check(data.place(target.address,target.owner,false)==target&&tile.port()==target
                &&!replacement.present&&replacement.empty(),"reclaim signed goods");
        data.setDirty();
        check(target.count(IRON)==3,"signed stack after removing backpressure");
        System.out.println("AE2_GRID ORDER PASS debit=11 signed=3 revoked=true refund=8 replay=1");
    }

    private static boolean test(MinecraftServer server, ServerLevel level, boolean resume) throws Exception {
        int tick = server.getTickCount();
        if (tick < 10 || tick < next) return false;
        check(tick < 480, "timeout step " + step);
        if (step == 0) {
            check(server.isDedicatedServer(), "dedicated test server required");
            forced = level.setChunkForced(DRIVE.getX() >> 4,DRIVE.getZ() >> 4,true);
            level.getChunkAt(DRIVE);
            user = SalvageAudit.make(level,"FreightGrid");
            user.setPos(8.5,197,10.5);
            if (!resume) build(level);
            step = resume ? 2 : 1;
            next = tick + 25;
            return false;
        }
        var source = port(level,Direction.WEST);
        var target = resume&&step==2?FreightCrashAudit.gridDestination(FreightData.get(server),ORDER)
                :port(level,Direction.EAST);
        if (step == 1) {
            check(!FreightIntegration.available(server,source), "unpowered bridge marked ready");
            FreightIntegration.supply(server,source,IRON,11);
            FreightIntegration.supply(server,source,WATER,3000);
            check(source.empty() && target.empty(), "unpowered transfer");
            put(level,DRIVE.above(),block("creative_energy_cell"));
            step=2;
            return false;
        }
        if (!online(server,level,source,resume&&step==2?source:target)) return false;
        if (step == 2) {
            int expectedItems=resume ? 6 : 17;
            int expectedWater=resume ? 2000 : 5000;
            if (FreightIntegration.stock(server,source,IRON) != expectedItems
                    || FreightIntegration.stock(server,source,WATER) != expectedWater) return false;
            contents(level,expectedItems,expectedWater);
            if (!resume) {
                source.keep = 6;
                FreightIntegration.supply(server,source,IRON,11);
                FreightIntegration.supply(server,source,IRON,17);
                long dispatchable=FreightIntegration.dispatchable(server,source,IRON,true);
                long localOnly=FreightIntegration.dispatchable(server,source,IRON,false);
                check(dispatchable==11 && localOnly==5, "shared reserve after same-tick pull, local="
                        +source.count(IRON)+" network="+FreightIntegration.stock(server,source,IRON)
                        +" dispatchable="+dispatchable+" localOnly="+localOnly);
                source.keep = 0;
                FreightIntegration.supply(server,source,WATER,3000);
                check(source.count(IRON)==11 && source.count(WATER)==2000, "powered supply / flow limit");
                check(FreightData.sameCargo(ITEM.toStack(1),source.stock.getStackInSlot(0)), "lost item component");
                source.sealed = true;
                FreightIntegration.supply(server,source,IRON,17);
                check(FreightIntegration.stock(server,source,IRON)==0, "sealed bus exposed ME stock");
                source.sealed = false;
                source.present = false;
                FreightIntegration.supply(server,source,IRON,17);
                check(!FreightIntegration.available(server,source), "detached bus marked available");
                source.present = true;
                contents(level,6,3000);
            } else {
                check(source.count(WATER)==3000, "bus restart balance");
                verifyOrder(server,source,target,true);
                // Return the refunded portion and the signed portion to the test network.
                var shipment=source.select(IRON,8);
                source.take(shipment);
                target.receive(shipment);
                check(target.tank.fill(source.tank.drain(3000,FluidAction.EXECUTE),FluidAction.EXECUTE)==3000, "local fluid transfer");
                target.sealed = true;
                check(FreightIntegration.unload(server,target)==0, "insertion after revocation");
                target.sealed = false;
                check(source.empty() && FreightIntegration.unload(server,target)==2011, "powered insertion / flow limit");
                contents(level,17,4000);
            }
            step=3;
            next=tick+25;
            return false;
        }
        if (!resume) {
            FreightIntegration.supply(server,source,WATER,3000);
            contents(level,6,2000);
            check(source.count(WATER)==3000 && target.empty(), "source staging");
            FreightCrashAudit.stageGridOrder(server,source,target,ORDER);
            verifyOrder(server,port(level,Direction.WEST),FreightCrashAudit.gridDestination(FreightData.get(server),ORDER),false);
            contents(level,6,2000);
            System.out.println("AE2_GRID CHECKPOINT channel=active unpowered=blocked named=11 water=3000");
        } else {
            // A bound route drains its receiver on the server's periodic pass.
            // Account for the last bucket there or in this explicit retry, never both.
            int remaining=target.count(WATER);
            check(remaining==0 || remaining==1000, "unexpected remainder "+remaining);
            contents(level,17,5000-remaining);
            check(FreightIntegration.unload(server,target)==remaining && FreightIntegration.unload(server,target)==0,
                    "repeat insertion");
            System.out.println("AE2_GRID LAST_BUCKET automatic="+(1000-remaining)+" retried="+remaining);
            contents(level,17,5000);
            check(source.empty() && target.empty(), "leftover local cargo");
            System.out.println("AE2_GRID PASS powered extraction, restart, powered insertion, named=17 water=5000");
        }
        return true;
    }

    public static void run(MinecraftServer server, String mode) {
        if (done || server.isStopped()) return;
        var level = server.overworld();
        try {
            if (!test(server,level,mode.equals("ae2Resume"))) return;
            System.out.println("AE2_GRID COMPLETE " + mode);
        } catch (Throwable error) {
            error.printStackTrace();
            System.out.println("AE2_GRID FAIL " + error);
        }
        done=true;
        if (forced) level.setChunkForced(DRIVE.getX() >> 4,DRIVE.getZ() >> 4,false);
        server.halt(false);
    }
}
