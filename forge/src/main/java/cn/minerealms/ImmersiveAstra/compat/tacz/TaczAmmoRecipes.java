package cn.minerealms.ImmersiveAstra.compat.tacz;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.function.Consumer;

public final class TaczAmmoRecipes {
    private TaczAmmoRecipes() {}

    public static void register(Consumer<FinishedRecipe> provider) {
        var ammo = ForgeRegistries.ITEMS.getValue(ResourceLocation.fromNamespaceAndPath("tacz", "ammo"));
        if (ammo == null || ammo == Items.AIR) return;

        var id = ResourceLocation.parse(TaczIntegration.ROUND);
        var rounds = new ItemStack(ammo, 10);
        rounds.getOrCreateTag().putString("AmmoId", id.toString());

        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id.withPrefix("tacz/"))
                .inputItems(TagPrefix.dust, GTMaterials.Uranium238, 1)
                .inputItems(TagPrefix.plate, GTMaterials.TungstenSteel, 1)
                .inputItems(TagPrefix.plate, GTMaterials.Brass, 2)
                .inputItems(TagPrefix.dust, GTMaterials.RedAlloy, 1)
                .circuitMeta(15).EUt(GTValues.VA[GTValues.EV]).duration(200)
                .outputItems(rounds).save(provider);
    }
}
