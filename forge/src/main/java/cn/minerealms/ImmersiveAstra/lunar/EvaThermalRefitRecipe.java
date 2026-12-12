package cn.minerealms.ImmersiveAstra.lunar;

import com.google.gson.JsonObject;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import net.minecraft.world.level.Level;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class EvaThermalRefitRecipe implements SmithingRecipe {
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, LunarContent.MODID);
    private static final RegistryObject<Serializer> SERIALIZER = SERIALIZERS.register("eva_thermal_refit", Serializer::new);
    private final SmithingTransformRecipe inputs;

    private EvaThermalRefitRecipe(SmithingTransformRecipe inputs) {
        this.inputs = inputs;
    }

    static void register(IEventBus bus) {
        SERIALIZERS.register(bus);
    }

    @Override public boolean matches(Container grid, Level level) {
        return inputs.matches(grid, level);
    }

    @Override public ItemStack assemble(Container grid, RegistryAccess access) {
        ItemStack result = getResultItem(access).copy();
        var tag = grid.getItem(1).getTag();
        if (tag != null) result.setTag(tag.copy());
        return result;
    }

    @Override public ItemStack getResultItem(RegistryAccess access) {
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

    @Override public ResourceLocation getId() {
        return inputs.getId();
    }

    @Override public RecipeSerializer<?> getSerializer() {
        return SERIALIZER.get();
    }

    private static final class Serializer implements RecipeSerializer<EvaThermalRefitRecipe> {
        @Override public EvaThermalRefitRecipe fromJson(ResourceLocation id, JsonObject json) {
            return new EvaThermalRefitRecipe(RecipeSerializer.SMITHING_TRANSFORM.fromJson(id, json));
        }

        @Override public EvaThermalRefitRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buffer) {
            return new EvaThermalRefitRecipe(RecipeSerializer.SMITHING_TRANSFORM.fromNetwork(id, buffer));
        }

        @Override public void toNetwork(FriendlyByteBuf buffer, EvaThermalRefitRecipe recipe) {
            RecipeSerializer.SMITHING_TRANSFORM.toNetwork(buffer, recipe.inputs);
        }
    }
}
