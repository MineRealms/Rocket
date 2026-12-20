package cn.minerealms.ImmersiveAstra.mixin.client;

import cn.minerealms.ImmersiveAstra.client.rocket.ElevatorClientMeshes;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.culling.Frustum;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets="net.irisshaders.iris.shadows.ShadowRenderer",remap=false)
abstract class OculusElevatorShadowMixin {
    @Shadow public static Matrix4f MODELVIEW;
    @Shadow public static Frustum FRUSTUM;
    @Shadow @Final private RenderBuffers buffers;

    // Both entity paths can be disabled by the shader pack. Submit before readyUp / endBatch,
    // while the shadow view and its dedicated render buffers are still active.
    @Inject(method="renderShadows", at=@At(value="CONSTANT", args="stringValue=draw entities"),
            require=0, remap=false)
    private void ia$shadowCables(@Coerce Object level, Camera camera, CallbackInfo ci) {
        if (MODELVIEW == null) return;
        var pose = new PoseStack();
        pose.last().pose().set(MODELVIEW);
        pose.last().normal().set(MODELVIEW);
        ElevatorClientMeshes.shadowCables(pose, buffers.bufferSource(), FRUSTUM, camera.getPosition(),
                Minecraft.getInstance().getFrameTime());
    }
}
