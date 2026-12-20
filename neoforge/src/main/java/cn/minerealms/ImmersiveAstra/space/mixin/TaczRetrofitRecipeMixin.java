package cn.minerealms.ImmersiveAstra.space.mixin;

import cn.minerealms.ImmersiveAstra.compat.tacz.TaczRetrofit;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.ActionResult;
import com.gregtechceu.gtceu.api.recipe.kind.GTRecipe;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = RecipeLogic.class, remap = false)
public abstract class TaczRetrofitRecipeMixin {
    @Shadow
    protected abstract ActionResult handleRecipeIO(GTRecipe recipe, IO io);

    @Inject(method = "matchRecipe", at = @At("HEAD"), cancellable = true)
    private void immersiveastra$recheckRetrofitInput(GTRecipe recipe, CallbackInfoReturnable<ActionResult> callback) {
        if (!TaczRetrofit.isRetrofitRecipe(recipe)) return;
        var logic = (RecipeLogic) (Object) this;
        if (!TaczRetrofit.canStart(recipe, logic.machine)) {
            callback.setReturnValue(ActionResult.fail(Component.translatable("gtceu.recipe_logic.insufficient_in"),
                    ItemRecipeCapability.CAP, IO.IN));
            return;
        }
        var output = TaczRetrofit.handleOutput(recipe, logic.machine, true);
        if (!output.isSuccess()) callback.setReturnValue(output);
    }

    @Inject(method = "onRecipeFinish", at = @At("HEAD"), cancellable = true)
    private void immersiveastra$finishRetrofit(CallbackInfo callback) {
        var logic = (RecipeLogic) (Object) this;
        var recipe = logic.getLastRecipe();
        if (!TaczRetrofit.isRetrofitRecipe(recipe)) return;
        // GT ignores the output result at finish. Leave progress intact and retry on the next tick.
        var output = TaczRetrofit.handleOutput(recipe, logic.machine, false);
        if (!output.isSuccess()) {
            logic.setWaiting(output.reason());
            callback.cancel();
        }
    }

    @Redirect(method = "onRecipeFinish", at = @At(value = "INVOKE",
            target = "Lcom/gregtechceu/gtceu/api/machine/trait/RecipeLogic;handleRecipeIO(Lcom/gregtechceu/gtceu/api/recipe/kind/GTRecipe;Lcom/gregtechceu/gtceu/api/capability/recipe/IO;)Lcom/gregtechceu/gtceu/api/recipe/ActionResult;"))
    private ActionResult immersiveastra$skipInsertedRetrofit(RecipeLogic logic, GTRecipe recipe, IO io) {
        return TaczRetrofit.isRetrofitRecipe(recipe) ? ActionResult.SUCCESS : handleRecipeIO(recipe, io);
    }
}
