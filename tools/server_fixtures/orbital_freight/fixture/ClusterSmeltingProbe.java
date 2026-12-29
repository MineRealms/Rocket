package cn.minerealms.ImmersiveAstra.freight;

import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.mojang.logging.LogUtils;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmeltingRecipe;

/** Compare the indexed recipe to a real furnace lookup after tags have bound. */
final class ClusterSmeltingProbe {
    static void run(ServerLevel level) {
        int tested = 0;
        for (var metal : List.of("copper", "tin", "lead", "silver")) {
            var id = ResourceLocation.parse("thaumcraft:compat/native_" + metal + "_cluster_smelting");
            var recipes = level.getRecipeManager();
            if (!(recipes.byKey(id).orElse(null) instanceof SmeltingRecipe cluster)
                    || !cluster.getClass().getName().equals("dev.tc4port.thaumcraft.recipe.CommonMetalSmeltingRecipe"))
                continue;
            var input = cluster.getIngredients().get(0).getItems()[0];
            var inventory = new SimpleContainer(input.copy());
            var expected = recipes.getRecipeFor(RecipeType.SMELTING, inventory, level).orElseThrow()
                    .assemble(inventory, level.registryAccess());
            var indexed = GTRecipeTypes.FURNACE_RECIPES.db().find(
                    Map.of(ItemRecipeCapability.CAP, List.<Object>of(input.copy())), recipe -> true);
            if (expected.isEmpty() || indexed == null || RecipeHelper.getOutputContents(indexed, ItemRecipeCapability.CAP)
                    .stream().flatMap(k -> Arrays.stream(k.getItems())).noneMatch(stack -> ItemStack.matches(stack, expected)))
                throw new AssertionError("GT furnace output mismatch for " + id + ", expected " + expected);
            tested++;
        }
        LogUtils.getLogger().info("IA_CLUSTER indexed furnace outputs matched {} present recipes", tested);
    }
}
