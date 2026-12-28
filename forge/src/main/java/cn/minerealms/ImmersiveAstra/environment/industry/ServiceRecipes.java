package cn.minerealms.ImmersiveAstra.environment.industry;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;

public final class ServiceRecipes {
    private ServiceRecipes() {}

    public static void register(Consumer<FinishedRecipe> out) {
        var assembler = GTRecipeTypes.ASSEMBLER_RECIPES;
        assembler.recipeBuilder(id("station"))
                .inputItems(GTMachines.HULL[GTValues.HV].asStack()).inputItems(CustomTags.HV_CIRCUITS, 2)
                .inputItems(GTItems.ELECTRIC_PUMP_HV.get()).inputItems(GTItems.SENSOR_HV.get())
                .inputItems(plate, GTMaterials.Steel, 4)
                .outputItems(ServiceBlocks.STATION.get().asItem())
                .EUt(GTValues.VA[GTValues.HV]).duration(300).save(out);
        assembler.recipeBuilder(id("filter"))
                .inputItems(Items.PAPER, 4).inputItems(dust, GTMaterials.Carbon, 2)
                .inputItems(plate, GTMaterials.Polyethylene, 1)
                .outputItems(ServiceBlocks.FILTER.get(), 8)
                .EUt(GTValues.VA[GTValues.LV]).duration(100).save(out);
        assembler.recipeBuilder(id("coolant"))
                .inputItems(plate, GTMaterials.Polyethylene, 2).inputFluids(GTMaterials.Water.getFluid(4000))
                .outputItems(ServiceBlocks.COOLANT.get(), 4)
                .EUt(GTValues.VA[GTValues.LV]).duration(120).save(out);
        assembler.recipeBuilder(id("kit"))
                .inputItems(plate, GTMaterials.Steel, 2).inputItems(Items.REDSTONE, 2)
                .outputItems(ServiceBlocks.KIT.get(), 4)
                .EUt(GTValues.VA[GTValues.LV]).duration(120).save(out);
        assembler.recipeBuilder(id("drone"))
                .inputItems(GTItems.ROBOT_ARM_IV.get()).inputItems(GTItems.SENSOR_IV.get())
                .inputItems(GTItems.ELECTRIC_MOTOR_IV.get(), 2).inputItems(CustomTags.IV_CIRCUITS, 2)
                .outputItems(ServiceBlocks.DRONE.get())
                .EUt(GTValues.VA[GTValues.IV]).duration(420).save(out);
        assembler.recipeBuilder(id("collector"))
                .inputItems(GTItems.ELECTRIC_MOTOR_IV.get()).inputItems(GTItems.ELECTRIC_PUMP_IV.get())
                .inputItems(CustomTags.IV_CIRCUITS, 1).inputItems(plate, GTMaterials.StainlessSteel, 4)
                .outputItems(ServiceBlocks.COLLECTOR.get())
                .EUt(GTValues.VA[GTValues.IV]).duration(320).save(out);
        GTRecipeTypes.CENTRIFUGE_RECIPES.recipeBuilder(id("storm_dust"))
                .inputItems(ServiceBlocks.DUST.get(), 8).outputItems(dust, GTMaterials.Iron, 1)
                .EUt(GTValues.VA[GTValues.MV]).duration(200).save(out);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("immersiveastra", "environmental_service/" + path);
    }
}
