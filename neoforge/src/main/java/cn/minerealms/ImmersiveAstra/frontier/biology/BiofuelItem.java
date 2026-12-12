package cn.minerealms.ImmersiveAstra.frontier.biology;

import javax.annotation.Nullable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;

final class BiofuelItem extends Item {
    BiofuelItem() { super(new Properties()); }

    @Override public int getBurnTime(ItemStack stack, @Nullable RecipeType<?> type) {
        return 6400;
    }
}
