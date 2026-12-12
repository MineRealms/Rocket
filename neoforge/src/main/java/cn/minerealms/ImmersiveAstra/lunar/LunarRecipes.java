package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.recipe.builder.GTRecipeBuilder;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.fluids.FluidStack;

import static com.gregtechceu.gtceu.api.tag.TagPrefix.dust;
import static com.gregtechceu.gtceu.api.tag.TagPrefix.plate;

final class LunarRecipes {
    private static GTRecipeBuilder assembler(String name) {
        return GTRecipeBuilder.of(ResourceLocation.fromNamespaceAndPath(LunarSystems.MODID, name),
                GTRecipeTypes.ASSEMBLER_RECIPES);
    }

    static void register(RecipeOutput provider) {
        int hv = GTValues.VA[GTValues.HV];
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
                .outputItems(LunarSystems.ANALYSIS_CELL.get()).EUt(hv).duration(200).save(provider);

        var lox = BuiltInRegistries.FLUID.getOptional(ResourceLocation.parse("gtceu:liquid_oxygen")).orElseThrow();
        for (String fuel : new String[]{"light_fuel", "kerosene", "rp_1_rocket_fuel"}) {
            BuiltInRegistries.FLUID.getOptional(ResourceLocation.parse("gtceu:" + fuel)).ifPresent(fluid ->
                    GTRecipeBuilder.of(ResourceLocation.fromNamespaceAndPath(LunarSystems.MODID, "lunar_fuel/" + fuel),
                                    GTRecipeTypes.LARGE_CHEMICAL_RECIPES)
                            .inputItems(LunarSystems.LANDER.get())
                            .inputItems(LunarSystems.TRANSFER_STAGE.get())
                            .inputFluids(new FluidStack(fluid, 1600), new FluidStack(lox, 2880),
                                    GTMaterials.Oxygen.getFluid(900))
                            .outputItems(LunarSystems.FUELED.get())
                            // Transfer commissioning 100 kEU plus the original 200 kEU cabin reserve.
                            .duration(750).EUt(400).save(provider));
        }
    }
}
