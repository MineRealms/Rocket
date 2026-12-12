package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(value = {ItemEntity.class, FallingBlockEntity.class}, remap = false)
abstract class LunarFallingGravityMixin {
    @ModifyConstant(method = {"tick", "m_8119_"}, constant = @Constant(doubleValue = -0.04))
    private double astra$lunarGravity(double gravity) {
        return gravity * PlanetRegistry.gravityScale(((Entity) (Object) this).level());
    }
}
