package cn.minerealms.ImmersiveAstra.civilization;

import com.google.gson.JsonObject;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;

final class FerricMoldRecipe extends ShapelessRecipe {
    FerricMoldRecipe(ShapelessRecipe recipe) {
        super(recipe.getId(), recipe.getGroup(), recipe.category(), recipe.getResultItem(RegistryAccess.EMPTY), recipe.getIngredients());
    }

    @Override public RecipeSerializer<?> getSerializer() { return ExpeditionMaterials.FERRIC_MOLD.get(); }

    @Override public NonNullList<ItemStack> getRemainingItems(CraftingContainer grid) {
        var remainder = super.getRemainingItems(grid);
        for (int i = 0; i < grid.getContainerSize(); i++) {
            var stack = grid.getItem(i);
            if (stack.is(Civilization.MEMBRANE.get())) remainder.set(i, stack.copyWithCount(1));
        }
        return remainder;
    }

    static final class Serializer extends ShapelessRecipe.Serializer {
        @Override public ShapelessRecipe fromJson(ResourceLocation id, JsonObject json) {
            return new FerricMoldRecipe(super.fromJson(id, json));
        }

        @Override public ShapelessRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buffer) {
            return new FerricMoldRecipe(super.fromNetwork(id, buffer));
        }
    }
}
