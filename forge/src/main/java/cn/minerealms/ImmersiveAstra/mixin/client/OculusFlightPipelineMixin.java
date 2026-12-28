package cn.minerealms.ImmersiveAstra.mixin.client;

import cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.Iris", remap = false)
abstract class OculusFlightPipelineMixin {
    @Inject(method = "destroyEverything", at = @At("HEAD"), remap = false)
    private static void rocket$resetTemporalHistory(CallbackInfo ci) {
        ShaderpackBridge.resetCameraHistory();
    }

    @Inject(method = "getCurrentDimension", at = @At("HEAD"), cancellable = true, remap = false)
    private static void rocket$shareFlightPipeline(CallbackInfoReturnable<Object> ci) {
        Object shared = ShaderpackBridge.sharedPipelineDimension();
        if (shared != null) ci.setReturnValue(shared);
    }
}
