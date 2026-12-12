package cn.minerealms.ImmersiveAstra.environment;

import cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes;
import cn.minerealms.ImmersiveAstra.ExampleMod;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Consumer;

/** GT tiers determine access. Fluid and power connections use Forge capabilities. */
public final class HabitatGtRecipes {
    private HabitatGtRecipes() {}

    public static void register(Consumer<FinishedRecipe> out) {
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
        AstraIndustryRecipes.luvLine(id("oasis"), HabitatBlocks.GREENHOUSE.get().asItem().getDefaultInstance(), 640)
                .inputItems(HabitatBlocks.GREENHOUSE.get().asItem()).inputItems(CustomTags.LuV_CIRCUITS, 4)
                .inputItems(GTItems.FIELD_GENERATOR_LuV.asStack(2)).inputItems(GTItems.SENSOR_LuV.asStack())
                .outputItems(HabitatBlocks.OASIS.get().asItem()).save(out);
        assembler.recipeBuilder(id("district"))
                .inputItems(HabitatBlocks.OASIS.get().asItem()).inputItems(CustomTags.ZPM_CIRCUITS, 4)
                .inputItems(GTItems.FIELD_GENERATOR_ZPM.asStack(2)).inputItems(GTItems.ELECTRIC_PUMP_ZPM.asStack())
                .outputItems(HabitatBlocks.DISTRICT.get().asItem()).EUt(GTValues.VA[GTValues.ZPM]).duration(900).save(out);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "habitat/" + path);
    }
}
