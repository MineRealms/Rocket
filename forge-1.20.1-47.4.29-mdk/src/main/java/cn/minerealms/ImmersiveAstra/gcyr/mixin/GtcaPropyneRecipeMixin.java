package cn.minerealms.ImmersiveAstra.gcyr.mixin;

import com.gregtechceu.gtceu.api.data.chemical.material.stack.MaterialEntry;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Slice;

@Pseudo
@Mixin(targets = "net.mordgren.gtca.data.recipe.ChemicalRecipes", remap = false)
abstract class GtcaPropyneRecipeMixin {
    @ModifyArg(method = "mappline(Ljava/util/function/Consumer;)V",
            slice = @Slice(from = @At(value = "CONSTANT", args = "stringValue=propyne"),
                    to = @At(value = "CONSTANT", args = "stringValue=propadiene")),
            at = @At(value = "INVOKE", target = "Lcom/gregtechceu/gtceu/data/recipe/builder/GTRecipeBuilder;"
                    + "outputItems(Ljava/lang/Object;I)Lcom/gregtechceu/gtceu/data/recipe/builder/GTRecipeBuilder;"),
            index = 0, require = 0)
    private static Object immersiveastra$useCarbonDust(Object output) {
        return output == GTMaterials.Carbon ? new MaterialEntry(TagPrefix.dust, GTMaterials.Carbon) : output;
    }
}
