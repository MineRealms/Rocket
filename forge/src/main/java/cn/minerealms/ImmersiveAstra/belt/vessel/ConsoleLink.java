package cn.minerealms.ImmersiveAstra.belt.vessel;

import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;

final class ConsoleLink {
    static Consumer<CompoundTag> client=ignored->{};
    private static final SimpleChannel LINK=NetworkRegistry.newSimpleChannel(
        ResourceLocation.parse("immersiveastra:vessel_console"),()->"1","1"::equals,"1"::equals);
    private record View(CompoundTag data){}
    private record Input(UUID token,int action,int mask){}
    static void register(IEventBus bus){
        LINK.messageBuilder(View.class,0,NetworkDirection.PLAY_TO_CLIENT)
            .encoder((msg,b)->b.writeNbt(msg.data)).decoder(b->new View(b.readNbt()))
            .consumerMainThread((msg,ctx)->{if(msg.data!=null)client.accept(msg.data);}).add();
        LINK.messageBuilder(Input.class,1,NetworkDirection.PLAY_TO_SERVER)
            .encoder((msg,b)->{b.writeUUID(msg.token);b.writeByte(msg.action);b.writeShort(msg.mask);})
            .decoder(b->new Input(b.readUUID(),b.readByte(),b.readUnsignedShort()))
            .consumerMainThread((msg,ctx)->{
                var p=ctx.get().getSender();
                if(p!=null)VesselDocks.handle(p,msg.token,msg.action,msg.mask);
            }).add();
    }
    static void send(ServerPlayer p,CompoundTag data){LINK.send(PacketDistributor.PLAYER.with(()->p),new View(data));}
    static void input(UUID id,int action,int mask){LINK.sendToServer(new Input(id,action,mask));}
}
