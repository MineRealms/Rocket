package cn.minerealms.ImmersiveAstra.mixin.client;

import cn.minerealms.ImmersiveAstra.client.flight.FlightPacketBarrier;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ClientPacketListener.class, remap = false)
abstract class FlightPayloadOrderMixin {
    @Inject(method = {"handleCustomPayload", "m_7413_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void rocket$orderForgePayload(ClientboundCustomPayloadPacket packet, CallbackInfo ci) {
        if (FlightPacketBarrier.deferPayload((ClientPacketListener) (Object) this, packet)) ci.cancel();
    }
}
