package cn.minerealms.ImmersiveAstra.station.gt;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes;
import cn.minerealms.ImmersiveAstra.elevator.HeavyElevatorModules;
import cn.minerealms.ImmersiveAstra.hv.ArcaneContent;
import cn.minerealms.ImmersiveAstra.station.StationBlocks;
import cn.minerealms.ImmersiveAstra.station.StationEquipment;
import cn.minerealms.ImmersiveAstra.station.StationModules;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.ModList;

import java.util.function.Consumer;

import static cn.minerealms.ImmersiveAstra.station.StationModule.*;
import static com.gregtechceu.gtceu.api.GTValues.*;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;

final class StationEngineeringRecipes {
    private StationEngineeringRecipes() {}

    static void register(Consumer<FinishedRecipe> provider) {
        assembler("hull_pack", HV, 480).inputItems(StationBlocks.CASING_ITEM.get(), 16)
                .inputItems(StationBlocks.RIB_ITEM.get(), 16)
                .inputItems(plate, GTMaterials.Steel, 8).inputItems(Items.GLASS, 2)
                .inputItems(StationBlocks.BULKHEAD_ITEM.get())
                .outputItems(StationEquipment.STRUCTURAL_PACK.get()).save(provider);
        assembler("annex_node", EV, 280).inputItems(StationBlocks.CASING_ITEM.get(), 4)
                .inputItems(AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 2)
                .inputItems(GTItems.SENSOR_EV.get()).outputItems(StationEquipment.NODE_KIT.get()).save(provider);
        assembler("annex_cargo", EV, 320).inputItems(StationBlocks.CASING_ITEM.get(), 4)
                .inputItems(AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 2)
                .inputItems(GTItems.CONVEYOR_MODULE_EV.get()).outputItems(StationEquipment.CARGO_KIT.get()).save(provider);
        GTRecipeTypes.ASSEMBLY_LINE_RECIPES.recipeBuilder(
                        ResourceLocation.fromNamespaceAndPath(IA.MODID, "station_engineering/deck_upper"))
                .researchWithoutRecipe(HeavyElevatorModules.LOAD_RING_RESEARCH)
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(576)).EUt(VA[LuV]).duration(600)
                .inputItems(AstraIndustryRecipes.ORBITAL_LOAD_RING.get(), 2)
                .inputItems(AstraIndustryRecipes.CRYOGENIC_MANIFOLD.get())
                .inputItems(GTItems.ELECTRIC_PISTON_LuV.get(), 2).outputItems(StationEquipment.UPPER_DECK.get()).save(provider);
        assembler("deck_lower", ZPM, 800).inputItems(AstraIndustryRecipes.ORBITAL_LOAD_RING.get(), 4)
                .inputItems(AstraIndustryRecipes.CRYOGENIC_MANIFOLD.get(), 2)
                .inputItems(GTItems.ROBOT_ARM_ZPM.get()).outputItems(StationEquipment.LOWER_DECK.get()).save(provider);
        assembler("radiator", IV, 480).inputItems(AstraIndustryRecipes.ORBITAL_LOAD_RING.get())
                .inputItems(AstraIndustryRecipes.ORBITAL_THERMAL_PANEL.get(), 2).inputItems(plate, GTMaterials.Aluminium, 4)
                .outputItems(StationEquipment.RADIATOR_ITEM.get(), 3).save(provider);
        assembler("power_coupler", IV, 500).inputItems(AstraIndustryRecipes.ORBITAL_LOAD_RING.get())
                .inputItems(GTItems.VOLTAGE_COIL_IV.get(), 2).inputItems(GTItems.SENSOR_IV.get())
                .inputItems(plate, GTMaterials.TungstenSteel, 4).outputItems(StationEquipment.POWER_COUPLER_ITEM.get()).save(provider);
        AstraIndustryRecipes.luvLine(ResourceLocation.fromNamespaceAndPath(IA.MODID, "station_engineering/field_panel"),
                StationEquipment.POWER_COUPLER_ITEM.get().getDefaultInstance(), 670).inputItems(AstraIndustryRecipes.CRYOGENIC_MANIFOLD.get())
                .inputItems(GTItems.FIELD_GENERATOR_LuV.get()).inputItems(GTItems.SENSOR_LuV.get())
                .inputItems(plate, GTMaterials.NiobiumTitanium, 4).outputItems(StationEquipment.FIELD_PANEL_ITEM.get()).save(provider);
        assembler("diagnostic", HV, 240).inputItems(GTItems.SENSOR_HV.get()).inputItems(GTItems.BATTERY_HV_LITHIUM.get())
                .inputItems(plate, GTMaterials.Aluminium, 2).outputItems(StationEquipment.DIAGNOSTIC.get()).save(provider);
        assembler("maneuver_tool", EV, 320).inputItems(GTItems.ELECTRIC_PUMP_EV.get()).inputItems(GTItems.BATTERY_HV_LITHIUM.get())
                .inputItems(plate, GTMaterials.Titanium, 4).outputItems(StationEquipment.EVA_THRUSTER.get()).save(provider);

        assembler("survey_canister", EV, 260).inputItems(plate, GTMaterials.Titanium, 4)
                .inputItems(AstraIndustryRecipes.PRESSURE_LAMINATE.get()).outputItems(StationEquipment.SAMPLE_CANISTER.get(), 4).save(provider);
        process(GTRecipeTypes.CENTRIFUGE_RECIPES, "lunar_concentrate", EV, 360).inputItems(StationEquipment.LUNAR_CORE.get())
                .outputItems(StationEquipment.CONCENTRATE.get(), 2).outputItems(StationEquipment.SAMPLE_CANISTER.get()).save(provider);
        process(StationModules.recipes(SMELTERY), "refined_alloy", IV, 680).inputItems(StationEquipment.CONCENTRATE.get(), 2)
                .inputItems(plate, GTMaterials.Titanium, 2).inputItems(plate, GTMaterials.Molybdenum, 2)
                .outputItems(StationEquipment.ORBITAL_ALLOY.get(), 2).save(provider);
        StationModules.recipes(MATERIALS).recipeBuilder(ResourceLocation.fromNamespaceAndPath(IA.MODID,
                        "station_engineering/brazed_blank")).EUt(VA[IV], 4).duration(740).inputItems(StationEquipment.ORBITAL_ALLOY.get(), 2)
                .inputItems(AstraIndustryRecipes.ORBITAL_THERMAL_PANEL.get(), 2)
                .inputFluids(GTMaterials.Polybenzimidazole.getFluid(288))
                .outputItems(StationEquipment.VACUUM_BLANK.get(), 2).save(provider);
        process(StationModules.recipes(PRECISION), "berth_guide", ZPM, 1060).inputItems(StationEquipment.VACUUM_BLANK.get(), 2)
                .inputItems(AstraIndustryRecipes.LINEAR_DRIVE.get()).inputItems(GTItems.SENSOR_ZPM.get())
                .outputItems(StationEquipment.BERTH_GUIDE.get()).save(provider);

        if (ModList.get().isLoaded("astralsorcery")) {
            assembler("observatory", EV, 460).inputItems(ArcaneContent.STARLIGHT_FOCUS.get(), 2)
                    .inputItems(AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 2).inputItems(GTItems.SENSOR_EV.get())
                    .outputItems(StationEquipment.OBSERVATORY_ITEM.get()).save(provider);
        }
        if (ModList.get().isLoaded("thaumcraft")) {
            assembler("essentia_lab", EV, 500).inputItems(ArcaneContent.THAUMIC_INJECTOR.get(), 2)
                    .inputItems(AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 2).inputItems(GTItems.ELECTRIC_PUMP_EV.get())
                    .outputItems(StationEquipment.ESSENTIA_LAB_ITEM.get()).save(provider);
        }
    }

    private static GTRecipeBuilder assembler(String id, int tier, int duration) {
        return process(GTRecipeTypes.ASSEMBLER_RECIPES, id, tier, duration);
    }

    private static GTRecipeBuilder process(GTRecipeType type, String id, int tier, int duration) {
        return type.recipeBuilder(ResourceLocation.fromNamespaceAndPath(IA.MODID, "station_engineering/" + id))
                .EUt(VA[tier]).duration(duration);
    }
}
