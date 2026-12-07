package cn.minerealms.ImmersiveAstra.mixin.client;

import cn.minerealms.ImmersiveAstra.client.flight.ClientFlightHandoff;
import cn.minerealms.ImmersiveAstra.client.flight.PreparedFlightScene;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import java.util.function.Supplier;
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
    @Redirect(method = {"handleRespawn", "m_7992_"}, at = @At(value = "NEW", target = "net/minecraft/client/multiplayer/ClientLevel"), remap = false)
    private ClientLevel rocket$preparedLevel(ClientPacketListener listener, ClientLevel.ClientLevelData data,
            ResourceKey<Level> dimension, Holder<DimensionType> type, int viewDistance, int simulationDistance,
            Supplier<ProfilerFiller> profiler, LevelRenderer renderer, boolean debug, long seed) {
        ClientLevel prepared = PreparedFlightScene.claimForRespawn(listener, data, dimension, type,
                viewDistance, simulationDistance, profiler, renderer, debug, seed);
        if (prepared != null) {
            ClientFlightHandoff.adoptedPreparedScene();
            return prepared;
        }
        return new ClientLevel(listener, data, dimension, type, viewDistance, simulationDistance, profiler, renderer, debug, seed);
    }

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
