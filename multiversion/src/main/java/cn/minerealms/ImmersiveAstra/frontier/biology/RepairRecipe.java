package cn.minerealms.ImmersiveAstra.frontier.biology;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

final class RepairRecipe extends CustomRecipe {
    static final int REPAIR_AMOUNT = 200;

    RepairRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override public boolean matches(CraftingInput grid, Level level) {
        return !repairedItem(grid).isEmpty();
    }

    @Override public ItemStack assemble(CraftingInput grid, HolderLookup.Provider access) {
        return repairedItem(grid);
    }

    @Override public NonNullList<ItemStack> getRemainingItems(CraftingInput grid) {
        // The repaired copy replaces its input, including reusable tools with crafting remainders.
        return NonNullList.withSize(grid.size(), ItemStack.EMPTY);
    }

    private static ItemStack repairedItem(CraftingInput grid) {
        ItemStack repaired = ItemStack.EMPTY;
        boolean compound = false;
        for (int slot = 0; slot < grid.size(); slot++) {
            var item = grid.getItem(slot);
            if (item.isEmpty()) continue;
            if (item.is(BioResources.COMPOUND.get()) && !compound) {
                compound = true;
                continue;
            }
            if (!repaired.isEmpty()) return ItemStack.EMPTY;
            // Some GT tools consume their old nested damage tag when reading it.
            var copy = item.copyWithCount(1);
            int damage = copy.getDamageValue();
            if (copy.getMaxDamage() <= 0 || damage <= 0) return ItemStack.EMPTY;
            copy.setDamageValue(Math.max(0, damage - REPAIR_AMOUNT));
            repaired = copy;
        }
        return compound ? repaired : ItemStack.EMPTY;
    }

    @Override public boolean canCraftInDimensions(int width, int height) { return width * height >= 2; }
    @Override public RecipeSerializer<?> getSerializer() { return BioResources.REPAIR.get(); }
}
