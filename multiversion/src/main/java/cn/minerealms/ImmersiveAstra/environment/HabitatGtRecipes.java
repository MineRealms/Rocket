package cn.minerealms.ImmersiveAstra.environment;

import cn.minerealms.ImmersiveAstra.Astra;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.data.block.GTBlocks;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import com.gregtechceu.gtceu.data.tag.CustomTags;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Consumer;

/** GT tiers determine access. Fluid and power connections use Forge capabilities. */
public final class HabitatGtRecipes {
    private HabitatGtRecipes() {}

    public static void register(RecipeOutput out) {
        var assembler = GTRecipeTypes.ASSEMBLER_RECIPES;
        assembler.recipeBuilder(id("regulator"))
                .inputItems(GTMachines.HULL[GTValues.HV].asStack()).inputItems(CustomTags.HV_CIRCUITS, 2)
                .inputItems(GTItems.ELECTRIC_PUMP_HV.asStack()).inputItems(GTItems.SENSOR_HV.asStack())
                .inputItems(GTBlocks.CASING_STAINLESS_CLEAN.asStack(4))
                .outputItems(HabitatBlocks.SHELTER.get().asItem()).EUt(GTValues.VA[GTValues.HV]).duration(320).save(out);
        assembler.recipeBuilder(id("greenhouse"))
                .inputItems(HabitatBlocks.SHELTER.get().asItem()).inputItems(CustomTags.EV_CIRCUITS, 2)
                .inputItems(GTItems.ELECTRIC_PUMP_EV.asStack()).inputItems(GTItems.SENSOR_EV.asStack())
                .inputItems(net.minecraft.world.item.Items.GLASS_PANE, 16)
                .outputItems(HabitatBlocks.GREENHOUSE.get().asItem()).EUt(GTValues.VA[GTValues.EV]).duration(440).save(out);
        assembler.recipeBuilder(id("pylon"))
                .inputItems(GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.asStack(2)).inputItems(CustomTags.IV_CIRCUITS, 1)
                .inputItems(GTItems.EMITTER_IV.asStack())
                .outputItems(HabitatBlocks.PYLON.get().asItem(), 2).EUt(GTValues.VA[GTValues.IV]).duration(360).save(out);
        GTRecipeTypes.ASSEMBLY_LINE_RECIPES.recipeBuilder(id("oasis"))
                .scannerResearch(HabitatBlocks.GREENHOUSE.get().asItem().getDefaultInstance())
                .inputFluids(com.gregtechceu.gtceu.data.material.GTMaterials.SolderingAlloy.getFluid(576))
                .inputItems(HabitatBlocks.GREENHOUSE.get().asItem()).inputItems(CustomTags.LuV_CIRCUITS, 4)
                .inputItems(GTItems.FIELD_GENERATOR_LuV.asStack(2)).inputItems(GTItems.SENSOR_LuV.asStack())
                .outputItems(HabitatBlocks.OASIS.get().asItem()).EUt(GTValues.VA[GTValues.LuV]).duration(640).save(out);
        GTRecipeTypes.ASSEMBLY_LINE_RECIPES.recipeBuilder(id("district"))
                .inputItems(HabitatBlocks.OASIS.get().asItem()).inputItems(CustomTags.ZPM_CIRCUITS, 4)
                .inputItems(GTItems.FIELD_GENERATOR_ZPM.asStack(2)).inputItems(GTItems.ELECTRIC_PUMP_ZPM.asStack())
                .outputItems(HabitatBlocks.DISTRICT.get().asItem()).EUt(GTValues.VA[GTValues.ZPM]).duration(900).save(out);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "habitat/" + path);
    }
}
