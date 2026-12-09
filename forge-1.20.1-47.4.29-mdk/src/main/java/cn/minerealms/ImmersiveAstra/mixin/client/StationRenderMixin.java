package cn.minerealms.ImmersiveAstra.mixin.client;

import cn.minerealms.ImmersiveAstra.client.render.ClientStationScene;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=EntityRenderDispatcher.class,remap=false)
public abstract class StationRenderMixin {
    @Group(name="astra$stationRender",min=1,max=1)
    @Inject(method="shouldRender(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDD)Z",at=@At("HEAD"),cancellable=true,require=0,remap=false)
    private void astra$development(Entity entity,Frustum frustum,double x,double y,double z,CallbackInfoReturnable<Boolean> ci){
        if(!ClientStationScene.canRender(entity))ci.setReturnValue(false);
    }

    @Group(name="astra$stationRender",min=1,max=1)
    @Inject(method="m_114397_(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDD)Z",at=@At("HEAD"),cancellable=true,require=0,remap=false)
    private void astra$production(Entity entity,Frustum frustum,double x,double y,double z,CallbackInfoReturnable<Boolean> ci){
        if(!ClientStationScene.canRender(entity))ci.setReturnValue(false);
    }
}
