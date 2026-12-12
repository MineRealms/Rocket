package cn.minerealms.ImmersiveAstra.space.mixin;

import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Entity.class, remap = false)
abstract class OrbitalGravityMixin {
    @Inject(method = "getGravity", at = @At("HEAD"), cancellable = true, remap = false)
    private void astra$orbitalGravity(CallbackInfoReturnable<Double> info) {
        var entity = (Entity)(Object)this;
        if (SpaceRuntime.inSpace(entity.level()) && (!(entity instanceof net.minecraft.world.entity.LivingEntity living)
                || !SpaceRuntime.hasGravityField(living))) info.setReturnValue(0.0D);
    }
}
