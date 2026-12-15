package cn.minerealms.armory;

import com.gregtechceu.gtceu.api.addon.GTAddon;
import com.gregtechceu.gtceu.api.addon.IGTAddon;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;
import com.gregtechceu.gtceu.common.recipe.builder.GTRecipeBuilder;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import com.gregtechceu.gtceu.data.material.GTMaterials;

@GTAddon(Armory.ID)
public final class ArmoryAddon implements IGTAddon {
    private static final GTRegistrate REGISTRY = GTRegistrate.create(Armory.ID);

    @Override public GTRegistrate getRegistrate() { return REGISTRY; }
    @Override public void gtInitComplete() {}

    interface Sink { void accept(GTRecipeBuilder recipe); }

    static GTRecipeBuilder builder(String path, boolean line) {
        return (line ? GTRecipeTypes.ASSEMBLY_LINE_RECIPES : GTRecipeTypes.ASSEMBLER_RECIPES)
                .recipeBuilder(Armory.id(path)).inputFluids(GTMaterials.SolderingAlloy.getFluid(line ? 576 : 72));
    }

    @Override public void addRecipes(net.minecraft.data.recipes.RecipeOutput output) {
        Factory.register(recipe -> recipe.save(output));
    }
}
