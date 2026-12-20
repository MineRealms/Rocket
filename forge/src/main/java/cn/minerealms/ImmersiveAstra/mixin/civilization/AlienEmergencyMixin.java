package cn.minerealms.ImmersiveAstra.mixin.civilization;

import cn.minerealms.ImmersiveAstra.civilization.AlienTerritory;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ServerLevel.class, remap = false)
abstract class AlienEmergencyMixin {
    @Inject(method = {"onBlockStateChange", "m_6559_"}, at = @At("RETURN"), remap = false)
    private void astra$observeNewEmergency(BlockPos pos, BlockState before, BlockState after, CallbackInfo ci) {
        AlienTerritory.emergencyBlockChanged((ServerLevel) (Object) this, pos, before, after);
    }
}
