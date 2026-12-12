package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.space.SpaceEnvironment;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BaseFireBlock.class, remap = false)
abstract class SpaceFirePlacementMixin {
    @Inject(method = {"canBePlacedAt", "m_49255_"}, at = @At("HEAD"), cancellable = true)
    private static void astra$requireHeat(Level level, BlockPos pos, Direction facing, CallbackInfoReturnable<Boolean> info) {
        if (SpaceEnvironment.unheated(level, pos)) info.setReturnValue(false);
    }
}
