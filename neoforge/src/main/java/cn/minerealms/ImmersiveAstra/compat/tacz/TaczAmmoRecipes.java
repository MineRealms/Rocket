package cn.minerealms.ImmersiveAstra.compat.tacz;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.tag.TagPrefix;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

public final class TaczAmmoRecipes {
    private TaczAmmoRecipes() {}

    public static void register(RecipeOutput provider) {
        var ammo = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("tacz", "ammo"));
        if (ammo.isEmpty()) return;

        var id = ResourceLocation.parse(TaczIntegration.ROUND);
        var rounds = new ItemStack(ammo.get(), 10);
        CustomData.update(DataComponents.CUSTOM_DATA, rounds, tag -> tag.putString("AmmoId", id.toString()));
        // Mirror TaCZ's setAmmoId even when GT loads before the ammo index.
        rounds.set(DataComponents.MAX_STACK_SIZE, 30);

        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id.withPrefix("tacz/"))
                .inputItems(TagPrefix.dust, GTMaterials.Uranium238, 1)
                .inputItems(TagPrefix.plate, GTMaterials.TungstenSteel, 1)
                .inputItems(TagPrefix.plate, GTMaterials.Brass, 2)
                .inputItems(TagPrefix.dust, GTMaterials.RedAlloy, 1)
                .circuitMeta(15).EUt(GTValues.VA[GTValues.EV]).duration(200)
                .outputItems(rounds).save(provider);
    }
}
