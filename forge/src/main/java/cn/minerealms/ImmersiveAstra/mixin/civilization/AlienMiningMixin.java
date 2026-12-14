package cn.minerealms.ImmersiveAstra.mixin.civilization;

import cn.minerealms.ImmersiveAstra.civilization.AlienTerritory;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ServerPlayerGameMode.class, remap = false)
abstract class AlienMiningMixin {
    @Inject(method = {"destroyBlock", "m_9280_"}, at = @At("HEAD"), remap = false)
    private void astra$beginMining(BlockPos pos, CallbackInfoReturnable<Boolean> callback) {
        AlienTerritory.startMining(pos);
    }

    @Inject(method = {"destroyBlock", "m_9280_"}, at = @At("RETURN"), remap = false)
    private void astra$finishMining(BlockPos pos, CallbackInfoReturnable<Boolean> callback) {
        AlienTerritory.finishMining(pos, callback.getReturnValueZ());
    }
}
