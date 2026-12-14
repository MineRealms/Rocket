package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.station.StationVisibility;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FlowingFluid.class)
public abstract class StationFluidMixin {
    @Inject(method = {"spreadTo", "m_6364_"}, remap = false, at = @At("HEAD"), cancellable = true)
    private void astra$siteBoundary(LevelAccessor world, BlockPos target, BlockState state,
                                   Direction direction, FluidState fluid, CallbackInfo callback) {
        if (world instanceof ServerLevel level
                && !StationVisibility.mayFlowAcross(level,target.relative(direction.getOpposite()),target)) {
            callback.cancel();
        }
    }
}
