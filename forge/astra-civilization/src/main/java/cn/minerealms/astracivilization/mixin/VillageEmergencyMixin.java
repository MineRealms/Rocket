package cn.minerealms.astracivilization.mixin;

import cn.minerealms.astracivilization.bandfolk.VillageRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ServerLevel.class, remap = false)
abstract class VillageEmergencyMixin {
    @Inject(method = {"onBlockStateChange", "m_6559_"}, at = @At("RETURN"), remap = false)
    private void astra$observeNewEmergency(BlockPos pos, BlockState before, BlockState after, CallbackInfo ci) {
        VillageRules.emergencyBlockChanged((ServerLevel) (Object) this, pos, before, after);
    }
}
