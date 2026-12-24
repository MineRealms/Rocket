package qa;

import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeInput;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.wrapper.RecipeWrapper;

@GameTestHolder("iafood")
@PrefixGameTestTemplate(false)
public final class DelightFoodTests {
    @GameTest(template = "habitat")
    public static void cookingRecipesMatchRealIngredientsAndContainers(GameTestHelper test) {
        if (!installed(test)) return;
        cooking(test, "martian_stew", List.of("immersiveastra:martian_baked_tuber",
                "immersiveastra:martian_lantern_fruit", "minecraft:carrot"), 1, true);
        cooking(test, "martian_pita", List.of("minecraft:bread", "immersiveastra:martian_baked_tuber",
                "immersiveastra:martian_lantern_fruit", "immersiveastra:proxima_frost_cap"), 2, false);
        cooking(test, "dusk_fruit_leather", List.of("immersiveastra:proxima_dusk_berry",
                "immersiveastra:martian_lantern_fruit", "minecraft:sugar"), 2, false);
        test.succeed();
    }

    @GameTest(template = "habitat")
    public static void cuttingRecipeRequiresKnifeAndProducesSlices(GameTestHelper test) throws ReflectiveOperationException {
        if (!installed(test)) return;
        var recipe = recipe(test, "tuber_slices");
        var constructor = Class.forName("vectorwing.farmersdelight.common.crafting.CuttingBoardRecipeInput")
                .getConstructor(ItemStack.class, ItemStack.class);
        var tuber = stack("immersiveastra:martian_salt_tuber");
        var knife = stack("farmersdelight:iron_knife");
        var input = (RecipeInput) constructor.newInstance(tuber, knife);
        test.assertTrue(recipe.matches(input, test.getLevel()), "Cutting recipe rejected tuber and knife");
        var output = recipe.assemble(input, test.getLevel().registryAccess());
        test.assertTrue(output.is(stack("immersiveastra:martian_tuber_slices").getItem()) && output.getCount() == 2,
                "Cutting recipe returned the wrong slices");
        var wrongTool = (RecipeInput) constructor.newInstance(tuber, Items.STICK.getDefaultInstance());
        test.assertTrue(!recipe.matches(wrongTool, test.getLevel()), "Cutting recipe accepted a stick as a knife");
        test.succeed();
    }

    private static void cooking(GameTestHelper test, String path, List<String> ingredients, int count, boolean bowl) {
        var recipe = recipe(test, path);
        var inventory = new ItemStackHandler(6);
        for (int i = 0; i < ingredients.size(); i++) inventory.setStackInSlot(i, stack(ingredients.get(i)));
        var input = new RecipeWrapper(inventory);
        test.assertTrue(recipe.matches(input, test.getLevel()), "Cooking recipe rejected ingredients: " + path);
        var result = recipe.assemble(input, test.getLevel().registryAccess());
        test.assertTrue(result.is(stack("immersiveastra:" + path).getItem()) && result.getCount() == count,
                "Cooking recipe produced the wrong meal: " + path);
        try {
            var container = (ItemStack) recipe.getClass().getMethod("getOutputContainer").invoke(recipe);
            test.assertTrue(bowl ? container.is(Items.BOWL) : container.isEmpty(), "Wrong serving container: " + path);
            test.assertTrue((int) recipe.getClass().getMethod("getCookTime").invoke(recipe) == 200,
                    "Wrong cooking duration: " + path);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
        inventory.setStackInSlot(0, Items.COBBLESTONE.getDefaultInstance());
        test.assertTrue(!recipe.matches(input, test.getLevel()), "Cooking recipe accepted missing food: " + path);
    }

    @SuppressWarnings("unchecked")
    private static Recipe<RecipeInput> recipe(GameTestHelper test, String path) {
        var id = ResourceLocation.parse("immersiveastra:compat/farmersdelight/" + path);
        var holder = test.getLevel().getRecipeManager().byKey(id);
        test.assertTrue(holder.isPresent(), "Missing Farmer's Delight recipe: " + id);
        return (Recipe<RecipeInput>) holder.orElseThrow().value();
    }

    private static boolean installed(GameTestHelper test) {
        if (ModList.get().isLoaded("farmersdelight")) return true;
        test.assertTrue(!Boolean.getBoolean("astra.agriculture.fd"), "Farmer's Delight QA profile is missing");
        for (String path : List.of("martian_stew", "martian_pita", "dusk_fruit_leather", "tuber_slices"))
            test.assertTrue(test.getLevel().getRecipeManager().byKey(ResourceLocation.parse(
                    "immersiveastra:compat/farmersdelight/" + path)).isEmpty(), "Optional recipe remained without Farmer's Delight");
        test.succeed();
        return false;
    }

    private static ItemStack stack(String id) {
        var key = ResourceLocation.parse(id);
        if (!BuiltInRegistries.ITEM.containsKey(key)) throw new IllegalStateException("Missing fixture item " + id);
        return BuiltInRegistries.ITEM.get(key).getDefaultInstance();
    }

    private DelightFoodTests() {}
}
