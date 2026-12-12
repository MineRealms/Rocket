package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(value = ThrowableProjectile.class, remap = false)
abstract class LunarThrowableGravityMixin {
    @Group(name = "lunarThrowableGravity", min = 1, max = 1)
    @ModifyArg(method = "tick", index = 1, require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/projectile/ThrowableProjectile;setDeltaMovement(DDD)V"))
    private double astra$namedGravity(double newY) {
        return astra$scaledVelocity(newY);
    }

    @Group(name = "lunarThrowableGravity", min = 1, max = 1)
    @ModifyArg(method = "m_8119_", index = 1, require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/projectile/ThrowableProjectile;m_20334_(DDD)V"))
    private double astra$srgGravity(double newY) {
        return astra$scaledVelocity(newY);
    }

    @Unique
    private double astra$scaledVelocity(double newY) {
        var projectile = (ThrowableProjectile) (Object) this;
        double scale = PlanetRegistry.gravityScale(projectile.level());
        if (scale == 1.0) return newY;
        double previousY = projectile.getDeltaMovement().y;
        return previousY + (newY - previousY) * scale;
    }
}
