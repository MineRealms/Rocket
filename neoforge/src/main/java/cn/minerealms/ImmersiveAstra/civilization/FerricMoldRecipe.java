package cn.minerealms.ImmersiveAstra.civilization;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;

final class FerricMoldRecipe extends ShapelessRecipe {
    FerricMoldRecipe(ShapelessRecipe recipe) {
        super(recipe.getGroup(), recipe.category(), recipe.getResultItem(RegistryAccess.EMPTY), recipe.getIngredients());
    }

    @Override public RecipeSerializer<?> getSerializer() { return ExpeditionMaterials.FERRIC_MOLD.get(); }

    @Override public NonNullList<ItemStack> getRemainingItems(CraftingInput grid) {
        var remainder = super.getRemainingItems(grid);
        for (int i = 0; i < grid.size(); i++) {
            var stack = grid.getItem(i);
            if (stack.is(Civilization.MEMBRANE.get())) remainder.set(i, stack.copyWithCount(1));
        }
        return remainder;
    }

    static final class Serializer extends ShapelessRecipe.Serializer {
        private final MapCodec<ShapelessRecipe> data = super.codec().xmap(FerricMoldRecipe::new, recipe -> recipe);
        private final StreamCodec<RegistryFriendlyByteBuf, ShapelessRecipe> network =
                super.streamCodec().map(FerricMoldRecipe::new, recipe -> recipe);
        @Override public MapCodec<ShapelessRecipe> codec() { return data; }
        @Override public StreamCodec<RegistryFriendlyByteBuf, ShapelessRecipe> streamCodec() { return network; }
    }
}
