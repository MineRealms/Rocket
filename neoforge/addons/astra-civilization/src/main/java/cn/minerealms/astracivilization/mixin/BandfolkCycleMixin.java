package cn.minerealms.astracivilization.mixin;

import cn.minerealms.astracivilization.bandfolk.FactoryGT;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Optional GTCEu hook. Read the live recipe before GT clears it, and actual output afterwards. */
@Pseudo
@Mixin(targets="com.gregtechceu.gtceu.api.machine.trait.RecipeLogic",remap=false)
abstract class BandfolkCycleMixin {
    @Inject(method="onRecipeFinish()V",at=@At("HEAD"),require=0)
    private void bandfolk$observeStart(CallbackInfo ci) { FactoryGT.cycle(this,false); }

    @Inject(method="onRecipeFinish()V",at=@At("RETURN"),require=0)
    private void bandfolk$observeEnd(CallbackInfo ci) { FactoryGT.cycle(this,true); }
}
