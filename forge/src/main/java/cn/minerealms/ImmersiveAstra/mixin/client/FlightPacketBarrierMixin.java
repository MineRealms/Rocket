package cn.minerealms.ImmersiveAstra.mixin.client;

import cn.minerealms.ImmersiveAstra.client.flight.FlightPacketBarrier;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketUtils;
import net.minecraft.util.thread.BlockableEventLoop;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = PacketUtils.class, remap = false)
abstract class FlightPacketBarrierMixin {
    @Group(name = "rocket$packetSchedule", min = 1, max = 1)
    @Redirect(method = "ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/util/thread/BlockableEventLoop;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/thread/BlockableEventLoop;executeIfPossible(Ljava/lang/Runnable;)V"), require = 0, remap = false)
    private static void rocket$schedule(BlockableEventLoop<?> executor, Runnable task,
                                        Packet<?> packet, PacketListener listener, BlockableEventLoop<?> supplied) {
        executor.executeIfPossible(() -> FlightPacketBarrier.dispatch(packet, listener, task));
    }

    @Group(name = "rocket$packetSchedule", min = 1, max = 1)
    @Redirect(method = "m_131363_", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/thread/BlockableEventLoop;m_201446_(Ljava/lang/Runnable;)V"), require = 0, remap = false)
    private static void rocket$scheduleProduction(BlockableEventLoop<?> executor, Runnable task,
                                                  Packet<?> packet, PacketListener listener, BlockableEventLoop<?> supplied) {
        rocket$schedule(executor, task, packet, listener, supplied);
    }
}
