package cn.minerealms.ImmersiveAstra.lunar.gt;

import cn.minerealms.ImmersiveAstra.civilization.Civilization;
import cn.minerealms.ImmersiveAstra.hv.HvContent;
import cn.minerealms.ImmersiveAstra.lunar.LunarContent;
import cn.minerealms.ImmersiveAstra.propulsion.PropellantPackaging;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.ingot;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.ring;

public final class LunarRecipes {
    private static final ResourceLocation DURAL_PLATE = ResourceLocation.fromNamespaceAndPath("gtca", "dural_plate");

    private LunarRecipes() {}

    private static void surfaceIndustry(Consumer<FinishedRecipe> provider, int hv) {
        assembler("lunar_support_kit")
                .inputItems(plate, GTMaterials.Aluminium, 2)
                .inputItems(HvContent.SEAL.get())
                .inputItems(dust, GTMaterials.Carbon, 2)
                .outputItems(LunarContent.SUPPORT_KIT.get(), 4)
                .dimension(Level.OVERWORLD)
                .EUt(hv).duration(160).save(provider);

        var moon = ResourceLocation.fromNamespaceAndPath("gcyr", "luna");
        var sand = ForgeRegistries.ITEMS.getValue(ResourceLocation.fromNamespaceAndPath("gcyr", "lunar_sand"));
        var regolith = ForgeRegistries.ITEMS.getValue(ResourceLocation.fromNamespaceAndPath("gcyr", "lunar_mare_regolith"));
        int ev = GTValues.VA[GTValues.EV];
        if (sand != null && sand != Items.AIR) {
            assembler("lunar_ice_separation")
                    .inputItems(new ItemStack(sand, 8))
                    .inputItems(LunarContent.SUPPORT_KIT.get())
                    .outputItems(LunarContent.ICE_SAMPLE.get(), 2)
                    .dimension(moon)
                    .biome(ResourceLocation.fromNamespaceAndPath("gcyr", "lunar_plains"))
                    .EUt(ev).duration(200).save(provider);
        }
        if (regolith != null && regolith != Items.AIR) {
            assembler("lunar_ilmenite_concentrate")
                    .inputItems(new ItemStack(regolith, 8))
                    .inputItems(LunarContent.SUPPORT_KIT.get())
                    .outputItems(LunarContent.ILMENITE_CONCENTRATE.get(), 2)
                    .dimension(moon)
                    .biome(ResourceLocation.fromNamespaceAndPath("gcyr", "lunar_mare"))
                    .EUt(ev).duration(240).save(provider);
        }
        GTRecipeTypes.EXTRACTOR_RECIPES.recipeBuilder(ResourceLocation.fromNamespaceAndPath(LunarContent.MODID, "lunar_ice_melting"))
                .inputItems(LunarContent.ICE_SAMPLE.get())
                .outputFluids(GTMaterials.Water.getFluid(500))
                .EUt(hv).duration(80).save(provider);
        GTRecipeTypes.CENTRIFUGE_RECIPES.recipeBuilder(ResourceLocation.fromNamespaceAndPath(LunarContent.MODID, "lunar_concentrate_refining"))
                .inputItems(LunarContent.ILMENITE_CONCENTRATE.get(), 2)
                .outputItems(dust, GTMaterials.Ilmenite, 3)
                .outputItems(dust, GTMaterials.Iron, 1)
                .dimension(Level.OVERWORLD)
                .EUt(ev).duration(160).save(provider);
    }

    public static void register(Consumer<FinishedRecipe> provider) {
        assembler("lunar_analysis_cell")
                .inputItems(new ItemStack(Items.PAPER))
                .notConsumable(HvContent.ORBITAL_DATA.get())
                .circuitMeta(25)
                .outputItems(LunarContent.ANALYSIS_CELL.get())
                .EUt(PropellantPackaging.LUNAR_ANALYSIS_EUT)
                .duration(PropellantPackaging.LUNAR_ANALYSIS_TICKS).save(provider);
        packageLander(provider);

        int hv = GTValues.VA[GTValues.HV];
        surfaceIndustry(provider, hv);

        if (net.minecraftforge.fml.ModList.get().isLoaded("gcyr")) {
            assembler("survey_reader")
                    .notConsumable(Civilization.STANDARD.get())
                    .inputItems(Civilization.MEMBRANE.get())
                    .inputItems(new ItemStack(Items.SPYGLASS))
                    .inputItems(GTItems.SENSOR_HV.get())
                    .inputItems(plate, GTMaterials.StainlessSteel, 2)
                    .outputItems(Civilization.READER.get())
                    .EUt(GTValues.VA[GTValues.EV]).duration(400)
                    .save(provider);
        }

        assembler("c20_stage1")
                .inputItems(plate, GTMaterials.Steel, 6)
                .inputItems(plate, GTMaterials.Aluminium, 4)
                .inputItems(HvContent.TANK_PANEL.get(), 4)
                .inputItems(HvContent.SEAL.get(), 4)
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get())
                .inputItems(ingot, GTMaterials.Aluminium, 2)
                .outputItems(LunarContent.C20_STAGE1.get())
                .EUt(hv).duration(800)
                .save(provider);

        assembler("c20_stage2")
                .inputItems(plate, GTMaterials.Aluminium, 6)
                .inputItems(plate, GTMaterials.StainlessSteel, 2)
                .inputItems(HvContent.TANK_PANEL.get(), 4)
                .inputItems(HvContent.SEAL.get(), 4)
                .inputItems(GTItems.ELECTRIC_PUMP_HV.get())
                .inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get(), 2)
                .outputItems(LunarContent.C20_STAGE2.get())
                .EUt(hv).duration(800)
                .save(provider);

        assembler("c20_capsule")
                .inputItems(LunarContent.THERMAL_SHIELD.get())
                .inputItems(LunarContent.LIFE_SUPPORT.get())
                .inputItems(LunarContent.DOCKING_COLLAR.get())
                .inputItems(plate, GTMaterials.StainlessSteel, 4)
                .inputItems(plate, GTMaterials.Copper, 2)
                .inputItems(dust, GTMaterials.Redstone, 2)
                .outputItems(LunarContent.C20_CAPSULE.get())
                .EUt(hv).duration(900)
                .save(provider);

        assembler("c20_service")
                .inputItems(GTItems.ELECTRIC_PUMP_HV.get())
                .inputItems(GTItems.BATTERY_HV_LITHIUM.get(), 2)
                .inputItems(HvContent.TANK_PANEL.get(), 4)
                .inputItems(HvContent.SEAL.get(), 4)
                .inputItems(plate, GTMaterials.Aluminium, 4)
                .inputItems(GTItems.ELECTRONIC_CIRCUIT_MV.get(), 2)
                .outputItems(LunarContent.C20_SERVICE.get())
                .EUt(hv).duration(750)
                .save(provider);

        assembler("c20_escape")
                .inputItems(plate, GTMaterials.Steel, 2)
                .inputItems(plate, GTMaterials.Rubber, 2)
                .inputItems(HvContent.SEAL.get(), 4)
                .inputItems(new ItemStack(Items.GLASS))
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get())
                .inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get())
                .outputItems(LunarContent.C20_ESCAPE.get())
                .EUt(hv).duration(600)
                .save(provider);

        assembler("c20_kit")
                .inputItems(LunarContent.C20_STAGE1.get())
                .inputItems(LunarContent.C20_STAGE2.get())
                .inputItems(LunarContent.C20_CAPSULE.get())
                .inputItems(LunarContent.C20_SERVICE.get())
                .inputItems(LunarContent.C20_ESCAPE.get())
                .notConsumable(HvContent.ORBITAL_DATA.get())
                .outputItems(LunarContent.C20_KIT.get())
                .EUt(hv).duration(1000)
                .save(provider);

        assembler("lunar_transfer_stage")
                .inputItems(plate, GTMaterials.Aluminium, 6)
                .inputItems(HvContent.TANK_PANEL.get(), 4)
                .inputItems(GTItems.ELECTRIC_PUMP_HV.get())
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get())
                .inputItems(GTItems.SENSOR_HV.get())
                .inputItems(HvContent.P01_AVIONICS.get())
                .outputItems(LunarContent.TRANSFER_STAGE.get())
                .EUt(hv).duration(850)
                .save(provider);

        assembler("lunar_lander")
                .inputItems(plate, GTMaterials.Steel, 6)
                .inputItems(HvContent.TANK_PANEL.get(), 4)
                .inputItems(GTItems.ELECTRIC_PUMP_HV.get())
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get())
                .inputItems(GTItems.SENSOR_HV.get())
                .inputItems(HvContent.P01_AVIONICS.get())
                .outputItems(LunarContent.LANDER.get())
                .EUt(hv).duration(850)
                .save(provider);

        assembler("docking_collar")
                .inputItems(plate, GTMaterials.Steel, 4)
                .inputItems(plate, GTMaterials.StainlessSteel, 2)
                .inputItems(ring, GTMaterials.Steel, 2)
                .inputItems(HvContent.SEAL.get(), 4)
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get())
                .inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get())
                .outputItems(LunarContent.DOCKING_COLLAR.get())
                .EUt(hv).duration(500)
                .save(provider);

        assembler("hv_life_support")
                .inputItems(HvContent.TANK_PANEL.get(), 4)
                .inputItems(HvContent.SEAL.get(), 4)
                .inputItems(HvContent.PV_CELL.get(), 2)
                .inputItems(GTItems.BATTERY_HV_LITHIUM.get())
                .inputItems(dust, GTMaterials.Redstone, 2)
                .inputItems(new ItemStack(Items.GLASS))
                .inputItems(dust, GTMaterials.SodiumHydroxide, 2)
                .inputFluids(GTMaterials.Oxygen.getFluid(1000))
                .outputItems(LunarContent.LIFE_SUPPORT.get())
                .EUt(hv).duration(650)
                .save(provider);

        assembler("hv_thermal_shield")
                .circuitMeta(20)
                .inputItems(dust, GTMaterials.Carbon, 6)
                .inputItems(plate, GTMaterials.Steel, 2)
                .inputItems(plate, GTMaterials.StainlessSteel, 2)
                .inputItems(HvContent.SEAL.get(), 2)
                .inputItems(plate, GTMaterials.Copper, 2)
                .outputItems(LunarContent.THERMAL_SHIELD.get())
                .EUt(hv).duration(700)
                .save(provider);

        assembler("hv_thermal_shield_researched")
                .circuitMeta(21)
                .inputItems(dust, GTMaterials.Carbon, 6)
                .inputItems(plate, GTMaterials.Steel, 2)
                .inputItems(plate, GTMaterials.StainlessSteel, 2)
                .inputItems(HvContent.SEAL.get(), 2)
                .inputItems(plate, GTMaterials.Copper, 2)
                .notConsumable(LunarContent.LUNAR_DATA.get())
                .outputItems(LunarContent.THERMAL_SHIELD.get())
                .EUt(hv).duration(350)
                .save(provider);

        assembler("hv_eva_kit")
                .circuitMeta(19)
                .inputItems(plate, GTMaterials.Rubber, 4)
                .inputItems(new ItemStack(Items.GLASS))
                .inputItems(HvContent.SEAL.get(), 2)
                .inputItems(GTItems.BATTERY_HV_LITHIUM.get())
                .inputItems(dust, GTMaterials.Redstone, 2)
                .inputItems(plate, GTMaterials.Steel, 2)
                .inputItems(LunarContent.SUPPLY_CARTRIDGE.get())
                .outputItems(LunarContent.EVA_KIT.get())
                .EUt(hv).duration(600)
                .save(provider);

        assembler("eva_supply_cartridge")
                .inputItems(plate, GTMaterials.Steel, 2)
                .inputItems(HvContent.SEAL.get())
                .inputItems(dust, GTMaterials.SodiumHydroxide, 2)
                .inputFluids(GTMaterials.Oxygen.getFluid(1000))
                .outputItems(LunarContent.SUPPLY_CARTRIDGE.get())
                .EUt(hv).duration(200)
                .save(provider);

        assembler("eva_supply_cartridge_researched")
                .inputItems(plate, GTMaterials.Steel, 2)
                .inputItems(HvContent.SEAL.get())
                .inputItems(dust, GTMaterials.SodiumHydroxide, 2)
                .inputFluids(GTMaterials.Oxygen.getFluid(1000))
                .notConsumable(LunarContent.LUNAR_DATA.get())
                .outputItems(LunarContent.SUPPLY_CARTRIDGE.get())
                .EUt(hv).duration(100)
                .save(provider);

        assembler("s0_station_core")
                .inputItems(GTMachines.HULL[GTValues.HV])
                .inputItems(plate, GTMaterials.Steel, 6)
                .inputItems(plate, GTMaterials.Aluminium, 6)
                .inputItems(HvContent.PV_CELL.get(), 4)
                .inputItems(GTItems.BATTERY_HV_LITHIUM.get(), 2)
                .inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get(), 2)
                .outputItems(LunarContent.STATION_CORE.get())
                .EUt(hv).duration(1000)
                .save(provider);

        assembler("s0_station_frame")
                .circuitMeta(23)
                .inputItems(plate, GTMaterials.Steel, 4)
                .inputItems(plate, GTMaterials.Aluminium, 4)
                .inputItems(HvContent.SEAL.get(), 2)
                .inputItems(ring, GTMaterials.Steel, 2)
                .outputItems(LunarContent.STATION_FRAME.get(), 4)
                .EUt(hv).duration(450)
                .save(provider);

        assembler("s0_station_kit")
                .inputItems(LunarContent.STATION_FRAME.get(), 4)
                .inputItems(LunarContent.LIFE_SUPPORT.get())
                .inputItems(LunarContent.DOCKING_COLLAR.get())
                .inputItems(HvContent.PV_CELL.get(), 4)
                .inputItems(GTItems.BATTERY_HV_LITHIUM.get(), 2)
                .outputItems(LunarContent.STATION_KIT.get())
                .EUt(hv).duration(900)
                .save(provider);

        duralCompat(provider, hv);
    }

    public static void registerControllers(Consumer<FinishedRecipe> provider, MachineDefinition c20Pad) {
        int hv = GTValues.VA[GTValues.HV];

        assembler("c20_pad")
                .inputItems(plate, GTMaterials.Steel, 8)
                .inputItems(plate, GTMaterials.Aluminium, 6)
                .inputItems(GTMachines.HULL[GTValues.HV])
                .inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get(), 2)
                .outputItems(c20Pad)
                .EUt(hv).duration(900)
                .save(provider);
    }

    private static void duralCompat(Consumer<FinishedRecipe> provider, int hv) {
        if (!net.minecraftforge.fml.ModList.get().isLoaded("gtca") || !ForgeRegistries.ITEMS.containsKey(DURAL_PLATE)) return;
        Item duralPlate = ForgeRegistries.ITEMS.getValue(DURAL_PLATE);
        if (duralPlate == null || duralPlate == Items.AIR) return;

        assembler("compat/gtca/c20_stage2_dural")
                .inputItems(new ItemStack(duralPlate, 6))
                .inputItems(plate, GTMaterials.StainlessSteel, 2)
                .inputItems(HvContent.TANK_PANEL.get(), 4)
                .inputItems(HvContent.SEAL.get(), 4)
                .inputItems(GTItems.ELECTRIC_PUMP_HV.get())
                .inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get(), 2)
                .outputItems(LunarContent.C20_STAGE2.get())
                .EUt(hv).duration(800)
                .save(provider);

        assembler("compat/gtca/lunar_transfer_stage_dural")
                .inputItems(new ItemStack(duralPlate, 6))
                .inputItems(HvContent.TANK_PANEL.get(), 4)
                .inputItems(GTItems.ELECTRIC_PUMP_HV.get())
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get())
                .inputItems(GTItems.SENSOR_HV.get())
                .inputItems(HvContent.P01_AVIONICS.get())
                .outputItems(LunarContent.TRANSFER_STAGE.get())
                .EUt(hv).duration(850)
                .save(provider);
    }

    private static void packageLander(Consumer<FinishedRecipe> provider) {
        var oxidizer = BuiltInRegistries.FLUID.getOptional(ResourceLocation.parse(PropellantPackaging.OXIDIZER));
        if (oxidizer.isEmpty()) return;
        for (String fuelId : PropellantPackaging.CHEMICAL_FUELS) {
            var id = ResourceLocation.parse(fuelId);
            BuiltInRegistries.FLUID.getOptional(id).ifPresent(fuel -> GTRecipeBuilder.of(
                            ResourceLocation.fromNamespaceAndPath("immersiveastra", "lunar_fuel/" + id.getPath()),
                            GTRecipeTypes.LARGE_CHEMICAL_RECIPES)
                    .inputItems(LunarContent.LANDER.get())
                    .inputItems(LunarContent.TRANSFER_STAGE.get())
                    .inputFluids(new FluidStack(fuel, PropellantPackaging.LUNAR_FUEL),
                            new FluidStack(oxidizer.get(), PropellantPackaging.LUNAR_OXIDIZER),
                            GTMaterials.Oxygen.getFluid(PropellantPackaging.LUNAR_OXYGEN))
                    .outputItems(LunarContent.FUELED_LANDER.get())
                    .EUt(PropellantPackaging.CHARGE_EUT)
                    .duration(PropellantPackaging.chargeDuration(
                            PropellantPackaging.LUNAR_COMMISSIONING_EU + PropellantPackaging.LUNAR_CABIN_EU))
                    .save(provider));
        }
    }

    private static GTRecipeBuilder assembler(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(LunarContent.MODID, "lunar/" + name);
        return GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id);
    }
}
