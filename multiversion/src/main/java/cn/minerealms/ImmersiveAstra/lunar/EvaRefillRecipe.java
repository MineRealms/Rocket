package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.equipment.EvaSuitItem;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public final class EvaRefillRecipe extends CustomRecipe {
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, LunarSystems.MODID);
    private static final Supplier<SimpleCraftingRecipeSerializer<EvaRefillRecipe>> SERIALIZER =
            SERIALIZERS.register("eva_refill", () -> new SimpleCraftingRecipeSerializer<>(EvaRefillRecipe::new));

    public EvaRefillRecipe(CraftingBookCategory category) {
        super(category);
    }

    public static void register(IEventBus bus) {
        SERIALIZERS.register(bus);
    }

    private ItemStack refillableSuit(CraftingInput grid) {
        ItemStack suit = ItemStack.EMPTY;
        boolean cartridge = false;
        for (int slot = 0; slot < grid.size(); slot++) {
            ItemStack stack = grid.getItem(slot);
            if (stack.isEmpty()) continue;
            if (stack.getItem() instanceof EvaSuitItem && suit.isEmpty()
                    && LunarEVA.remainingSeconds(stack) < LunarEVA.CAPACITY_SECONDS) {
                suit = stack;
            } else if (stack.is(LunarSystems.SUPPLY_CARTRIDGE.get()) && !cartridge) {
                cartridge = true;
            } else {
                return ItemStack.EMPTY;
            }
        }
        return cartridge ? suit : ItemStack.EMPTY;
    }

    @Override public boolean matches(CraftingInput grid, Level level) {
        return !refillableSuit(grid).isEmpty();
    }

    @Override public ItemStack assemble(CraftingInput grid, HolderLookup.Provider access) {
        ItemStack suit = refillableSuit(grid);
        if (suit.isEmpty()) return ItemStack.EMPTY;
        ItemStack result = suit.copyWithCount(1);
        CustomData.update(DataComponents.CUSTOM_DATA, result, tag -> tag.remove("UsedSeconds"));
        return result;
    }

    @Override public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override public RecipeSerializer<?> getSerializer() {
        return SERIALIZER.get();
    }
}
