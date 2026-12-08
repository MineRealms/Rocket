package cn.minerealms.ImmersiveAstra.gcyr.mixin;

import argent_matter.gcyr.client.dimension.ClientModSkies;
import cn.minerealms.ImmersiveAstra.compat.gcyr.client.GcyrClientSky;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ClientModSkies.class, remap = false)
abstract class EarthOrbitSkyMixin {
    @Inject(method = "register", at = @At("TAIL"))
    private static void rocket$useContinuousEarthSky(CallbackInfo ci) {
        new GcyrClientSky().run();
    }
}
