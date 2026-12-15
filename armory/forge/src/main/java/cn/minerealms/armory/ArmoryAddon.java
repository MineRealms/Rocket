package cn.minerealms.armory;

import com.gregtechceu.gtceu.api.addon.GTAddon;
import com.gregtechceu.gtceu.api.addon.IGTAddon;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.GTMaterials;

@GTAddon
public final class ArmoryAddon implements IGTAddon {
    private static final GTRegistrate REGISTRY = GTRegistrate.create(Armory.ID);

    @Override public GTRegistrate getRegistrate() { return REGISTRY; }
    @Override public void initializeAddon() {}
    @Override public String addonModId() { return Armory.ID; }

    interface Sink { void accept(GTRecipeBuilder recipe); }

    static GTRecipeBuilder builder(String path, boolean line) {
        return (line ? GTRecipeTypes.ASSEMBLY_LINE_RECIPES : GTRecipeTypes.ASSEMBLER_RECIPES)
                .recipeBuilder(Armory.id(path)).inputFluids(GTMaterials.SolderingAlloy.getFluid(line ? 576 : 72));
    }

    @Override public void addRecipes(java.util.function.Consumer<net.minecraft.data.recipes.FinishedRecipe> output) {
        Factory.register(recipe -> recipe.save(output));
    }
}
