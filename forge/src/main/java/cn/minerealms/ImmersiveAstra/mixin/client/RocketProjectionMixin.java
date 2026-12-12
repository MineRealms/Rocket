package cn.minerealms.ImmersiveAstra.mixin.client;

import cn.minerealms.ImmersiveAstra.client.rocket.RocketClient;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=GameRenderer.class,remap=false)
public abstract class RocketProjectionMixin {
    @Group(name="immersiveastra$farPlane",min=1,max=1)
    @Inject(method="getDepthFar",at=@At("RETURN"),cancellable=true,require=0,remap=false)
    private void immersiveastra$developmentFar(CallbackInfoReturnable<Float> callback){immersiveastra$far(callback);}
    @Group(name="immersiveastra$farPlane",min=1,max=1)
    @Inject(method="m_172790_",at=@At("RETURN"),cancellable=true,require=0,remap=false)
    private void immersiveastra$productionFar(CallbackInfoReturnable<Float> callback){immersiveastra$far(callback);}
    private void immersiveastra$far(CallbackInfoReturnable<Float> callback){callback.setReturnValue(Math.max(callback.getReturnValue(),(float)RocketClient.farPlane()));}

    @Group(name="immersiveastra$nearPlane",min=1,max=1)
    @ModifyArg(method="getProjectionMatrix",at=@At(value="INVOKE",target="Lorg/joml/Matrix4f;setPerspective(FFFF)Lorg/joml/Matrix4f;"),index=2,require=0,remap=false)
    private float immersiveastra$developmentNear(float original){return immersiveastra$near(original);}
    @Group(name="immersiveastra$nearPlane",min=1,max=1)
    @ModifyArg(method="m_253088_",at=@At(value="INVOKE",target="Lorg/joml/Matrix4f;setPerspective(FFFF)Lorg/joml/Matrix4f;"),index=2,require=0,remap=false)
    private float immersiveastra$productionNear(float original){return immersiveastra$near(original);}
    private float immersiveastra$near(float original){double far=RocketClient.farPlane();return far>512?Math.max(original,(float)((far-512)/2048)):original;}
}
