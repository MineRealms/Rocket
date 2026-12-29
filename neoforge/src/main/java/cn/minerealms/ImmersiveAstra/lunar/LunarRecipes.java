package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import cn.minerealms.ImmersiveAstra.propulsion.PropellantPackaging;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.recipe.builder.GTRecipeBuilder;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;

import static com.gregtechceu.gtceu.api.tag.TagPrefix.dust;
import static com.gregtechceu.gtceu.api.tag.TagPrefix.plate;

final class LunarRecipes {
    private static GTRecipeBuilder assembler(String name) {
        return GTRecipeBuilder.of(ResourceLocation.fromNamespaceAndPath(LunarSystems.MODID, name),
                GTRecipeTypes.ASSEMBLER_RECIPES);
    }

    private static void duralCompat(RecipeOutput provider, int hv) {
        var duralPlate = cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes.optionalItem(
                "gtca", ResourceLocation.parse("gtca:dural_plate"));
        if (duralPlate == null) return;

        assembler("lunar/compat/gtca/c20_stage2_dural")
                .inputItems(new ItemStack(duralPlate, 6))
                .inputItems(plate, GTMaterials.StainlessSteel, 2)
                .inputItems(Propulsion.TANK_PANEL.get(), 4)
                .inputItems(Propulsion.SEAL.get(), 4)
                .inputItems(GTItems.ELECTRIC_PUMP_HV.get())
                .inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get(), 2)
                .outputItems(Propulsion.C20_STAGE2.get())
                .EUt(hv).duration(800)
                .save(provider);

        assembler("lunar/compat/gtca/lunar_transfer_stage_dural")
                .inputItems(new ItemStack(duralPlate, 6))
                .inputItems(Propulsion.TANK_PANEL.get(), 4)
                .inputItems(GTItems.ELECTRIC_PUMP_HV.get())
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get())
                .inputItems(GTItems.SENSOR_HV.get())
                .inputItems(Propulsion.P01_AVIONICS.get())
                .outputItems(LunarSystems.TRANSFER_STAGE.get())
                .EUt(hv).duration(850)
                .save(provider);
    }

    private static void surfaceIndustry(RecipeOutput provider, int hv) {
        assembler("lunar_support_kit")
                .inputItems(plate, GTMaterials.Aluminium, 2)
                .inputItems(Propulsion.SEAL.get())
                .inputItems(dust, GTMaterials.Carbon, 2)
                .outputItems(LunarSystems.SUPPORT_KIT.get(), 4)
                .dimension(Level.OVERWORLD)
                .EUt(hv).duration(160).save(provider);

        var moon = ResourceLocation.fromNamespaceAndPath("gcyr", "luna");
        var sand = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("gcyr", "lunar_sand"));
        var regolith = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("gcyr", "lunar_mare_regolith"));
        int ev = GTValues.VA[GTValues.EV];
        if (sand != null && sand != Items.AIR) {
            assembler("lunar_ice_separation")
                    .inputItems(new ItemStack(sand, 8))
                    .inputItems(LunarSystems.SUPPORT_KIT.get())
                    .outputItems(LunarSystems.ICE_SAMPLE.get(), 2)
                    .dimension(moon)
                    .biome(ResourceKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath("gcyr", "lunar_plains")))
                    .EUt(ev).duration(200).save(provider);
        }
        if (regolith != null && regolith != Items.AIR) {
            assembler("lunar_ilmenite_concentrate")
                    .inputItems(new ItemStack(regolith, 8))
                    .inputItems(LunarSystems.SUPPORT_KIT.get())
                    .outputItems(LunarSystems.ILMENITE_CONCENTRATE.get(), 2)
                    .dimension(moon)
                    .biome(ResourceKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath("gcyr", "lunar_mare")))
                    .EUt(ev).duration(240).save(provider);
        }
        GTRecipeBuilder.of(ResourceLocation.fromNamespaceAndPath(LunarSystems.MODID, "lunar_ice_melting"), GTRecipeTypes.EXTRACTOR_RECIPES)
                .inputItems(LunarSystems.ICE_SAMPLE.get())
                .outputFluids(GTMaterials.Water.getFluid(500))
                .EUt(hv).duration(80).save(provider);
        GTRecipeBuilder.of(ResourceLocation.fromNamespaceAndPath(LunarSystems.MODID, "lunar_concentrate_refining"), GTRecipeTypes.CENTRIFUGE_RECIPES)
                .inputItems(LunarSystems.ILMENITE_CONCENTRATE.get(), 2)
                .outputItems(dust, GTMaterials.Ilmenite, 3)
                .outputItems(dust, GTMaterials.Iron, 1)
                .dimension(Level.OVERWORLD)
                .EUt(ev).duration(160).save(provider);
    }

    static void register(RecipeOutput provider) {
        int hv = GTValues.VA[GTValues.HV];
        surfaceIndustry(provider, hv);
        duralCompat(provider, hv);
        assembler("lunar_transfer_stage")
                .inputItems(plate, GTMaterials.Aluminium, 6)
                .inputItems(Propulsion.TANK_PANEL.get(), 4)
                .inputItems(GTItems.ELECTRIC_PUMP_HV.get())
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get())
                .inputItems(GTItems.SENSOR_HV.get())
                .inputItems(Propulsion.P01_AVIONICS.get())
                .outputItems(LunarSystems.TRANSFER_STAGE.get())
                .EUt(hv).duration(850)
                .save(provider);

        assembler("lunar_lander")
                .inputItems(plate, GTMaterials.Steel, 6)
                .inputItems(Propulsion.TANK_PANEL.get(), 4)
                .inputItems(GTItems.ELECTRIC_PUMP_HV.get())
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get())
                .inputItems(GTItems.SENSOR_HV.get())
                .inputItems(Propulsion.P01_AVIONICS.get())
                .outputItems(LunarSystems.LANDER.get())
                .EUt(hv).duration(850)
                .save(provider);

        assembler("hv_thermal_shield_researched")
                .circuitMeta(21)
                .inputItems(dust, GTMaterials.Carbon, 6)
                .inputItems(plate, GTMaterials.Steel, 2)
                .inputItems(plate, GTMaterials.StainlessSteel, 2)
                .inputItems(Propulsion.SEAL.get(), 2)
                .inputItems(plate, GTMaterials.Copper, 2)
                .notConsumable(LunarSystems.LUNAR_DATA.get())
                .outputItems(Propulsion.THERMAL_SHIELD.get())
                .EUt(hv).duration(350)
                .save(provider);

        assembler("hv_eva_kit")
                .circuitMeta(19)
                .inputItems(plate, GTMaterials.Rubber, 4)
                .inputItems(new ItemStack(Items.GLASS))
                .inputItems(Propulsion.SEAL.get(), 2)
                .inputItems(GTItems.BATTERY_HV_LITHIUM.get())
                .inputItems(dust, GTMaterials.Redstone, 2)
                .inputItems(plate, GTMaterials.Steel, 2)
                .inputItems(LunarSystems.SUPPLY_CARTRIDGE.get())
                .outputItems(LunarSystems.EVA_KIT.get())
                .EUt(hv).duration(600)
                .save(provider);

        assembler("eva_supply_cartridge")
                .inputItems(plate, GTMaterials.Steel, 2)
                .inputItems(Propulsion.SEAL.get())
                .inputItems(dust, GTMaterials.SodiumHydroxide, 2)
                .inputFluids(GTMaterials.Oxygen.getFluid(1000))
                .outputItems(LunarSystems.SUPPLY_CARTRIDGE.get())
                .EUt(hv).duration(200)
                .save(provider);

        assembler("eva_supply_cartridge_researched")
                .circuitMeta(21)
                .inputItems(plate, GTMaterials.Steel, 2)
                .inputItems(Propulsion.SEAL.get())
                .inputItems(dust, GTMaterials.SodiumHydroxide, 2)
                .inputFluids(GTMaterials.Oxygen.getFluid(1000))
                .notConsumable(LunarSystems.LUNAR_DATA.get())
                .outputItems(LunarSystems.SUPPLY_CARTRIDGE.get())
                .EUt(hv).duration(100)
                .save(provider);

        // Prepay the original 200 ticks at 480 EU/t. A separate cell preserves the sample proof.
        assembler("lunar_analysis_cell")
                .inputItems(new ItemStack(Items.PAPER))
                .notConsumable(Propulsion.ORBITAL_DATA.get())
                .circuitMeta(25)
                .outputItems(LunarSystems.ANALYSIS_CELL.get()).EUt(PropellantPackaging.LUNAR_ANALYSIS_EUT)
                .duration(PropellantPackaging.LUNAR_ANALYSIS_TICKS).save(provider);

        var lox = BuiltInRegistries.FLUID.getOptional(ResourceLocation.parse(PropellantPackaging.OXIDIZER)).orElseThrow();
        for (String fuelId : PropellantPackaging.CHEMICAL_FUELS) {
            var id = ResourceLocation.parse(fuelId);
            BuiltInRegistries.FLUID.getOptional(id).ifPresent(fluid ->
                    GTRecipeBuilder.of(ResourceLocation.fromNamespaceAndPath(LunarSystems.MODID, "lunar_fuel/" + id.getPath()),
                                    GTRecipeTypes.LARGE_CHEMICAL_RECIPES)
                            .inputItems(LunarSystems.LANDER.get())
                            .inputItems(LunarSystems.TRANSFER_STAGE.get())
                            .inputFluids(new FluidStack(fluid, PropellantPackaging.LUNAR_FUEL),
                                    new FluidStack(lox, PropellantPackaging.LUNAR_OXIDIZER),
                                    GTMaterials.Oxygen.getFluid(PropellantPackaging.LUNAR_OXYGEN))
                            .outputItems(LunarSystems.FUELED.get())
                            // Transfer commissioning 100 kEU plus the original 200 kEU cabin reserve.
                            .duration(PropellantPackaging.chargeDuration(
                                    PropellantPackaging.LUNAR_COMMISSIONING_EU + PropellantPackaging.LUNAR_CABIN_EU))
                            .EUt(PropellantPackaging.CHARGE_EUT).save(provider));
        }
    }
}
