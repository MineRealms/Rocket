package cn.minerealms.ImmersiveAstra.propulsion;

import cn.minerealms.ImmersiveAstra.IA;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import java.util.Arrays;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import static com.gregtechceu.gtceu.api.GTValues.*;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class OrbitalDriveManufacturingTests {
    private record Product(String id, int tier, int count) {}

    @GameTest(template = "drift_empty")
    public static void orbitalDriveRecipesHaveIngredientsAndSizedOutputs(GameTestHelper test) {
        if (!net.minecraftforge.fml.ModList.get().isLoaded("gtceu")) { test.succeed(); return; }
        DriveRecipes.check(test);
    }

    private static final class DriveRecipes {
        static void check(GameTestHelper test) {
            var assembler = GTRecipeTypes.ASSEMBLER_RECIPES;
            var line = GTRecipeTypes.ASSEMBLY_LINE_RECIPES;
            for (var product : List.of(new Product("orbital_drive_bay", IV, 1),
                    new Product("fission_engine_mk1", IV, 1), new Product("fission_engine_mk2", LuV, 1),
                    new Product("fusion_engine_mk1", ZPM, 1), new Product("fusion_engine_mk2", UV, 1),
                    new Product("warp_engine", UHV, 1), new Product("drive_nozzle_liner", IV, 2),
                    new Product("cryogenic_flow_manifold", LuV, 2), new Product("magnetic_confinement_coil", ZPM, 2),
                    new Product("expandable_radiator", ZPM, 4), new Product("warp_field_ring", UHV, 1),
                    new Product("rcs_chemical", EV, 2), new Product("rcs_electric", IV, 2),
                    new Product("drive_cartridge_shell", EV, 4), new Product("fission_cartridge", IV, 4),
                    new Product("fusion_cartridge", ZPM, 4), new Product("warp_cell", UV, 4),
                    new Product("hull_patch", HV, 4), new Product("repair_drone", IV, 1))) {
                var gt = recipe(test, product.id(), product.tier() >= LuV ? line : assembler);
                test.assertTrue(gt.getInputEUt().voltage() == VA[product.tier()],
                        "Wrong voltage for " + product.id());
                var item = ForgeRegistries.ITEMS.getValue(ResourceLocation.fromNamespaceAndPath(IA.MODID, product.id()));
                test.assertTrue(gt.getOutputContents(ItemRecipeCapability.CAP).stream()
                                .anyMatch(content -> content.content instanceof Ingredient ingredient
                                        && Arrays.stream(ingredient.getItems())
                                        .anyMatch(stack -> stack.is(item) && stack.getCount() == product.count())),
                        "Wrong output for " + product.id());
            }

            var spent = OrbitalDriveParts.SPENT_CARTRIDGE.get();
            for (var gt : List.of(recipe(test, "recondition_spent_cartridge", assembler),
                    recipe(test, "scrap_spent_cartridge", GTRecipeTypes.MACERATOR_RECIPES))) {
                test.assertTrue(gt.getInputContents(ItemRecipeCapability.CAP).stream()
                                .anyMatch(content -> content.content instanceof Ingredient ingredient
                                        && ingredient.test(spent.getDefaultInstance())),
                        "Spent cartridge is not accepted by " + gt.getId());
            }
            test.assertTrue(OrbitalDriveParts.RCS_CHEMICAL_ITEM.get() instanceof BlockItem chemical
                            && chemical.getBlock() == OrbitalDriveParts.RCS_CHEMICAL.get()
                            && OrbitalDriveParts.RCS_ELECTRIC_ITEM.get() instanceof BlockItem electric
                            && electric.getBlock() == OrbitalDriveParts.RCS_ELECTRIC.get(),
                    "RCS items must place the station thrusters");
            test.succeed();
        }

        private static GTRecipe recipe(GameTestHelper test, String path, GTRecipeType type) {
            var gt = test.getLevel().getRecipeManager().getRecipes().stream()
                    .filter(raw -> raw instanceof GTRecipe && raw.getType() == type
                            && raw.getId().getNamespace().equals(IA.MODID)
                            && raw.getId().getPath().endsWith("orbital_drive/" + path))
                    .map(GTRecipe.class::cast).findFirst()
                    .orElseThrow(() -> new IllegalStateException("Missing orbital drive recipe " + path));
            var inputs = gt.getInputContents(ItemRecipeCapability.CAP);
            test.assertTrue(!inputs.isEmpty() && inputs.stream().allMatch(content ->
                            content.content instanceof Ingredient ingredient && ingredient.getItems().length > 0),
                    "Missing item ingredient for " + path);
            return gt;
        }
    }
}
