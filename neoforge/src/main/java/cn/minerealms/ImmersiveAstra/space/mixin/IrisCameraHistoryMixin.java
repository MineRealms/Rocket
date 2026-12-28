package cn.minerealms.ImmersiveAstra.space.mixin;

import cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Rebase the previous sample before Iris advances its per-program camera history. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.CameraUniforms$CameraPositionTracker", remap = false)
abstract class IrisCameraHistoryMixin {
    @Shadow private Vector3d currentCameraPosition;
    @Shadow private Vector3d currentCameraPositionUnshifted;
    @Unique private long rocket$epoch;
    @Unique private Vec3 rocket$translation;
    @Unique private boolean rocket$sampled;

    @Inject(require = 0, method = "<init>", at = @At("RETURN"), remap = false)
    private void rocket$initializeHistory(CallbackInfo ci) {
        rocket$epoch = ShaderpackBridge.cameraHistoryEpoch();
        rocket$translation = ShaderpackBridge.cameraHistoryTranslation();
    }

    @Inject(require = 0, method = "update", at = @At("HEAD"), remap = false)
    private void rocket$translateHistory(CallbackInfo ci) {
        long epoch = ShaderpackBridge.cameraHistoryEpoch();
        Vec3 translation = ShaderpackBridge.cameraHistoryTranslation();
        if (rocket$sampled && rocket$epoch == epoch && rocket$translation != null) {
            Vec3 delta = translation.subtract(rocket$translation);
            if (!delta.equals(Vec3.ZERO)) {
                currentCameraPosition.add(delta.x, delta.y, delta.z);
                currentCameraPositionUnshifted.add(delta.x, delta.y, delta.z);
                ShaderpackBridge.recordCameraHistoryRebase();
            }
        }
        rocket$epoch = epoch;
        rocket$translation = translation;
        rocket$sampled = true;
    }
}
