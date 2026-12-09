package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.station.StationVisibility;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=ServerGamePacketListenerImpl.class,remap=false)
public abstract class StationPacketMixin {
    @Group(name="astra$stationPacket",min=1,max=1)
    @Inject(method="send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;)V",at=@At("HEAD"),cancellable=true,require=0,remap=false)
    private void astra$development(Packet<?> packet,PacketSendListener listener,CallbackInfo ci){if(!StationVisibility.packet(((ServerGamePacketListenerImpl)(Object)this).player,packet))ci.cancel();}
    @Group(name="astra$stationPacket",min=1,max=1)
    @Inject(method="m_243119_(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;)V",at=@At("HEAD"),cancellable=true,require=0,remap=false)
    private void astra$production(Packet<?> packet,PacketSendListener listener,CallbackInfo ci){if(!StationVisibility.packet(((ServerGamePacketListenerImpl)(Object)this).player,packet))ci.cancel();}
}
