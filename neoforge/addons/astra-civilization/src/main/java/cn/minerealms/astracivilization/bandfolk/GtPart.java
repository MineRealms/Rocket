package cn.minerealms.astracivilization.bandfolk;

import java.util.Arrays;
import javax.annotation.Nullable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.FluidIngredient;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;

/** GregTech for 1.21 keeps recipe contents as vanilla ingredients wrapped with an amount. On 1.20 the amount is part of
 * the ingredient. These views give the shared planning code the older shape. */
final class GtPart {
    private GtPart() {}

    record Item(Ingredient ingredient, int amount) {
        int getAmount() { return amount; }
        boolean test(ItemStack stack) { return ingredient.test(stack); }

        ItemStack[] getItems() {
            var items = ingredient.getItems().clone();
            for (int i = 0; i < items.length; i++) items[i] = items[i].copyWithCount(amount);
            return items;
        }
    }

    record Fluid(FluidIngredient ingredient, int amount) {
        int getAmount() { return amount; }
        boolean test(FluidStack stack) { return ingredient.test(stack); }

        /** A 1.21 fluid tag also lists the flowing form. Only the source form can be stored or piped. */
        FluidStack[] getStacks() {
            return Arrays.stream(ingredient.getStacks())
                    .filter(fluid -> fluid.getFluid().isSource(fluid.getFluid().defaultFluidState()))
                    .map(fluid -> fluid.copyWithAmount(amount)).toArray(FluidStack[]::new);
        }
    }

    @Nullable static Item item(Object content) {
        return content instanceof SizedIngredient sized ? new Item(sized.ingredient(), sized.count())
                : content instanceof Ingredient plain ? new Item(plain, 1) : null;
    }

    @Nullable static Fluid fluid(Object content) {
        return content instanceof SizedFluidIngredient sized ? new Fluid(sized.ingredient(), sized.amount()) : null;
    }
}
