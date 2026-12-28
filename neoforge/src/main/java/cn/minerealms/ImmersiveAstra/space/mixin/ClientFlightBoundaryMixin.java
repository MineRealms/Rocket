package cn.minerealms.ImmersiveAstra.space.mixin;

import cn.minerealms.ImmersiveAstra.client.flight.ClientFlightBoundary;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class ClientFlightBoundaryMixin {
    @Inject(method = "handleRespawn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/util/thread/BlockableEventLoop;)V",
            shift = At.Shift.AFTER))
    private void ia$beforeFlight(ClientboundRespawnPacket packet, CallbackInfo ci) {
        ClientFlightBoundary.beforeRespawn((ClientPacketListener)(Object)this, packet.commonPlayerSpawnInfo().dimension());
    }

    @Inject(method = "handleMovePlayer", at = @At("TAIL"))
    private void ia$afterFlight(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        ClientFlightBoundary.positioned((ClientPacketListener)(Object)this);
    }
}
