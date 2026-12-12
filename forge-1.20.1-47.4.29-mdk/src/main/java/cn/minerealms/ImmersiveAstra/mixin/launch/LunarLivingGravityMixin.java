package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = LivingEntity.class, remap = false)
abstract class LunarLivingGravityMixin {
    // Forge reads its gravity attribute after assigning the vanilla default in travel.
    @ModifyVariable(method = {"travel", "m_7023_"}, at = @At("STORE"), ordinal = 0)
    private double astra$lunarGravity(double gravity) {
        return gravity * PlanetRegistry.gravityScale(((LivingEntity) (Object) this).level());
    }
}
