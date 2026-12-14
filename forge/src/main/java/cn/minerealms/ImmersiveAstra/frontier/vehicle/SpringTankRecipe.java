package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import com.google.gson.JsonObject;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/** A shapeless upgrade that carries the deployed vehicle's state into the new kit. */
final class SpringTankRecipe extends ShapelessRecipe {
    private SpringTankRecipe(ShapelessRecipe recipe) {
        super(recipe.getId(), recipe.getGroup(), recipe.category(),
                recipe.getResultItem(RegistryAccess.EMPTY), recipe.getIngredients());
    }

    @Override public ItemStack assemble(CraftingContainer grid, RegistryAccess registries) {
        ItemStack output = super.assemble(grid, registries);
        for (int index = 0; index < grid.getContainerSize(); index++) {
            ItemStack kit = grid.getItem(index);
            if (kit.is(ArmoredVehicles.KIT.get()) && kit.hasTag()) {
                output.setTag(kit.getTag().copy());
                break;
            }
        }
        return output;
    }

    @Override public RecipeSerializer<?> getSerializer() { return ArmoredVehicles.SPRING_UPGRADE.get(); }

    static final class Serializer implements RecipeSerializer<SpringTankRecipe> {
        @Override public SpringTankRecipe fromJson(ResourceLocation id, JsonObject json) {
            return new SpringTankRecipe(RecipeSerializer.SHAPELESS_RECIPE.fromJson(id, json));
        }

        @Override public SpringTankRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buffer) {
            return new SpringTankRecipe(RecipeSerializer.SHAPELESS_RECIPE.fromNetwork(id, buffer));
        }

        @Override public void toNetwork(FriendlyByteBuf buffer, SpringTankRecipe recipe) {
            RecipeSerializer.SHAPELESS_RECIPE.toNetwork(buffer, recipe);
        }
    }
}
