package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import net.minecraft.world.entity.projectile.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(value = AbstractArrow.class, remap = false)
abstract class LunarArrowGravityMixin {
    @ModifyConstant(method = {"tick", "m_8119_"}, constant = @Constant(doubleValue = (double) 0.05f))
    private double astra$lunarGravity(double gravity) {
        return gravity * PlanetRegistry.gravityScale(((AbstractArrow) (Object) this).level());
    }
}
