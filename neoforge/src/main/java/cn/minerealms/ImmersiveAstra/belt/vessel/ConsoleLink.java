package cn.minerealms.ImmersiveAstra.belt.vessel;

import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

final class ConsoleLink {
    static Consumer<CompoundTag> client=ignored->{};
    private record View(CompoundTag data) implements CustomPacketPayload {
        static final Type<View> TYPE=new Type<>(ResourceLocation.parse("immersiveastra:vessel_view"));
        static final StreamCodec<RegistryFriendlyByteBuf,View> CODEC=
            StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG,View::data,View::new);
        @Override public Type<View> type(){return TYPE;}
    }
    private record Input(UUID token,int action,int mask) implements CustomPacketPayload {
        static final Type<Input> TYPE=new Type<>(ResourceLocation.parse("immersiveastra:vessel_input"));
        static final StreamCodec<RegistryFriendlyByteBuf,Input> CODEC=StreamCodec.of(
            (b,msg)->{b.writeUUID(msg.token);b.writeByte(msg.action);b.writeShort(msg.mask);},
            b->new Input(b.readUUID(),b.readByte(),b.readUnsignedShort()));
        @Override public Type<Input> type(){return TYPE;}
    }
    static void register(IEventBus bus){bus.addListener(ConsoleLink::registerPackets);}
    private static void registerPackets(RegisterPayloadHandlersEvent event){
        var registrar=event.registrar("1");
        registrar.playToClient(View.TYPE,View.CODEC,(msg,ctx)->client.accept(msg.data));
        registrar.playToServer(Input.TYPE,Input.CODEC,(msg,ctx)->{
            if(ctx.player() instanceof ServerPlayer p)VesselDocks.handle(p,msg.token,msg.action,msg.mask);
        });
    }
    static void send(ServerPlayer p,CompoundTag data){PacketDistributor.sendToPlayer(p,new View(data));}
    static void input(UUID id,int action,int mask){PacketDistributor.sendToServer(new Input(id,action,mask));}
}
