package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Entity.class, remap = false)
abstract class OrbitalGravityMixin {
    @Inject(method = {"isNoGravity", "m_20068_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void astra$orbitalGravity(CallbackInfoReturnable<Boolean> info) {
        if (PlanetRegistry.weightless(((Entity) (Object) this).level())) info.setReturnValue(true);
    }
}
