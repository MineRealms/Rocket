package cn.minerealms.ImmersiveAstra.gcyr.mixin;

import argent_matter.gcyr.common.entity.RocketGravity;
import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = RocketGravity.class, remap = false)
abstract class RocketGravityMixin {
    @Inject(method = "get", at = @At("HEAD"), cancellable = true)
    private static void astra$orbitalRocketGravity(Level level, CallbackInfoReturnable<Double> info) {
        if (PlanetRegistry.zeroGravity(level)) {
            info.setReturnValue(0d);
        } else {
            double scale = PlanetRegistry.gravityScale(level);
            if (scale != 1) info.setReturnValue(RocketGravity.DEFAULT_GRAVITY * scale);
        }
    }
}
