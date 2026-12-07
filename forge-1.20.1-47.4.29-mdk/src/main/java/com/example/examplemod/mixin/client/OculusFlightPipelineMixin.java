package com.example.examplemod.mixin.client;

import com.example.examplemod.client.render.ShaderpackBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.Iris", remap = false)
abstract class OculusFlightPipelineMixin {
    @Inject(method = "getCurrentDimension", at = @At("HEAD"), cancellable = true, remap = false)
    private static void rocket$shareFlightPipeline(CallbackInfoReturnable<Object> ci) {
        Object shared = ShaderpackBridge.sharedPipelineDimension();
        if (shared != null) ci.setReturnValue(shared);
    }
}
