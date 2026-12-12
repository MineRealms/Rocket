package cn.minerealms.ImmersiveAstra.lunar;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import java.util.function.Supplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import net.minecraft.world.level.Level;

public final class EvaThermalRefitRecipe implements SmithingRecipe {
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, LunarSystems.MODID);
    private static final Supplier<Serializer> SERIALIZER = SERIALIZERS.register("eva_thermal_refit", Serializer::new);
    private final SmithingTransformRecipe inputs;

    private EvaThermalRefitRecipe(SmithingTransformRecipe inputs) {
        this.inputs = inputs;
    }

    static void register(IEventBus bus) {
        SERIALIZERS.register(bus);
    }

    @Override public boolean matches(SmithingRecipeInput grid, Level level) {
        return inputs.matches(grid, level);
    }

    @Override public ItemStack assemble(SmithingRecipeInput grid, HolderLookup.Provider access) {
        // Vanilla smithing carries the component patch, including oxygen use, charge and custom name.
        return inputs.assemble(grid, access);
    }

    @Override public ItemStack getResultItem(HolderLookup.Provider access) {
        return inputs.getResultItem(access);
    }

    @Override public boolean isTemplateIngredient(ItemStack item) {
        return inputs.isTemplateIngredient(item);
    }

    @Override public boolean isBaseIngredient(ItemStack item) {
        return inputs.isBaseIngredient(item);
    }

    @Override public boolean isAdditionIngredient(ItemStack item) {
        return inputs.isAdditionIngredient(item);
    }

    @Override public boolean isIncomplete() {
        return inputs.isIncomplete();
    }

    @Override public RecipeSerializer<?> getSerializer() {
        return SERIALIZER.get();
    }

    private static final class Serializer implements RecipeSerializer<EvaThermalRefitRecipe> {
        @Override public MapCodec<EvaThermalRefitRecipe> codec() {
            return RecipeSerializer.SMITHING_TRANSFORM.codec().xmap(EvaThermalRefitRecipe::new, recipe -> recipe.inputs);
        }

        @Override public StreamCodec<RegistryFriendlyByteBuf, EvaThermalRefitRecipe> streamCodec() {
            return RecipeSerializer.SMITHING_TRANSFORM.streamCodec().map(EvaThermalRefitRecipe::new, recipe -> recipe.inputs);
        }
    }
}
