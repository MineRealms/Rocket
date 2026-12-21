package cn.minerealms.astracivilization.mixin;

import cn.minerealms.astracivilization.bandfolk.CycleReceipt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Optional observer. Never modifies GT progress, rolls, outputs or recipe selection. */
@Pseudo
@Mixin(targets="com.gregtechceu.gtceu.api.machine.trait.RecipeLogic",remap=false)
abstract class BandfolkCycleMixin {
    @Inject(method="onRecipeFinish",at=@At("HEAD"),require=0)
    private void bandfolk$finishing(CallbackInfo ci) { CycleReceipt.observe(this,false); }

    @Inject(method="onRecipeFinish",at=@At("RETURN"),require=0)
    private void bandfolk$finished(CallbackInfo ci) { CycleReceipt.observe(this,true); }
}
