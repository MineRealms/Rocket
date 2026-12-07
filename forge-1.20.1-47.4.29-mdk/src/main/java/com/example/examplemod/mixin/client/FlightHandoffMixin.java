package com.example.examplemod.mixin.client;

import com.example.examplemod.client.flight.ClientFlightHandoff;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ClientPacketListener.class, remap = false)
abstract class FlightHandoffMixin {
    @Group(name = "rocket$beginRespawn", min = 1, max = 1)
    @Inject(method = "handleRespawn", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/util/thread/BlockableEventLoop;)V", shift = At.Shift.AFTER), require = 0, remap = false)
    private void rocket$begin(ClientboundRespawnPacket packet, CallbackInfo ci) { ClientFlightHandoff.beginRespawn(packet); }

    @Group(name = "rocket$beginRespawn", min = 1, max = 1)
    @Inject(method = "m_7992_", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;m_131363_(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/util/thread/BlockableEventLoop;)V", shift = At.Shift.AFTER), require = 0, remap = false)
    private void rocket$beginProduction(ClientboundRespawnPacket packet, CallbackInfo ci) { ClientFlightHandoff.beginRespawn(packet); }

    @Group(name = "rocket$receivingScreen", min = 1, max = 2)
    @Redirect(method = "handleRespawn", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"), require = 0, remap = false)
    private void rocket$receivingScreen(Minecraft client, Screen screen) {
        if (!(screen instanceof ReceivingLevelScreen) || !ClientFlightHandoff.suppressReceivingScreen()) client.setScreen(screen);
    }

    @Group(name = "rocket$receivingScreen", min = 1, max = 2)
    @Redirect(method = "m_7992_", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;m_91152_(Lnet/minecraft/client/gui/screens/Screen;)V"), require = 0, remap = false)
    private void rocket$receivingScreenProduction(Minecraft client, Screen screen) { rocket$receivingScreen(client, screen); }

    @Inject(method = {"handleRespawn", "m_7992_"}, at = @At("TAIL"), remap = false)
    private void rocket$finish(ClientboundRespawnPacket packet, CallbackInfo ci) { ClientFlightHandoff.finishRespawn((ClientPacketListener) (Object) this); }

    @Inject(method = {"handleMovePlayer", "m_5682_"}, at = @At("TAIL"), remap = false)
    private void rocket$motion(ClientboundPlayerPositionPacket packet, CallbackInfo ci) { ClientFlightHandoff.afterPositionPacket(); }
}
