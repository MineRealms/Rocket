package cn.minerealms.ImmersiveAstra.gcyr.mixin;

import argent_matter.gcyr.common.entity.RocketEntity;
import cn.minerealms.ImmersiveAstra.platform.forge.IntegrationService;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RocketEntity.class)
public abstract class RocketEntityLaunchMixin {
    @Inject(method = "startRocket", at = @At("HEAD"), cancellable = true)
    private void immersiveastra$suppressLegacyLaunch(CallbackInfo callback) {
        if (IntegrationService.replacesRockets()) callback.cancel();
    }

    @Inject(method = "goToDestination", at = @At("HEAD"), cancellable = true)
    private void immersiveastra$suppressLegacyTravel(CallbackInfo callback) {
        if (IntegrationService.replacesRockets()) callback.cancel();
    }
}
