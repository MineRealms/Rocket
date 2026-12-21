package cn.minerealms.astracivilization.mixin;

import cn.minerealms.astracivilization.bandfolk.CycleReceipt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observe real completions and serialize recipe starts on opted-in shared controllers. */
@Pseudo
@Mixin(targets="com.gregtechceu.gtceu.api.machine.trait.RecipeLogic",remap=false)
abstract class BandfolkCycleMixin {
    @Inject(method="findAndHandleRecipe",at=@At("HEAD"),cancellable=true,require=1)
    private void bandfolk$respectSharedPort(CallbackInfo ci) {
        if (CycleReceipt.pendingPeer(this)) ci.cancel();
    }

    @Inject(method="onRecipeFinish",at=@At("HEAD"),require=0)
    private void bandfolk$finishing(CallbackInfo ci) { CycleReceipt.observe(this,false); }

    @Inject(method="onRecipeFinish",at=@At("RETURN"),require=0)
    private void bandfolk$finished(CallbackInfo ci) { CycleReceipt.observe(this,true); }
}
