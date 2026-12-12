package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.equipment.EvaSuitItem;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.Level;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class EvaRefillRecipe extends CustomRecipe {
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, LunarContent.MODID);
    private static final RegistryObject<SimpleCraftingRecipeSerializer<EvaRefillRecipe>> SERIALIZER =
            SERIALIZERS.register("eva_refill", () -> new SimpleCraftingRecipeSerializer<>(EvaRefillRecipe::new));

    public EvaRefillRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    public static void register(IEventBus bus) {
        SERIALIZERS.register(bus);
    }

    private ItemStack refillableSuit(CraftingContainer grid) {
        ItemStack suit = ItemStack.EMPTY;
        boolean cartridge = false;
        for (int slot = 0; slot < grid.getContainerSize(); slot++) {
            ItemStack stack = grid.getItem(slot);
            if (stack.isEmpty()) continue;
            if (stack.getItem() instanceof EvaSuitItem && suit.isEmpty()
                    && LunarEVA.remainingSeconds(stack) < LunarEVA.CAPACITY_SECONDS) {
                suit = stack;
            } else if (stack.is(LunarContent.SUPPLY_CARTRIDGE.get()) && !cartridge) {
                cartridge = true;
            } else {
                return ItemStack.EMPTY;
            }
        }
        return cartridge ? suit : ItemStack.EMPTY;
    }

    @Override public boolean matches(CraftingContainer grid, Level level) {
        return !refillableSuit(grid).isEmpty();
    }

    @Override public ItemStack assemble(CraftingContainer grid, RegistryAccess access) {
        ItemStack suit = refillableSuit(grid);
        if (suit.isEmpty()) return ItemStack.EMPTY;
        ItemStack result = suit.copyWithCount(1);
        result.getOrCreateTag().putInt("UsedSeconds", 0);
        return result;
    }

    @Override public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override public RecipeSerializer<?> getSerializer() {
        return SERIALIZER.get();
    }
}
