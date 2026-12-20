package cn.minerealms.ImmersiveAstra.compat.industry;

import cn.minerealms.ImmersiveAstra.environment.PlanetAtmospheres;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fluids.FluidStack;

import java.util.List;
import java.util.function.Consumer;

/** Adds component extraction to GT's existing Gas Collector. */
final class PlanetGasRecipes {
    private static final List<Site> SITES = List.of(
            new Site("gcyr", "mars", GTValues.IV),
            new Site("gcyr", "venus", GTValues.LuV),
            new Site("immersiveastra", "titan", GTValues.UV));
    private static final List<Component> COMPONENTS = List.of(
            new Component("carbon_dioxide", 17),
            new Component("nitrogen", 18),
            new Component("argon", 19),
            new Component("oxygen", 20),
            new Component("carbon_monoxide", 21),
            new Component("methane", 22));

    private PlanetGasRecipes() {}

    static void register(Consumer<FinishedRecipe> provider) {
        for (Site site : SITES) {
            ResourceLocation dimension = ResourceLocation.fromNamespaceAndPath(site.namespace(), site.path());
            var atmosphere = PlanetAtmospheres.ambient(dimension);
            if (atmosphere.isEmpty()) continue;
            for (Component component : COMPONENTS) {
                var fluid = PlanetAtmospheres.resolveGas("gtceu:" + component.path());
                if (fluid.isEmpty()) continue;
                int amount = atmosphere.get().collectorYield(fluid.get());
                if (amount <= 0) continue;

                ResourceLocation recipe = ResourceLocation.fromNamespaceAndPath("immersiveastra",
                        "atmosphere/" + site.path() + "/" + component.path());
                GTRecipeTypes.GAS_COLLECTOR_RECIPES.recipeBuilder(recipe)
                        .circuitMeta(site.circuit(component))
                        .dimension(dimension)
                        .outputFluids(new FluidStack(fluid.get(), amount))
                        .duration(600)
                        .EUt(GTValues.VA[site.tier()])
                        .save(provider);
            }
        }
    }

    private record Site(String namespace, String path, int tier) {
        // GT indexes by machine inputs before evaluating the dimension condition.
        int circuit(Component component) {
            if (path.equals("venus")) return component.circuit() + 6;
            if (path.equals("titan") && component.path().equals("nitrogen")) return 25;
            return component.circuit();
        }
    }

    private record Component(String path, int circuit) {}
}
