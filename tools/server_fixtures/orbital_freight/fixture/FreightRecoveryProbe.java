package cn.minerealms.ImmersiveAstra.freight;

import java.util.UUID;
import java.util.List;
import net.minecraft.nbt.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.*;
import net.minecraftforge.common.util.FakePlayerFactory;
import com.mojang.authlib.GameProfile;
import cn.minerealms.ImmersiveAstra.station.CabinRecoveryProbe;

final class FreightRecoveryProbe {
    private static void check(boolean ok,String text){
        if(!ok)throw new IllegalStateException("Refund: "+text);
    }
    static void run(ServerLevel level,BlockPos start){
        try{
            var owner=UUID.randomUUID();
            var pilot=FakePlayerFactory.get(level,new GameProfile(owner,"BusOwner"));
            var visitor=FakePlayerFactory.get(level,new GameProfile(UUID.randomUUID(),"Visitor"));
            CabinRecoveryProbe.run(pilot,visitor);
            var data=new FreightData();
            var source=data.place(new FreightAddress(level,start),owner,true);
            data.remove(level,source.address);
            var pos=start.east(2);
            level.setBlockAndUpdate(pos,FreightBlocks.SEND.get().defaultBlockState());
            ((FreightPortBlockEntity)level.getBlockEntity(pos)).claim(owner);
            var next=data.place(new FreightAddress(level,pos),owner,true);
            pilot.setPos(pos.getX()+0.5,pos.getY()+1,pos.getZ()+0.5);
            var receive=pos.east(2);
            level.setBlockAndUpdate(receive,FreightBlocks.RECEIVE.get().defaultBlockState());
            ((FreightPortBlockEntity)level.getBlockEntity(receive)).claim(owner);
            var target=data.place(new FreightAddress(level,receive),owner,false);
            var custom=new ItemStack(Items.IRON_INGOT,5);
            custom.setHoverName(net.minecraft.network.chat.Component.literal("Reserved"));
            target.receive(List.of(custom,new ItemStack(Items.IRON_INGOT,7)));
            check(data.supplyConstruction(visitor,receive,Items.IRON_INGOT,3)==0,"foreign bus denied");
            check(data.supplyConstruction(pilot,receive,Items.IRON_INGOT,3)==3,"bill bounded");
            check(data.supplyConstruction(pilot,receive,Items.IRON_INGOT,64)==4,"custom stack untouched");
            var tag=data.save(new CompoundTag());
            var order=new CompoundTag();
            var id=UUID.randomUUID();
            order.putUUID("Id",id);order.putUUID("Source",source.id);
            order.putUUID("Route",target.id);order.putUUID("Station",UUID.randomUUID());
            order.putInt("Lane",-1);order.putString("Phase","REFUND");
            var cargo=new ListTag();cargo.add(new ItemStack(Items.DIAMOND,3).save(new CompoundTag()));
            order.put("Cargo",cargo);
            var orders=new ListTag();orders.add(order);tag.put("Orders",orders);
            var routes=new ListTag();routes.add(new FreightData.Route(target.id,owner).save());tag.put("Routes",routes);
            var load=FreightData.class.getDeclaredMethod("load",CompoundTag.class);load.setAccessible(true);
            var update=FreightData.class.getDeclaredMethod("update",MinecraftServer.class);update.setAccessible(true);
            var pending=(FreightData)load.invoke(null,tag);
            check(pending.refunds(visitor.getUUID()).isEmpty() && !pending.redirectRefund(visitor,id),"foreign claim denied");
            check(pending.refunds(owner).containsKey(id),"pending listed");
            check(pending.redirectRefund(pilot,id) && !pending.redirectRefund(pilot,id),"redirect only once");
            var resumed=(FreightData)load.invoke(null,pending.save(new CompoundTag()));
            update.invoke(resumed,level.getServer());update.invoke(resumed,level.getServer());
            check(resumed.refunds(owner).isEmpty() && !resumed.redirectRefund(pilot,id),"closed after reload");
            check(resumed.port(next.id).stock.getStackInSlot(0).getCount()==3,"refund exactly once");
            check(resumed.port(source.id).stock.getStackInSlot(0).isEmpty(),"old port remains empty");
            remoteReturn(level, data, next, target, load, update);
        }catch(ReflectiveOperationException ex){throw new IllegalStateException(ex);}
    }

    private static void remoteReturn(ServerLevel level, FreightData data, FreightPort source, FreightPort target,
                                     java.lang.reflect.Method load, java.lang.reflect.Method update)
            throws ReflectiveOperationException {
        var owner=source.owner;
        var ship=UUID.randomUUID();
        var home=UUID.randomUUID();
        var id=UUID.randomUUID();
        var route=new FreightData.Route(target.id,owner);
        route.transport=FreightData.Transport.FREIGHTER;
        route.filter=FreightFilter.parse("minecraft:iron_ingot");
        route.sources.add(source.id);
        route.carrier=target.address;
        route.freighter=new InterplanetaryFreight.RoutePlan(ship,home,
                new InterplanetaryFreight.Endpoint("immersiveastra:moon",null),
                new InterplanetaryFreight.Endpoint("immersiveastra:earth",home));
        source.receive(List.of(new ItemStack(Items.IRON_INGOT,7)));
        var tag=data.save(new CompoundTag());
        var routes=new ListTag();
        routes.add(route.save());
        tag.put("Routes",routes);
        var row=new CompoundTag();
        row.putUUID("Id",id);
        row.putUUID("Source",source.id);
        row.putUUID("Route",target.id);
        row.putUUID("Station",home);
        row.putUUID("Ship",ship);
        row.putString("Phase","FLYING");
        var cargo=new ListTag();
        cargo.add(new ItemStack(Items.IRON_INGOT,7).save(new CompoundTag()));
        row.put("Cargo",cargo);
        var flight=new InterplanetaryFreight.Flight(200,7,0);
        flight.stage=InterplanetaryFreight.Stage.LOADING_REMOTE;
        row.put("FreighterFlight",flight.save());
        var orders=new ListTag();
        orders.add(row);
        tag.put("Orders",orders);
        var request=new CompoundTag();
        request.putUUID("Id",id);
        request.putUUID("Route",target.id);
        request.putUUID("Owner",owner);
        request.putString("Transport","FREIGHTER");
        request.putString("Filter",route.filter.toString());
        request.putLong("Expires",level.getGameTime()+24000);
        request.putInt("Amount",7);
        request.putInt("ConstructionNeed",14);
        var requests=new ListTag();
        requests.add(request);
        tag.put("Shipments",requests);
        var restored=(FreightData)load.invoke(null,tag);
        check(restored.constructionPending(id) && !restored.cancelShipment(level.getServer(),id,owner),
                "positioning request still blocks a second receiver");
        update.invoke(restored,level.getServer());
        var saved=restored.save(new CompoundTag());
        var returning=saved.getList("Orders",Tag.TAG_COMPOUND).getCompound(0).getCompound("FreighterFlight");
        check(returning.getString("Stage").equals("RETURNING") && !returning.getBoolean("Withdrawn")
                && restored.port(source.id).count(route.filter)==7,"absent builder returns empty");
        returning.putLong("Due",0);
        restored=(FreightData)load.invoke(null,saved);
        update.invoke(restored,level.getServer());
        update.invoke(restored,level.getServer());
        check(!restored.constructionPending(id) && restored.port(source.id).count(route.filter)==7,
                "unwithdrawn remote cargo never receives a refund");
    }
}
