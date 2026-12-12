package cn.minerealms.ImmersiveAstra.gcyr.mixin;

import argent_matter.gcyr.common.machine.multiblock.RocketScannerMachine;
import cn.minerealms.ImmersiveAstra.platform.forge.IntegrationService;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RocketScannerMachine.class)
public abstract class RocketScannerMachineMixin {
    @Inject(method = "setRocketBuilt", at = @At("HEAD"), cancellable = true)
    private void immersiveastra$suppressLegacyAssembly(boolean rocketBuilt, CallbackInfo callback) {
        if (rocketBuilt && IntegrationService.replacesRockets()) callback.cancel();
    }
}
