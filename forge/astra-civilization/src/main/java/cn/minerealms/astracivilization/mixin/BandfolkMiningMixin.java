package cn.minerealms.astracivilization.mixin;

import cn.minerealms.astracivilization.bandfolk.VillageRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ServerPlayerGameMode.class, remap = false)
abstract class BandfolkMiningMixin {
    @Inject(method = {"destroyBlock", "m_9280_"}, at = @At("HEAD"), remap = false)
    private void bandfolk$beginMining(BlockPos pos, CallbackInfoReturnable<Boolean> callback) {
        VillageRules.startMining(pos);
    }

    @Inject(method = {"destroyBlock", "m_9280_"}, at = @At("RETURN"), remap = false)
    private void bandfolk$finishMining(BlockPos pos, CallbackInfoReturnable<Boolean> callback) {
        VillageRules.finishMining(pos, callback.getReturnValueZ());
    }
}
