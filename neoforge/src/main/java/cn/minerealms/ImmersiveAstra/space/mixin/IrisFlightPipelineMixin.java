package cn.minerealms.ImmersiveAstra.space.mixin;

import cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.Iris", remap = false)
abstract class IrisFlightPipelineMixin {
    @Inject(require = 0, method = "destroyEverything", at = @At("HEAD"), remap = false)
    private static void rocket$resetTemporalHistory(CallbackInfo ci) {
        ShaderpackBridge.resetCameraHistory();
    }

    @Inject(require = 0, method = "getCurrentDimension", at = @At("HEAD"), cancellable = true, remap = false)
    private static void rocket$shareFlightPipeline(CallbackInfoReturnable<Object> ci) {
        Object shared = ShaderpackBridge.sharedPipelineDimension();
        if (shared != null) ci.setReturnValue(shared);
    }
}
