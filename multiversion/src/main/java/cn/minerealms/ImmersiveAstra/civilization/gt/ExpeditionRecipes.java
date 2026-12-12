package cn.minerealms.ImmersiveAstra.civilization.gt;

import static com.gregtechceu.gtceu.api.tag.TagPrefix.plate;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.civilization.Civilization;
import cn.minerealms.ImmersiveAstra.civilization.ExpeditionMaterials;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;

public final class ExpeditionRecipes {
    public static void register(RecipeOutput output) {
        if (!ModList.get().isLoaded("gcyr")) return;
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "expedition/etched_resonance_plate"))
                .notConsumable(Civilization.STANDARD.get())
                .inputItems(ExpeditionMaterials.GROUND_OPTICAL_GLASS.get(), 2)
                .inputItems(ExpeditionMaterials.SINTERED_REGOLITH_BINDER.get())
                .inputItems(plate, GTMaterials.StainlessSteel, 1)
                .outputItems(ExpeditionMaterials.ETCHED_RESONANCE_PLATE.get())
                .EUt(GTValues.VA[GTValues.EV]).duration(240).save(output);
    }

    private ExpeditionRecipes() {}
}
