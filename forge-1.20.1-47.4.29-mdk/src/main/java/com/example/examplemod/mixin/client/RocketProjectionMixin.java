package com.example.examplemod.mixin.client;

import com.example.examplemod.client.rocket.RocketClient;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=GameRenderer.class,remap=false)
public abstract class RocketProjectionMixin {
    @Group(name="rocketmod$farPlane",min=1,max=1)
    @Inject(method="getDepthFar",at=@At("RETURN"),cancellable=true,require=0,remap=false)
    private void rocketmod$developmentFar(CallbackInfoReturnable<Float> callback){rocketmod$far(callback);}
    @Group(name="rocketmod$farPlane",min=1,max=1)
    @Inject(method="m_172790_",at=@At("RETURN"),cancellable=true,require=0,remap=false)
    private void rocketmod$productionFar(CallbackInfoReturnable<Float> callback){rocketmod$far(callback);}
    private void rocketmod$far(CallbackInfoReturnable<Float> callback){callback.setReturnValue(Math.max(callback.getReturnValue(),(float)RocketClient.farPlane()));}

    @Group(name="rocketmod$nearPlane",min=1,max=1)
    @ModifyArg(method="getProjectionMatrix",at=@At(value="INVOKE",target="Lorg/joml/Matrix4f;setPerspective(FFFF)Lorg/joml/Matrix4f;"),index=2,require=0,remap=false)
    private float rocketmod$developmentNear(float original){return rocketmod$near(original);}
    @Group(name="rocketmod$nearPlane",min=1,max=1)
    @ModifyArg(method="m_253088_",at=@At(value="INVOKE",target="Lorg/joml/Matrix4f;setPerspective(FFFF)Lorg/joml/Matrix4f;"),index=2,require=0,remap=false)
    private float rocketmod$productionNear(float original){return rocketmod$near(original);}
    private float rocketmod$near(float original){double far=RocketClient.farPlane();return far>512?Math.max(original,(float)((far-512)/2048)):original;}
}
