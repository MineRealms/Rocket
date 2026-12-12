package cn.minerealms.ImmersiveAstra.space;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.hv.HvContent;
import cn.minerealms.ImmersiveAstra.station.StationBlocks;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import java.util.function.Consumer;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

import static cn.minerealms.ImmersiveAstra.space.SpaceDevices.*;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;

public final class FieldRecipes {
    private FieldRecipes() {}

    public static void register(Consumer<FinishedRecipe> out) {
        assembler("control_matrix", GTValues.HV)
                .inputItems(GRAVITY_CHIP.get()).inputItems(CustomTags.HV_CIRCUITS, 2)
                .inputItems(GTItems.SENSOR_HV.get()).inputItems(plate, GTMaterials.Aluminium, 4)
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(144))
                .outputItems(CONTROL_MATRIX.get(), 2).save(out);

        assembler("gravity_hv", GTValues.HV)
                .inputItems(StationBlocks.CASING_ITEM.get()).inputItems(CONTROL_MATRIX.get())
                .inputItems(GTItems.FIELD_GENERATOR_HV.get()).inputItems(GTItems.EMITTER_HV.get(), 2)
                .inputItems(plate, GTMaterials.StainlessSteel, 4)
                .outputItems(GRAVITY_GENERATOR.get().asItem()).save(out);
        assembler("heater_hv", GTValues.HV)
                .inputItems(StationBlocks.CASING_ITEM.get()).inputItems(CustomTags.HV_CIRCUITS, 2)
                .inputItems(GTItems.VOLTAGE_COIL_HV.get(), 2).inputItems(HvContent.SEAL.get(), 2)
                .inputItems(plate, GTMaterials.StainlessSteel, 4)
                .outputItems(HEATER.get().asItem()).save(out);

        assembler("gravity_ev", GTValues.EV)
                .inputItems(GRAVITY_GENERATOR.get().asItem()).inputItems(GTItems.FIELD_GENERATOR_EV.get())
                .inputItems(CustomTags.EV_CIRCUITS, 2).inputItems(plate, GTMaterials.Titanium, 6)
                .inputItems(GTItems.EMITTER_EV.get(), 2).inputFluids(GTMaterials.SolderingAlloy.getFluid(288))
                .outputItems(GRAVITY_EV.get().asItem()).save(out);
        assembler("heater_ev", GTValues.EV)
                .inputItems(HEATER.get().asItem()).inputItems(GTItems.VOLTAGE_COIL_EV.get(), 2)
                .inputItems(CustomTags.EV_CIRCUITS, 2).inputItems(plate, GTMaterials.Titanium, 6)
                .inputItems(GTItems.ELECTRIC_PUMP_EV.get()).inputFluids(GTMaterials.SolderingAlloy.getFluid(288))
                .outputItems(HEATER_EV.get().asItem()).save(out);

        assembler("gravity_iv", GTValues.IV)
                .inputItems(GRAVITY_EV.get().asItem()).inputItems(GTItems.FIELD_GENERATOR_IV.get())
                .inputItems(CustomTags.IV_CIRCUITS, 2).inputItems(plate, GTMaterials.TungstenSteel, 8)
                .inputItems(GTItems.EMITTER_IV.get(), 2).inputFluids(GTMaterials.SolderingAlloy.getFluid(576))
                .outputItems(GRAVITY_IV.get().asItem()).save(out);
        assembler("heater_iv", GTValues.IV)
                .inputItems(HEATER_EV.get().asItem()).inputItems(GTItems.VOLTAGE_COIL_IV.get(), 2)
                .inputItems(CustomTags.IV_CIRCUITS, 2).inputItems(plate, GTMaterials.TungstenSteel, 8)
                .inputItems(GTItems.ELECTRIC_PUMP_IV.get()).inputFluids(GTMaterials.SolderingAlloy.getFluid(576))
                .outputItems(HEATER_IV.get().asItem()).save(out);

        line("phase_array", CONTROL_MATRIX.get())
                .inputItems(CONTROL_MATRIX.get(), 2).inputItems(GTItems.FIELD_GENERATOR_IV.get(), 2)
                .inputItems(CustomTags.LuV_CIRCUITS, 2).inputItems(GTItems.EMITTER_IV.get(), 4)
                .inputItems(plate, GTMaterials.RhodiumPlatedPalladium, 4)
                .inputFluids(GTMaterials.Helium.getFluid(2000))
                .outputItems(PHASE_ARRAY.get()).save(out);
        line("thermal_bus", GTItems.VOLTAGE_COIL_IV.get())
                .inputItems(GTItems.VOLTAGE_COIL_IV.get(), 4).inputItems(GTItems.ELECTRIC_PUMP_IV.get(), 2)
                .inputItems(CustomTags.LuV_CIRCUITS, 2).inputItems(GTItems.SENSOR_IV.get(), 2)
                .inputItems(plate, GTMaterials.RhodiumPlatedPalladium, 4)
                .inputFluids(GTMaterials.Helium.getFluid(2000))
                .outputItems(THERMAL_BUS.get()).save(out);
        line("gravity_luv", GRAVITY_IV.get().asItem())
                .inputItems(GRAVITY_IV.get().asItem()).inputItems(PHASE_ARRAY.get(), 2)
                .inputItems(GTItems.FIELD_GENERATOR_LuV.get()).inputItems(GTItems.SENSOR_LuV.get(), 2)
                .inputItems(CustomTags.LuV_CIRCUITS, 4).inputItems(plate, GTMaterials.RhodiumPlatedPalladium, 8)
                .inputFluids(GTMaterials.Lubricant.getFluid(1000))
                .outputItems(GRAVITY_LUV.get().asItem()).duration(1200).save(out);
        line("heater_luv", HEATER_IV.get().asItem())
                .inputItems(HEATER_IV.get().asItem()).inputItems(THERMAL_BUS.get(), 2)
                .inputItems(GTItems.ELECTRIC_PUMP_LuV.get()).inputItems(GTItems.SENSOR_LuV.get(), 2)
                .inputItems(CustomTags.LuV_CIRCUITS, 4).inputItems(plate, GTMaterials.RhodiumPlatedPalladium, 8)
                .inputFluids(GTMaterials.Lubricant.getFluid(1000))
                .outputItems(HEATER_LUV.get().asItem()).duration(1200).save(out);
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "station/fields/" + name);
    }

    private static GTRecipeBuilder assembler(String name, int tier) {
        return GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id(name))
                .EUt(GTValues.VA[tier]).duration(200 * (tier - GTValues.MV));
    }

    private static GTRecipeBuilder line(String name, ItemLike research) {
        return GTRecipeTypes.ASSEMBLY_LINE_RECIPES.recipeBuilder(id(name))
                .scannerResearch(new ItemStack(research))
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(1152))
                .EUt(GTValues.VA[GTValues.LuV]).duration(800);
    }
}
