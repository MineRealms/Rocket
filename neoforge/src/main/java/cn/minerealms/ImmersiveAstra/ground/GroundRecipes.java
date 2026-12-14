package cn.minerealms.ImmersiveAstra.ground;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.tag.TagPrefix;
import com.gregtechceu.gtceu.common.recipe.builder.GTRecipeBuilder;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceLocation;

final class GroundRecipes {
    private GroundRecipes() {}

    static void register(RecipeOutput output) {
        assembler("hv/proto_launch_pad")
                .inputItems(TagPrefix.plate, GTMaterials.Steel, 8)
                .inputItems(GTMachines.HULL[GTValues.HV])
                .inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get(), 2)
                .outputItems(GroundSystems.LP0.get().asItem()).duration(900).save(output);
        assembler("hv/light_launch_pad")
                .inputItems(TagPrefix.plate, GTMaterials.Aluminium, 8)
                .inputItems(GTMachines.HULL[GTValues.HV])
                .inputItems(GTItems.PROCESSOR_ASSEMBLY_HV.get())
                .outputItems(GroundSystems.LP1.get().asItem()).duration(900).save(output);
        assembler("lunar/c20_pad")
                .inputItems(TagPrefix.plate, GTMaterials.Steel, 8)
                .inputItems(TagPrefix.plate, GTMaterials.Aluminium, 6)
                .inputItems(GTMachines.HULL[GTValues.HV])
                .inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get(), 2)
                .outputItems(GroundSystems.LP2.get().asItem()).duration(900).save(output);
        assembler("hv/mission_control")
                .inputItems(TagPrefix.plate, GTMaterials.Aluminium, 6)
                .inputItems(GTItems.TOOL_DATA_STICK.get())
                .inputItems(GTItems.SENSOR_HV.get())
                .inputItems(GTItems.ELECTRONIC_CIRCUIT_MV.get(), 4)
                .outputItems(GroundSystems.CONSOLE.get().asItem()).duration(600).save(output);
    }

    private static GTRecipeBuilder assembler(String name) {
        return GTRecipeBuilder.of(ResourceLocation.fromNamespaceAndPath("immersiveastra", name),
                GTRecipeTypes.ASSEMBLER_RECIPES).EUt(GTValues.VA[GTValues.HV]);
    }
}
