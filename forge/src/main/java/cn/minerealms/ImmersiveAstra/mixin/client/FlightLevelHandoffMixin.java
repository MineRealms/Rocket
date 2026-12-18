package cn.minerealms.ImmersiveAstra.mixin.client;

import cn.minerealms.ImmersiveAstra.client.flight.ClientFlightHandoff;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Minecraft.class, remap = false)
abstract class FlightLevelHandoffMixin {
    @Inject(method = {"updateScreenAndTick", "m_91362_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void rocket$skipIntermediateFrame(Screen screen, CallbackInfo ci) {
        if ((screen instanceof ProgressScreen || screen instanceof net.minecraft.client.gui.screens.ReceivingLevelScreen) && ClientFlightHandoff.suppressReceivingScreen()) ci.cancel();
    }
}
