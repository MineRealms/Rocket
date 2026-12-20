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
        }catch(ReflectiveOperationException ex){throw new IllegalStateException(ex);}
    }
}
