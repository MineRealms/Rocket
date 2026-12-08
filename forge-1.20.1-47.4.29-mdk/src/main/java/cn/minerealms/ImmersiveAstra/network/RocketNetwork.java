package cn.minerealms.ImmersiveAstra.network;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.network.Connection;

public final class RocketNetwork {
    private static final String VERSION="1";
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID,"rocket"),()->VERSION,VERSION::equals,VERSION::equals);
    private static final Map<Connection,Budget> BUDGETS=Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile Consumer<UUID> egressReceiver=id->{};
    private RocketNetwork() {}
    public static void register(){
        CHANNEL.messageBuilder(Control.class,0,NetworkDirection.PLAY_TO_SERVER).encoder(Control::encode).decoder(Control::decode).consumerNetworkThread((m,c)-> {
            var context=c.get();
            if(context.getSender()!=null && allow(context.getNetworkManager(),m.sequence))context.enqueueWork(()->{
                var player=context.getSender();
                if(player!=null && player.getVehicle() instanceof RocketEntity rocket)rocket.control(player,m.sequence,m.action,m.x,m.y,m.z,m.pitch,m.yaw,m.roll,m.exit);
                else if(player!=null&&player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.hv.HvRocketEntity rocket)rocket.crewControl(player,m.action,m.x,m.z,m.exit);
                else if(player!=null&&player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity lander)lander.control(player,m.action,m.x,m.y,m.z,m.exit);
            });
            context.setPacketHandled(true);
        }).add();
        CHANNEL.messageBuilder(Egress.class,1,NetworkDirection.PLAY_TO_CLIENT).encoder((m,b)->b.writeUUID(m.flight)).decoder(b->new Egress(b.readUUID())).consumerMainThread((m,c)->egressReceiver.accept(m.flight)).add();
    }
    public static void send(Control message){CHANNEL.sendToServer(message);}
    public static void setEgressReceiver(Consumer<UUID> receiver){egressReceiver=receiver;}
    public static void confirmEgress(net.minecraft.server.level.ServerPlayer player,UUID flight){CHANNEL.send(PacketDistributor.PLAYER.with(()->player),new Egress(flight));}
    private record Egress(UUID flight){}
    private static boolean allow(Connection connection,int sequence){
        long now=System.nanoTime();
        synchronized(BUDGETS){
            Budget budget=BUDGETS.computeIfAbsent(connection,key->new Budget(now));
            budget.tokens=Math.min(40,budget.tokens+(now-budget.last)*30/1_000_000_000.0);budget.last=now;
            if(budget.tokens<1)return false;budget.tokens--;
            if(sequence<0 || sequence>1_000_000_000 || sequence<=budget.sequence || sequence-(long)budget.sequence>4096)return false;
            budget.sequence=sequence;
            return true;
        }
    }
    private static class Budget{double tokens=40;long last;int sequence=-1;Budget(long now){last=now;}}
    public record Control(int sequence,int action,float x,float y,float z,float pitch,float yaw,float roll,boolean exit){
        void encode(FriendlyByteBuf b){b.writeVarInt(sequence);b.writeVarInt(action);b.writeFloat(x);b.writeFloat(y);b.writeFloat(z);b.writeFloat(pitch);b.writeFloat(yaw);b.writeFloat(roll);b.writeBoolean(exit);}
        static Control decode(FriendlyByteBuf b){return new Control(b.readVarInt(),b.readVarInt(),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),b.readBoolean());}
    }
}
