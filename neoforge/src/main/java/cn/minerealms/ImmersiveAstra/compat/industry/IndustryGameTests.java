package cn.minerealms.ImmersiveAstra.compat.industry;

import cn.minerealms.ImmersiveAstra.mining.MiningRig;
import cn.minerealms.ImmersiveAstra.mining.SpaceMining;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.kind.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import com.gregtechceu.gtceu.common.recipe.condition.ResearchCondition;
import com.gregtechceu.gtceu.config.ConfigHolder;
import com.gregtechceu.gtceu.utils.GTStringUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import net.neoforged.fml.ModList;

import java.util.Arrays;
import java.util.List;

@GameTestHolder("immersiveastra")
@PrefixGameTestTemplate(false)
public final class IndustryGameTests {
    private IndustryGameTests() {}

    @GameTest(template = "venus_underground_base", batch = "industry_recipes")
    public static void registeredIndustryRoutes(GameTestHelper test) {
        checkLunarVariants(test);
        var manager = test.getLevel().getRecipeManager();
        var line = "assembly_line/space_mining/";
        recipe(test, line + "space_miner_luv");
        recipe(test, line + "space_miner_uv");
        recipe(test, "assembly_line/planetary/uv/krypton_drive");
        recipe(test, "assembly_line/planetary/uv/krypton_cell");
        recipe(test, "forming_press/industry/ev/pressure_laminate");
        recipe(test, "assembly_line/industry/luv/cryogenic_manifold");
        recipe(test, "assembly_line/planetary/luv/heat_exchanger");
        if (cn.minerealms.ImmersiveAstra.elevator.ElevatorTerminals.heavyRecipesEnabled())
            recipe(test, "assembly_line/heavy_elevator/rail_laminate");
        recipe(test, "assembly_line/planetary/luv/thermal_panels");
        recipe(test, "assembly_line/planetary/zpm/load_rings");
        var rig = recipe(test, line + "space_miner_zpm");
        var plate = com.gregtechceu.gtceu.api.material.ChemicalHelper.get(
                com.gregtechceu.gtceu.api.tag.TagPrefix.plate, GTMaterials.HastelloyC276);
        var plateId = BuiltInRegistries.ITEM.getKey(plate.getItem()).toString();
        checkRig(test, rig, plateId, 32);
        var alloy = AstraIndustryRecipes.optionalPlate(ResourceLocation.parse("gtca:hastealloy_276"));
        var shield = AstraIndustryRecipes.optionalItem("gtnn", ResourceLocation.parse("gtnn:radiation_proof_machine_casing"));
        for (var variant : List.of("gtca_zpm_drill_head", "gtnn_zpm_radiation_shield")) {
            boolean ca = variant.startsWith("gtca");
            var material = ca ? alloy : shield;
            var key = SpaceMining.id(line + variant);
            test.assertTrue(manager.byKey(key).isPresent() == (material != null), "Unexpected variant " + key);
            if (material != null) {
                var alternate = recipe(test, line + variant);
                checkRig(test, alternate, BuiltInRegistries.ITEM.getKey(material).toString(), ca ? 32 : 8);
                if (!ca) checkItem(test, alternate, true, plateId, 16);
            }
        }
        test.assertTrue(manager.byKey(SpaceMining.id("assembler/space_mining/space_miner_zpm")).isEmpty(),
                "ZPM assembler bypass");

        var dust = recipe(test, "assembler/planetary/mars/filter_cartridge");
        checkItem(test, dust, true, "immersiveastra:storm_dust", 4);
        checkItem(test, dust, false, "immersiveastra:dust_filter", 8);
        var prism = recipe(test, "assembly_line/planetary/mercury/prism_sort");
        checkItem(test, prism, true, "immersiveastra:mercury_prism_grit", 4);
        var weave = recipe(test, "assembly_line/planetary/proxima_centauri_b/pollinated_weave");
        checkItem(test, weave, true, "immersiveastra:proxima_dusk_berry", 2);
        checkItem(test, weave, true, "immersiveastra:proxima_frost_cap", 2);
        checkItem(test, weave, false, "immersiveastra:geo_proxima_centauri_b_09", 4);
        var membrane = recipe(test, "assembler/planetary/barnarda_c/selective_filter");
        checkItem(test, membrane, true, "immersiveastra:geo_barnarda_c_09", 1);
        checkItem(test, membrane, false, "immersiveastra:dust_filter", 16);

        var wash = recipe(test, "centrifuge/planetary/saturn_rings/ice_wash");
        checkItem(test, wash, true, "immersiveastra:geo_saturn_rings_09", 1);
        checkItem(test, wash, false, "immersiveastra:coolant_pack", 4);
        checkItem(test, wash, false, "immersiveastra:geo_saturn_rings_08", 1);
        var recovery = recipe(test, "centrifuge/planetary/enceladus/coolant_recovery");
        checkItem(test, recovery, true, "immersiveastra:geo_saturn_rings_08", 1);
        checkItem(test, recovery, true, "immersiveastra:geo_enceladus_09", 1);
        checkItem(test, recovery, false, "immersiveastra:geo_enceladus_08", 1);
        checkItem(test, recovery, false, "immersiveastra:geo_ceres_09", 1);
        var input = RecipeHelper.getInputContents(recovery, FluidRecipeCapability.CAP);
        var output = RecipeHelper.getOutputContents(recovery, FluidRecipeCapability.CAP);
        test.assertTrue(input.size() == 1 && input.get(0).amount() == 1000 && input.get(0).test(GTMaterials.Krypton.getFluid(1000))
                && output.size() == 1 && output.get(0).amount() == 900 && output.get(0).test(GTMaterials.Krypton.getFluid(900)),
                "Krypton recovery must consume 1000 mB and return 900 mB");
        test.succeed();
    }

    private static void checkLunarVariants(GameTestHelper test) {
        var recipes = test.getLevel().getRecipeManager();
        boolean plate = LunarIndustrialRecipes.item(LunarIndustrialRecipes.GTCA_DURAL_PLATE) != null;
        boolean frame = LunarIndustrialRecipes.item(LunarIndustrialRecipes.GTCA_DURAL_FRAME) != null;
        boolean plasticizer = LunarIndustrialRecipes.fluid(LunarIndustrialRecipes.GTCA_DINP) != null;
        boolean ceramic = ModList.get().isLoaded("gtnn")
                && LunarIndustrialRecipes.item(LunarIndustrialRecipes.GTNN_KAOLINITE_DUST) != null
                && LunarIndustrialRecipes.item(LunarIndustrialRecipes.GTNN_WOLLASTONITE_DUST) != null;
        var routes = java.util.Map.of(
                "lunar/compat/gtca/c20_stage2_dural", plate,
                "lunar/compat/gtca/lunar_transfer_stage_dural", plate,
                "lunar_industrial/gtca/docking_collar_dural", plate,
                "lunar_industrial/gtca/lunar_lander_dural", frame,
                "lunar_industrial/gtca/s0_station_frame_dural", plate && frame,
                "lunar_industrial/gtca/hv_seal_plasticized", plasticizer,
                "lunar_industrial/gtca/hv_eva_kit_plasticized", plasticizer,
                "lunar_industrial/gtnn/hv_thermal_shield_ceramic", ceramic,
                "lunar_industrial/gtca_gtnn/hv_thermal_shield_dural_ceramic", ceramic && plate);
        routes.forEach((path, expected) -> test.assertTrue(
                recipes.byKey(SpaceMining.id("assembler/" + path)).isPresent() == expected,
                "Unexpected lunar variant " + path));
    }

    private static void checkRig(GameTestHelper test, GTRecipe rig, String material, int count) {
        checkItem(test, rig, true, material, count);
        checkItem(test, rig, true, "immersiveastra:space_miner_luv", 1);
        checkItem(test, rig, false, "immersiveastra:space_miner_zpm", 1);
        var fluids = RecipeHelper.getInputContents(rig, FluidRecipeCapability.CAP);
        test.assertTrue(fluids.size() == 2
                && fluids.stream().anyMatch(f -> f.amount() == 1152 && f.test(GTMaterials.SolderingAlloy.getFluid(1152)))
                && fluids.stream().anyMatch(f -> f.amount() == 2000 && f.test(GTMaterials.Lubricant.getFluid(2000))),
                "ZPM rig fluid bill " + rig.id);
        if (ConfigHolder.INSTANCE.machines.enableResearch) {
            var sample = SpaceMining.machine(MiningRig.LUV).asStack();
            var research = GTStringUtils.itemStackToString(sample);
            test.assertTrue(rig.conditions.stream().anyMatch(c -> c instanceof ResearchCondition condition
                    && condition.data.iterator().next().researchId().equals(research)), "Missing LuV research " + rig.id);
        }
    }

    private static GTRecipe recipe(GameTestHelper test, String path) {
        var entry = test.getLevel().getRecipeManager().byKey(SpaceMining.id(path))
                .orElseThrow(() -> new IllegalStateException("Missing " + path));
        return (GTRecipe) entry.value();
    }

    private static void checkItem(GameTestHelper test, GTRecipe recipe, boolean input, String id, int count) {
        Item item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElseThrow();
        var items = input ? RecipeHelper.getInputContents(recipe, ItemRecipeCapability.CAP)
                : RecipeHelper.getOutputContents(recipe, ItemRecipeCapability.CAP);
        test.assertTrue(items.stream().anyMatch(ingredient -> ingredient.count() == count
                && Arrays.stream(ingredient.ingredient().getItems()).anyMatch(stack -> stack.is(item))), "Wrong " + id + " in " + recipe.id);
    }
}
