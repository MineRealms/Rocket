package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.space.SpaceEnvironment;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Biome.class, remap = false)
abstract class VacuumPrecipitationMixin {
    @Inject(method = {"shouldSnow", "m_47519_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void astra$noSnow(LevelReader world, BlockPos pos, CallbackInfoReturnable<Boolean> info) {
        if (world instanceof Level level && SpaceEnvironment.offworld(level)) info.setReturnValue(false);
    }

    @Inject(method = {"shouldFreeze(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;Z)Z", "m_47480_"},
            at = @At("HEAD"), cancellable = true, remap = false)
    private void astra$noWeatherIce(LevelReader world, BlockPos pos, boolean mustBeAtEdge, CallbackInfoReturnable<Boolean> info) {
        if (world instanceof Level level && SpaceEnvironment.offworld(level)) info.setReturnValue(false);
    }
}
