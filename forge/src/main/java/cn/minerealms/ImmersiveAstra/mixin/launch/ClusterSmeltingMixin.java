package cn.minerealms.ImmersiveAstra.mixin.launch;

import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Forge TC4R resolves its metal tags after GT has already indexed furnace proxies. */
@Mixin(value = GTRecipeType.class, remap = false)
abstract class ClusterSmeltingMixin {
    @ModifyVariable(method = "toGTrecipe", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Recipe<?> ia$clusterProxy(Recipe<?> recipe, ResourceLocation id, Recipe<?> original) {
        if ((Object) this != GTRecipeTypes.FURNACE_RECIPES || !"thaumcraft".equals(id.getNamespace())
                || !(recipe instanceof SmeltingRecipe smelt)
                || !recipe.getClass().getName().equals("dev.tc4port.thaumcraft.recipe.CommonMetalSmeltingRecipe"))
            return recipe;
        String metal = switch (id.getPath()) {
            case "compat/native_copper_cluster_smelting" -> "copper";
            case "compat/native_tin_cluster_smelting" -> "tin";
            case "compat/native_lead_cluster_smelting" -> "lead";
            case "compat/native_silver_cluster_smelting" -> "silver";
            default -> null;
        };
        if (metal == null || !recipe.getResultItem(net.minecraft.core.RegistryAccess.fromRegistryOfRegistries(
                BuiltInRegistries.REGISTRY)).isEmpty()) return recipe;
        // Only adapt the stock tagged definitions. Never change the original recipe, its
        // serializer, explicit outputs, data pack overrides or the global tag registry.
        try {
            var field = recipe.getClass().getDeclaredField("output");
            if (!field.trySetAccessible()) return recipe;
            var output = field.get(recipe);
            if (output == null || !output.getClass().getName().equals(
                    "dev.tc4port.thaumcraft.recipe.CommonMetalRecipeOutput$Tagged")
                    || !(output.getClass().getMethod("tag").invoke(output) instanceof TagKey<?> tag)
                    || !tag.location().toString().equals("forge:ingots/" + metal)
                    || !Integer.valueOf(2).equals(output.getClass().getMethod("count").invoke(output)))
                return recipe;
        } catch (ReflectiveOperationException | SecurityException unsupported) {
            return recipe;
        }
        var ingot = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(
                ("copper".equals(metal) ? "minecraft:" : "gtceu:") + metal + "_ingot"));
        if (ingot.isEmpty()) return recipe;
        return new SmeltingRecipe(id, smelt.getGroup(), smelt.category(), smelt.getIngredients().get(0),
                new ItemStack(ingot.get(), 2), smelt.getExperience(), smelt.getCookingTime());
    }
}
