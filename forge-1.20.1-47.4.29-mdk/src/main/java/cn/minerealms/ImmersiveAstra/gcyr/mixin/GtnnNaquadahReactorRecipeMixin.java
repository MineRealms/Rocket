package cn.minerealms.ImmersiveAstra.gcyr.mixin;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.stack.MaterialEntry;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Slice;

@Pseudo
@Mixin(targets = "dev.arbor.gtnn.data.recipes.NaquadahReactor", remap = false)
abstract class GtnnNaquadahReactorRecipeMixin {
    @ModifyArg(method = "machine(Ljava/util/function/Consumer;)V",
            slice = @Slice(from = @At(value = "CONSTANT", args = "stringValue=naquadah_reactor_uv")),
            at = @At(value = "INVOKE", target = "Lcom/gregtechceu/gtceu/data/recipe/VanillaRecipeHelper;"
                    + "addShapedRecipe(Ljava/util/function/Consumer;ZLjava/lang/String;"
                    + "Lnet/minecraft/world/item/ItemStack;[Ljava/lang/Object;)V"), index = 4, require = 0)
    private Object[] immersiveastra$useSuperconductingWire(Object[] ingredients) {
        var conductor = GTMaterials.EnrichedNaquadahTriniumEuropiumDuranide;
        if (!ChemicalHelper.get(TagPrefix.cableGtQuadruple, conductor).isEmpty()
                || ChemicalHelper.get(TagPrefix.wireGtQuadruple, conductor).isEmpty()) return ingredients;

        for (int i = 0; i < ingredients.length; i++) {
            if (ingredients[i] instanceof MaterialEntry entry && entry.material() == conductor
                    && entry.tagPrefix() == TagPrefix.cableGtQuadruple) {
                ingredients[i] = new MaterialEntry(TagPrefix.wireGtQuadruple, conductor);
            }
        }
        return ingredients;
    }
}
