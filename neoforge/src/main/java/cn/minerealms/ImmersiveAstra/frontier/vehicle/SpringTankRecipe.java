package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/** A shapeless upgrade that carries the deployed vehicle's state into the new kit. */
final class SpringTankRecipe extends ShapelessRecipe {
    private SpringTankRecipe(ShapelessRecipe recipe) {
        super(recipe.getGroup(), recipe.category(), recipe.getResultItem(RegistryAccess.EMPTY), recipe.getIngredients());
    }

    @Override public ItemStack assemble(CraftingInput grid, HolderLookup.Provider registries) {
        ItemStack output = super.assemble(grid, registries);
        for (int index = 0; index < grid.size(); index++) {
            ItemStack kit = grid.getItem(index);
            if (kit.is(ArmoredVehicles.KIT.get())) {
                output.applyComponents(kit.getComponentsPatch());
                break;
            }
        }
        return output;
    }

    @Override public RecipeSerializer<?> getSerializer() { return ArmoredVehicles.SPRING_UPGRADE.get(); }

    static final class Serializer implements RecipeSerializer<SpringTankRecipe> {
        @Override public MapCodec<SpringTankRecipe> codec() {
            return RecipeSerializer.SHAPELESS_RECIPE.codec().xmap(SpringTankRecipe::new, recipe -> recipe);
        }

        @Override public StreamCodec<RegistryFriendlyByteBuf, SpringTankRecipe> streamCodec() {
            return RecipeSerializer.SHAPELESS_RECIPE.streamCodec().map(SpringTankRecipe::new, recipe -> recipe);
        }
    }
}
