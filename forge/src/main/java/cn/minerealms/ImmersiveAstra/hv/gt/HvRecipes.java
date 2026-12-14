package cn.minerealms.ImmersiveAstra.hv.gt;

import cn.minerealms.ImmersiveAstra.hv.HvContent;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.ingot;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.ring;

public final class HvRecipes {
    private HvRecipes() {}

    public static void register(Consumer<FinishedRecipe> provider) {
        int mv = GTValues.VA[GTValues.MV];
        int hv = GTValues.VA[GTValues.HV];

        assembler("seal")
                .circuitMeta(5)
                .inputItems(plate, GTMaterials.Rubber, 2)
                .inputItems(ring, GTMaterials.Steel)
                .outputItems(HvContent.SEAL.get(), 4)
                .EUt(mv).duration(100)
                .save(provider);

        assembler("tank_panel")
                .circuitMeta(18)
                .inputItems(plate, GTMaterials.Aluminium, 2)
                .inputItems(plate, GTMaterials.Steel)
                .outputItems(HvContent.TANK_PANEL.get(), 2)
                .EUt(mv).duration(160)
                .save(provider);

        assembler("pv_cell")
                .inputItems(GTItems.SILICON_WAFER.get())
                .inputItems(plate, GTMaterials.Copper)
                .inputItems(com.gregtechceu.gtceu.api.data.tag.TagPrefix.wireFine, GTMaterials.Silver, 2)
                .inputItems(new ItemStack(Items.GLASS, 2))
                .outputItems(HvContent.PV_CELL.get(), 2)
                .EUt(hv).duration(300)
                .save(provider);

        assembler("pv_string")
                .inputItems(HvContent.PV_CELL.get(), 4)
                .inputItems(com.gregtechceu.gtceu.common.data.GTItems.DIODE.get())
                .inputItems(com.gregtechceu.gtceu.api.data.tag.TagPrefix.foil, GTMaterials.Copper, 4)
                .inputItems(plate, GTMaterials.Polyethylene)
                .outputItems(cn.minerealms.ImmersiveAstra.station.StationBlocks.STRING.get(), 2)
                .EUt(GTValues.VA[GTValues.HV]).duration(160).save(provider);

        assembler("photovoltaic_panel")
                .inputItems(cn.minerealms.ImmersiveAstra.station.StationBlocks.STRING.get(), 2)
                .inputItems(plate, GTMaterials.Aluminium, 2)
                .inputItems(cn.minerealms.ImmersiveAstra.station.StationBlocks.BLANKET.get())
                .inputItems(HvContent.SEAL.get())
                .outputItems(cn.minerealms.ImmersiveAstra.hv.HvBlocks.PHOTOVOLTAIC_PANEL_ITEM.get())
                .EUt(hv).duration(300).save(provider);

        assembler("p01_engine")
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get())
                .inputItems(plate, GTMaterials.Steel, 4)
                .inputItems(ingot, GTMaterials.Aluminium, 2)
                .inputItems(ring, GTMaterials.Copper, 2)
                .outputItems(HvContent.P01_ENGINE.get())
                .EUt(hv).duration(500)
                .save(provider);

        assembler("p01_tank")
                .inputItems(HvContent.TANK_PANEL.get(), 4)
                .inputItems(HvContent.SEAL.get(), 4)
                .inputItems(GTItems.ELECTRIC_PUMP_HV.get())
                .inputItems(plate, GTMaterials.Aluminium, 2)
                .outputItems(HvContent.P01_TANK.get())
                .EUt(hv).duration(500)
                .save(provider);

        assembler("p01_avionics")
                .inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get(), 2)
                .inputItems(GTItems.ELECTRONIC_CIRCUIT_MV.get(), 2)
                .inputItems(plate, GTMaterials.Copper, 2)
                .inputItems(dust, GTMaterials.Redstone, 2)
                .outputItems(HvContent.P01_AVIONICS.get())
                .EUt(hv).duration(450)
                .save(provider);

        assembler("p01_recovery")
                .inputItems(HvContent.SEAL.get(), 4)
                .inputItems(plate, GTMaterials.Steel, 2)
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get())
                .inputItems(ingot, GTMaterials.Aluminium, 2)
                .outputItems(HvContent.P01_RECOVERY.get())
                .EUt(hv).duration(450)
                .save(provider);

        assembler("ground_article")
                .circuitMeta(22)
                .inputItems(plate, GTMaterials.Steel, 6)
                .inputItems(plate, GTMaterials.Aluminium, 4)
                .inputItems(HvContent.SEAL.get(), 4)
                .inputItems(GTItems.BATTERY_HV_LITHIUM.get())
                .inputItems(GTItems.ELECTRONIC_CIRCUIT_MV.get(), 2)
                .outputItems(HvContent.GROUND_ARTICLE.get())
                .EUt(hv).duration(800)
                .save(provider);

        assembler("p01_kit")
                .inputItems(HvContent.P01_ENGINE.get())
                .inputItems(HvContent.P01_TANK.get())
                .inputItems(HvContent.P01_AVIONICS.get())
                .inputItems(HvContent.P01_RECOVERY.get())
                .notConsumable(HvContent.GROUND_CERTIFICATE.get())
                .outputItems(HvContent.P01_KIT.get())
                .EUt(hv).duration(700)
                .save(provider);

        assembler("l10_stage1")
                .inputItems(plate, GTMaterials.Steel, 4)
                .inputItems(HvContent.TANK_PANEL.get(), 4)
                .inputItems(HvContent.SEAL.get(), 2)
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get())
                .outputItems(HvContent.L10_STAGE1.get())
                .EUt(hv).duration(700)
                .save(provider);

        assembler("l10_stage2")
                .inputItems(plate, GTMaterials.Aluminium, 4)
                .inputItems(HvContent.TANK_PANEL.get(), 4)
                .inputItems(HvContent.SEAL.get(), 2)
                .inputItems(GTItems.ELECTRIC_PUMP_HV.get())
                .inputItems(GTItems.BATTERY_HV_LITHIUM.get())
                .outputItems(HvContent.L10_STAGE2.get())
                .EUt(hv).duration(700)
                .save(provider);

        assembler("l10_payload")
                .inputItems(GTItems.PROCESSOR_ASSEMBLY_HV.get())
                .inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get(), 2)
                .inputItems(GTItems.TOOL_DATA_STICK.get())
                .inputItems(plate, GTMaterials.Copper, 2)
                .inputItems(GTItems.ELECTRONIC_CIRCUIT_MV.get(), 2)
                .outputItems(HvContent.L10_PAYLOAD.get())
                .EUt(hv).duration(600)
                .save(provider);

        assembler("l10_kit")
                .inputItems(HvContent.L10_STAGE1.get())
                .inputItems(HvContent.L10_STAGE2.get())
                .inputItems(HvContent.L10_PAYLOAD.get())
                .inputItems(HvContent.GUIDANCE_DATA.get())
                .outputItems(HvContent.L10_KIT.get())
                .EUt(hv).duration(900)
                .save(provider);
    }

    public static void registerControllers(Consumer<FinishedRecipe> provider,
                                           MachineDefinition protoLaunchPad,
                                           MachineDefinition lightLaunchPad,
                                           MachineDefinition testStand,
                                           MachineDefinition telemetryStation,
                                           MachineDefinition photovoltaicStation) {
        int hv = GTValues.VA[GTValues.HV];

        assembler("proto_launch_pad")
                .inputItems(plate, GTMaterials.Steel, 8)
                .inputItems(GTMachines.HULL[GTValues.HV])
                .inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get(), 2)
                .outputItems(protoLaunchPad)
                .EUt(hv).duration(900)
                .save(provider);

        assembler("light_launch_pad")
                .inputItems(plate, GTMaterials.Aluminium, 8)
                .inputItems(GTMachines.HULL[GTValues.HV])
                .inputItems(GTItems.PROCESSOR_ASSEMBLY_HV.get())
                .outputItems(lightLaunchPad)
                .EUt(hv).duration(900)
                .save(provider);

        assembler("hv_test_stand")
                .inputItems(plate, GTMaterials.Steel, 6)
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get(), 2)
                .inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get(), 2)
                .outputItems(testStand)
                .EUt(hv).duration(600)
                .save(provider);

        assembler("hv_telemetry_station")
                .inputItems(plate, GTMaterials.Aluminium, 6)
                .inputItems(GTItems.TOOL_DATA_STICK.get(), 2)
                .inputItems(GTItems.ELECTRONIC_CIRCUIT_MV.get(), 4)
                .outputItems(telemetryStation)
                .EUt(hv).duration(600)
                .save(provider);

        assembler("hv_photovoltaic_station")
                .inputItems(plate, GTMaterials.Copper, 4)
                .inputItems(HvContent.PV_CELL.get(), 4)
                .inputItems(GTItems.ELECTRONIC_CIRCUIT_MV.get(), 2)
                .outputItems(photovoltaicStation)
                .EUt(hv).duration(600)
                .save(provider);
    }

    public static void heavyRecipes(Consumer<FinishedRecipe> provider) {
        int voltage = GTValues.VA[GTValues.IV];
        assembler("heavy_launch_pad")
                .inputItems(GTMachines.HULL[GTValues.IV])
                .inputItems(CustomTags.IV_CIRCUITS, 4)
                .inputItems(GTItems.ROBOT_ARM_IV.asStack(4))
                .inputItems(plate, GTMaterials.TungstenSteel, 16)
                .outputItems(HvMachines.LP3).EUt(voltage).duration(1200).save(provider);
        assembler("h40_booster")
                .inputItems(HvContent.L10_STAGE1.get(), 3)
                .inputItems(plate, GTMaterials.TungstenSteel, 32)
                .inputItems(cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 16)
                .outputItems(HvContent.H40_STAGE1.get()).EUt(voltage).duration(1800).save(provider);
        assembler("h40_upper_stage")
                .inputItems(HvContent.L10_STAGE2.get(), 2)
                .inputItems(GTItems.ELECTRIC_PUMP_IV.asStack(4))
                .inputItems(cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes.VACUUM_BAFFLE.get(), 8)
                .outputItems(HvContent.H40_STAGE2.get()).EUt(voltage).duration(1500).save(provider);
        assembler("h40_capsule")
                .inputItems(cn.minerealms.ImmersiveAstra.lunar.LunarContent.C20_CAPSULE.get())
                .inputItems(cn.minerealms.ImmersiveAstra.lunar.LunarContent.THERMAL_SHIELD.get(), 4)
                .inputItems(cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 12)
                .outputItems(HvContent.H40_CAPSULE.get()).EUt(voltage).duration(1000).save(provider);
        assembler("h40_refurbish_capsule")
                .inputItems(HvContent.H40_RECOVERED.get())
                .inputItems(cn.minerealms.ImmersiveAstra.lunar.LunarContent.THERMAL_SHIELD.get(), 2)
                .inputItems(HvContent.SEAL.get(), 8)
                .outputItems(HvContent.H40_CAPSULE.get()).EUt(voltage).duration(720).save(provider);
        assembler("h40_kit")
                .inputItems(HvContent.H40_STAGE1.get())
                .inputItems(HvContent.H40_STAGE2.get())
                .inputItems(HvContent.H40_CAPSULE.get())
                .inputItems(CustomTags.IV_CIRCUITS, 4)
                .outputItems(HvContent.H40_KIT.get()).EUt(voltage).duration(1800).save(provider);
    }

    private static GTRecipeBuilder assembler(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(HvContent.MODID, "hv/" + name);
        return GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id);
    }
}
