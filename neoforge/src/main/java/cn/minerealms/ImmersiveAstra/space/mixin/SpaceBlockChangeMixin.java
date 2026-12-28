package cn.minerealms.ImmersiveAstra.space.mixin;

import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeLaw;
import cn.minerealms.ImmersiveAstra.space.SpaceEnvironment;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Level.class, remap = false)
abstract class SpaceBlockChangeMixin {
    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At("HEAD"), cancellable = true)
    private void astra$coldBlockState(BlockPos pos, BlockState state, int flags, int recursionLimit,
                                      CallbackInfoReturnable<Boolean> info) {
        Level level = (Level) (Object) this;
        if (ExchangeLaw.protectedBlock(level, pos)) {
            info.setReturnValue(false);
            return;
        }
        if (level.isClientSide && !SpaceEnvironment.inSpace(level)) return;
        BlockState replacement = SpaceEnvironment.climateState(level, pos, state);
        if (replacement == state) return;
        if (state.getBlock() instanceof BaseFireBlock) {
            info.setReturnValue(false);
        } else {
            info.setReturnValue(level.setBlock(pos, replacement, flags, recursionLimit));
        }
    }
}
