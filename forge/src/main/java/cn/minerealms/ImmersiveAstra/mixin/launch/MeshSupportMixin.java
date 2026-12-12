package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.launch.physics.LaunchCollisions;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=ServerGamePacketListenerImpl.class,remap=false)
abstract class MeshSupportMixin {
    @Inject(method={"noBlocksAround","m_9793_"},at=@At("RETURN"),cancellable=true,remap=false)
    private void rocket$fittedSupport(Entity entity, CallbackInfoReturnable<Boolean> ci) {
        if(ci.getReturnValue()&&LaunchCollisions.supported(entity.level(),entity,entity.position(),.55))ci.setReturnValue(false);
    }
}
