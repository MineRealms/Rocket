package cn.minerealms.ImmersiveAstra.station.gt;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.hv.HvContent;
import cn.minerealms.ImmersiveAstra.lunar.LunarContent;
import cn.minerealms.ImmersiveAstra.station.StationBlocks;
import cn.minerealms.ImmersiveAstra.station.StationEquipment;
import cn.minerealms.ImmersiveAstra.station.StationMaterials;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.foil;

public final class StationRecipes {
    private StationRecipes() {}

    public static void register(Consumer<FinishedRecipe> provider) {
        int hv = GTValues.VA[GTValues.HV];

        assembler("mli_blanket")
                .inputItems(foil, GTMaterials.Aluminium, 8)
                .inputItems(plate, GTMaterials.Polyethylene, 2)
                .inputItems(plate, GTMaterials.Polytetrafluoroethylene)
                .outputItems(StationBlocks.BLANKET.get(), 8)
                .EUt(GTValues.VA[GTValues.HV]).duration(160).save(provider);

        assembler("s0_casing")
                .inputItems(plate, GTMaterials.Aluminium, 4)
                .inputItems(plate, GTMaterials.Steel, 2)
                .inputItems(StationBlocks.BLANKET.get(), 2)
                .inputItems(HvContent.SEAL.get(), 2)
                .outputItems(StationBlocks.CASING_ITEM.get(), 8)
                .EUt(GTValues.VA[GTValues.HV]).duration(220).save(provider);

        assembler("s0_rib")
                .inputItems(plate, GTMaterials.StainlessSteel, 2)
                .inputItems(plate, GTMaterials.Aluminium, 4)
                .inputItems(StationBlocks.BLANKET.get(), 2)
                .inputItems(HvContent.SEAL.get(), 2)
                .outputItems(StationBlocks.RIB_ITEM.get(), 8)
                .EUt(GTValues.VA[GTValues.HV]).duration(260).save(provider);

        assembler("s0_solar_base")
                .inputItems(cn.minerealms.ImmersiveAstra.hv.HvBlocks.PHOTOVOLTAIC_PANEL_ITEM.get(), 8)
                .inputItems(StationBlocks.RIB_ITEM.get())
                .inputItems(com.gregtechceu.gtceu.common.data.GTItems.ELECTRIC_MOTOR_HV.get())
                .inputItems(plate, GTMaterials.Aluminium, 2)
                .outputItems(StationBlocks.SOLAR_BASE_ITEM.get())
                .EUt(GTValues.VA[GTValues.HV]).duration(320).save(provider);

        assembler("s0_thermal")
                .inputItems(StationBlocks.CASING_ITEM.get(), 4)
                .inputItems(StationBlocks.BLANKET.get(), 2)
                .inputItems(foil, GTMaterials.Aluminium, 4)
                .outputItems(StationBlocks.THERMAL_ITEM.get(), 4)
                .EUt(GTValues.VA[GTValues.HV]).duration(120).save(provider);

        assembler("s0_shield")
                .inputItems(StationBlocks.CASING_ITEM.get(), 4)
                .inputItems(plate, GTMaterials.Aluminium, 2)
                .inputItems(plate, GTMaterials.Polyethylene)
                .inputItems(plate, GTMaterials.StainlessSteel)
                .outputItems(StationBlocks.SHIELD_ITEM.get(), 4)
                .EUt(GTValues.VA[GTValues.HV]).duration(160).save(provider);

        assembler("s0_floor")
                .circuitMeta(24)
                .inputItems(StationBlocks.FLOOR_ITEM.get(), 4)
                .inputItems(StationBlocks.BLANKET.get())
                .outputItems(StationBlocks.CASING_ITEM.get(), 4)
                .EUt(hv).duration(80).save(provider);

        assembler("s0_window")
                .inputItems(new ItemStack(Items.GLASS, 4))
                .inputItems(plate, GTMaterials.Aluminium, 2)
                .inputItems(plate, GTMaterials.Polytetrafluoroethylene)
                .inputItems(HvContent.SEAL.get(), 2)
                .outputItems(StationBlocks.WINDOW_ITEM.get(), 4)
                .EUt(hv).duration(200)
                .save(provider);
    }

    public static void registerControllers(Consumer<FinishedRecipe> provider, MachineDefinition core) {
        int hv = GTValues.VA[GTValues.HV];

        assembler("s0_core")
                .inputItems(LunarContent.STATION_CORE.get())
                .inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get(), 2)
                .inputItems(HvContent.SEAL.get(), 4)
                .inputItems(plate, GTMaterials.Steel, 4)
                .inputItems(GTItems.ELECTRIC_PUMP_HV.get())
                .outputItems(core)
                .EUt(hv).duration(600)
                .save(provider);

        assembler(StationMaterials.CORE)
                .inputItems(StationBlocks.CASING_ITEM.get(), 4)
                .inputItems(LunarContent.LIFE_SUPPORT.get())
                .inputItems(LunarContent.DOCKING_COLLAR.get())
                .inputItems(HvContent.PV_CELL.get(), 4)
                .inputItems(GTItems.BATTERY_HV_LITHIUM.get(), 2)
                .outputItems(StationEquipment.DEPLOYMENT_CORE.get()).EUt(hv).duration(900).save(provider);
        assembler("kit_from_station_core")
                .inputItems(StationEquipment.DEPLOYMENT_CORE.get())
                .outputItems(LunarContent.STATION_KIT.get()).EUt(hv).duration(100).save(provider);
    }

    private static GTRecipeBuilder assembler(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(IA.MODID, "station/" + name);
        return GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id);
    }
}
