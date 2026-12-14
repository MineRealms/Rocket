package cn.minerealms.ImmersiveAstra.propulsion;

import cn.minerealms.ImmersiveAstra.hv.HvPropulsion;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.recipe.builder.GTRecipeBuilder;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;

import static com.gregtechceu.gtceu.api.tag.TagPrefix.dust;
import static com.gregtechceu.gtceu.api.tag.TagPrefix.ingot;
import static com.gregtechceu.gtceu.api.tag.TagPrefix.plate;
import static com.gregtechceu.gtceu.api.tag.TagPrefix.ring;

/** HV component recipes plus the ground-test and fill operations for portable flight kits. */
final class FlightRecipes {
    private FlightRecipes() {}

    static void register(RecipeOutput provider) {
        heavyRecipes(provider);
        int hv = GTValues.VA[GTValues.HV];
        loading(provider);
        assembler("docking_collar")
                .inputItems(plate, GTMaterials.Steel, 4)
                .inputItems(plate, GTMaterials.StainlessSteel, 2)
                .inputItems(ring, GTMaterials.Steel, 2)
                .inputItems(Propulsion.SEAL.get(), 4)
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get())
                .inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get())
                .outputItems(Propulsion.DOCKING_COLLAR.get())
                .EUt(hv).duration(500)
                .save(provider);

        assembler("hv_thermal_shield")
                .circuitMeta(20)
                .inputItems(dust, GTMaterials.Carbon, 6)
                .inputItems(plate, GTMaterials.Steel, 2)
                .inputItems(plate, GTMaterials.StainlessSteel, 2)
                .inputItems(Propulsion.SEAL.get(), 2)
                .inputItems(plate, GTMaterials.Copper, 2)
                .outputItems(Propulsion.THERMAL_SHIELD.get())
                .EUt(hv).duration(700)
                .save(provider);

        assembler("c20_stage1")
                .inputItems(plate, GTMaterials.Steel, 6)
                .inputItems(plate, GTMaterials.Aluminium, 4)
                .inputItems(Propulsion.TANK_PANEL.get(), 4)
                .inputItems(Propulsion.SEAL.get(), 4)
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get())
                .inputItems(ingot, GTMaterials.Aluminium, 2)
                .outputItems(Propulsion.C20_STAGE1.get())
                .EUt(hv).duration(800)
                .save(provider);

        assembler("c20_stage2")
                .inputItems(plate, GTMaterials.Aluminium, 6)
                .inputItems(plate, GTMaterials.StainlessSteel, 2)
                .inputItems(Propulsion.TANK_PANEL.get(), 4)
                .inputItems(Propulsion.SEAL.get(), 4)
                .inputItems(GTItems.ELECTRIC_PUMP_HV.get())
                .inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get(), 2)
                .outputItems(Propulsion.C20_STAGE2.get())
                .EUt(hv).duration(800)
                .save(provider);

        assembler("c20_escape")
                .inputItems(plate, GTMaterials.Steel, 2)
                .inputItems(plate, GTMaterials.Rubber, 2)
                .inputItems(Propulsion.SEAL.get(), 4)
                .inputItems(new ItemStack(Items.GLASS))
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get())
                .inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get())
                .outputItems(Propulsion.C20_ESCAPE.get())
                .EUt(hv).duration(600)
                .save(provider);

        assembler("c20_capsule")
                .inputItems(Propulsion.THERMAL_SHIELD.get())
                .inputItems(cn.minerealms.ImmersiveAstra.crew.CrewSystems.LIFE_SUPPORT.get())
                .inputItems(Propulsion.DOCKING_COLLAR.get())
                .inputItems(plate, GTMaterials.StainlessSteel, 4)
                .inputItems(plate, GTMaterials.Copper, 2)
                .inputItems(dust, GTMaterials.Redstone, 2)
                .outputItems(Propulsion.C20_CAPSULE.get())
                .EUt(hv).duration(900)
                .save(provider);

        assembler("c20_service")
                .inputItems(GTItems.ELECTRIC_PUMP_HV.get())
                .inputItems(GTItems.BATTERY_HV_LITHIUM.get(), 2)
                .inputItems(Propulsion.TANK_PANEL.get(), 4)
                .inputItems(Propulsion.SEAL.get(), 4)
                .inputItems(plate, GTMaterials.Aluminium, 4)
                .inputItems(GTItems.ELECTRONIC_CIRCUIT_MV.get(), 2)
                .outputItems(Propulsion.C20_SERVICE.get())
                .EUt(hv).duration(750)
                .save(provider);

        assembler("c20_kit")
                .inputItems(Propulsion.C20_STAGE1.get())
                .inputItems(Propulsion.C20_STAGE2.get())
                .inputItems(Propulsion.C20_CAPSULE.get())
                .inputItems(Propulsion.C20_SERVICE.get())
                .inputItems(Propulsion.C20_ESCAPE.get())
                .notConsumable(Propulsion.ORBITAL_DATA.get())
                .outputItems(Propulsion.C20_KIT.get())
                .EUt(hv).duration(1000)
                .save(provider);
        assembler("pv_cell")
                .inputItems(GTItems.SILICON_WAFER.get())
                .inputItems(plate, GTMaterials.Copper)
                .inputItems(com.gregtechceu.gtceu.api.tag.TagPrefix.wireFine, GTMaterials.Silver, 2)
                .inputItems(new ItemStack(Items.GLASS, 2))
                .outputItems(Propulsion.PV_CELL.get(), 2)
                .EUt(hv).duration(300)
                .save(provider);

        assembler("p01_engine")
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get())
                .inputItems(plate, GTMaterials.Steel, 4)
                .inputItems(ingot, GTMaterials.Aluminium, 2)
                .inputItems(ring, GTMaterials.Copper, 2)
                .outputItems(Propulsion.P01_ENGINE.get())
                .EUt(hv).duration(500)
                .save(provider);

        assembler("p01_tank")
                .inputItems(Propulsion.TANK_PANEL.get(), 4)
                .inputItems(Propulsion.SEAL.get(), 4)
                .inputItems(GTItems.ELECTRIC_PUMP_HV.get())
                .inputItems(plate, GTMaterials.Aluminium, 2)
                .outputItems(Propulsion.P01_TANK.get())
                .EUt(hv).duration(500)
                .save(provider);

        assembler("p01_avionics")
                .inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get(), 2)
                .inputItems(GTItems.ELECTRONIC_CIRCUIT_MV.get(), 2)
                .inputItems(plate, GTMaterials.Copper, 2)
                .inputItems(dust, GTMaterials.Redstone, 2)
                .outputItems(Propulsion.P01_AVIONICS.get())
                .EUt(hv).duration(450)
                .save(provider);

        assembler("p01_recovery")
                .inputItems(Propulsion.SEAL.get(), 4)
                .inputItems(plate, GTMaterials.Steel, 2)
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get())
                .inputItems(ingot, GTMaterials.Aluminium, 2)
                .outputItems(Propulsion.P01_RECOVERY.get())
                .EUt(hv).duration(450)
                .save(provider);

        assembler("ground_article")
                .circuitMeta(22)
                .inputItems(plate, GTMaterials.Steel, 6)
                .inputItems(plate, GTMaterials.Aluminium, 4)
                .inputItems(Propulsion.SEAL.get(), 4)
                .inputItems(GTItems.BATTERY_HV_LITHIUM.get())
                .inputItems(GTItems.ELECTRONIC_CIRCUIT_MV.get(), 2)
                .outputItems(Propulsion.GROUND_ARTICLE.get())
                .EUt(hv).duration(800)
                .save(provider);

        assembler("p01_kit")
                .inputItems(Propulsion.P01_ENGINE.get())
                .inputItems(Propulsion.P01_TANK.get())
                .inputItems(Propulsion.P01_AVIONICS.get())
                .inputItems(Propulsion.P01_RECOVERY.get())
                .notConsumable(Propulsion.GROUND_CERTIFICATE.get())
                .outputItems(Propulsion.P01_KIT.get())
                .EUt(hv).duration(700)
                .save(provider);

        assembler("l10_stage1")
                .inputItems(plate, GTMaterials.Steel, 4)
                .inputItems(Propulsion.TANK_PANEL.get(), 4)
                .inputItems(Propulsion.SEAL.get(), 2)
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get())
                .outputItems(Propulsion.L10_STAGE1.get())
                .EUt(hv).duration(700)
                .save(provider);

        assembler("l10_stage2")
                .inputItems(plate, GTMaterials.Aluminium, 4)
                .inputItems(Propulsion.TANK_PANEL.get(), 4)
                .inputItems(Propulsion.SEAL.get(), 2)
                .inputItems(GTItems.ELECTRIC_PUMP_HV.get())
                .inputItems(GTItems.BATTERY_HV_LITHIUM.get())
                .outputItems(Propulsion.L10_STAGE2.get())
                .EUt(hv).duration(700)
                .save(provider);

        assembler("l10_payload")
                .inputItems(GTItems.PROCESSOR_ASSEMBLY_HV.get())
                .inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get(), 2)
                .inputItems(GTItems.TOOL_DATA_STICK.get())
                .inputItems(plate, GTMaterials.Copper, 2)
                .inputItems(GTItems.ELECTRONIC_CIRCUIT_MV.get(), 2)
                .outputItems(Propulsion.L10_PAYLOAD.get())
                .EUt(hv).duration(600)
                .save(provider);

        assembler("l10_kit")
                .inputItems(Propulsion.L10_STAGE1.get())
                .inputItems(Propulsion.L10_STAGE2.get())
                .inputItems(Propulsion.L10_PAYLOAD.get())
                .inputItems(Propulsion.GUIDANCE_DATA.get())
                .outputItems(Propulsion.L10_KIT.get())
                .EUt(hv).duration(900)
                .save(provider);
    }

    public static void heavyRecipes(RecipeOutput provider) {
        int voltage = GTValues.VA[GTValues.IV];
        assembler("heavy_launch_pad")
                .inputItems(com.gregtechceu.gtceu.data.machine.GTMachines.HULL[GTValues.IV])
                .inputItems(com.gregtechceu.gtceu.data.tag.CustomTags.IV_CIRCUITS, 4)
                .inputItems(GTItems.ROBOT_ARM_IV.get(), 4)
                .inputItems(plate, GTMaterials.TungstenSteel, 16)
                .outputItems(cn.minerealms.ImmersiveAstra.ground.GroundSystems.LP3.get().asItem()).EUt(voltage).duration(1200).save(provider);
        assembler("h40_booster")
                .inputItems(Propulsion.L10_STAGE1.get(), 3)
                .inputItems(plate, GTMaterials.TungstenSteel, 32)
                .inputItems(cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 16)
                .outputItems(Propulsion.H40_STAGE1.get()).EUt(voltage).duration(1800).save(provider);
        assembler("h40_upper_stage")
                .inputItems(Propulsion.L10_STAGE2.get(), 2)
                .inputItems(GTItems.ELECTRIC_PUMP_IV.get(), 4)
                .inputItems(cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes.VACUUM_BAFFLE.get(), 8)
                .outputItems(Propulsion.H40_STAGE2.get()).EUt(voltage).duration(1500).save(provider);
        assembler("h40_capsule")
                .inputItems(Propulsion.C20_CAPSULE.get())
                .inputItems(Propulsion.THERMAL_SHIELD.get(), 4)
                .inputItems(cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 12)
                .outputItems(Propulsion.H40_CAPSULE.get()).EUt(voltage).duration(1000).save(provider);
        assembler("h40_refurbish_capsule")
                .inputItems(Propulsion.H40_RECOVERED.get())
                .inputItems(Propulsion.THERMAL_SHIELD.get(), 2)
                .inputItems(Propulsion.SEAL.get(), 8)
                .outputItems(Propulsion.H40_CAPSULE.get()).EUt(voltage).duration(720).save(provider);
        assembler("h40_kit")
                .inputItems(Propulsion.H40_STAGE1.get())
                .inputItems(Propulsion.H40_STAGE2.get())
                .inputItems(Propulsion.H40_CAPSULE.get())
                .inputItems(com.gregtechceu.gtceu.data.tag.CustomTags.IV_CIRCUITS, 4)
                .outputItems(Propulsion.H40_KIT.get()).EUt(voltage).duration(1800).save(provider);
    }

    private static GTRecipeBuilder assembler(String path) {
        return GTRecipeBuilder.of(id(path), GTRecipeTypes.ASSEMBLER_RECIPES);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("immersiveastra", "hv/" + path);
    }

    private static void loading(RecipeOutput output) {
        // Preserve the original telemetry station's 200 ticks at 480 EU/t.
        GTRecipeBuilder.of(id("guidance_analysis"), GTRecipeTypes.LASER_ENGRAVER_RECIPES)
                .inputItems(Propulsion.FLIGHT_DATA.get()).outputItems(Propulsion.GUIDANCE_DATA.get())
                .duration(200).EUt(480).save(output);
        // Never substitute gaseous oxygen for the oxidizer.
        Fluid oxygen = BuiltInRegistries.FLUID.getOptional(ResourceLocation.parse("gtceu:liquid_oxygen")).orElseThrow();
        for (String name : new String[]{"light_fuel", "kerosene", "rp_1_rocket_fuel"}) {
            var fuel = BuiltInRegistries.FLUID.getOptional(ResourceLocation.parse("gtceu:" + name));
            if (fuel.isEmpty()) continue;
            // First 200 ticks under pressure and 200 ticks at 1 mB/t fuel, 2 mB/t oxygen.
            GTRecipeBuilder.of(id("static_fire/" + name), GTRecipeTypes.LARGE_CHEMICAL_RECIPES)
                    .inputItems(Propulsion.GROUND_ARTICLE.get())
                    .inputFluids(new FluidStack(fuel.get(), 200), new FluidStack(oxygen, 400))
                    .outputItems(Propulsion.GROUND_CERTIFICATE.get()).duration(400).EUt(250).save(output);
            fill(output, name, HvVehicle.H40, HvPropulsion.CHEMICAL, fuel.get(), oxygen, null);
            fill(output, name, HvVehicle.C20, HvPropulsion.CHEMICAL, fuel.get(), oxygen, null);
            fill(output, name, HvVehicle.P01, HvPropulsion.CHEMICAL, fuel.get(), oxygen, null);
            fill(output, name, HvVehicle.L10, HvPropulsion.CHEMICAL, fuel.get(), oxygen, null);
        }
        if (Propulsion.enabled(true)) {
            fill(output, "thaumic_ev", HvVehicle.L10, HvPropulsion.THAUMIC_EV_V1,
                    Propulsion.thaumicFuel(), oxygen, Propulsion.THAUMIC_EV.get());
            fill(output, "thaumic_iv", HvVehicle.L10, HvPropulsion.THAUMIC_IV_V1,
                    Propulsion.thaumicFuel(), oxygen, Propulsion.THAUMIC_IV.get());
        }
        if (Propulsion.enabled(false)) {
            fill(output, "starlight_ev", HvVehicle.L10, HvPropulsion.STARLIGHT_EV_V1,
                    Propulsion.starlightFuel(), oxygen, Propulsion.STARLIGHT_EV.get());
            fill(output, "starlight_iv", HvVehicle.L10, HvPropulsion.STARLIGHT_IV_V1,
                    Propulsion.starlightFuel(), oxygen, Propulsion.STARLIGHT_IV.get());
        }
    }

    private static void fill(RecipeOutput output, String route, HvVehicle vehicle, HvPropulsion profile,
                             Fluid fuel, Fluid oxygen, Item engine) {
        String path = vehicle.name().toLowerCase(java.util.Locale.ROOT) + "/";
        var recipe = GTRecipeBuilder.of(id("fuel/" + path + route), GTRecipeTypes.LARGE_CHEMICAL_RECIPES)
                .inputItems(switch (vehicle) {
                    case P01 -> Propulsion.P01_KIT.get();
                    case L10 -> Propulsion.L10_KIT.get();
                    case C20 -> Propulsion.C20_KIT.get();
                    case H40 -> Propulsion.H40_KIT.get();
                })
                .inputFluids(new FluidStack(fuel, profile.fuelMb(vehicle)));
        int oxidizer = profile.oxygenMb(vehicle);
        if (oxidizer > 0) recipe.inputFluids(new FluidStack(oxygen, oxidizer));
        if (engine != null) {
            // The old LP-1 only accepted arcane upgrades after the first orbital mission.
            recipe.inputItems(engine).notConsumable(Propulsion.ORBITAL_DATA.get());
        }
        final int rate = 400;
        if (vehicle.batteryEu % rate != 0) throw new IllegalArgumentException("Inexact battery budget " + vehicle);
        recipe.outputItems(Propulsion.flightKit(vehicle, profile))
                .duration(Math.toIntExact(vehicle.batteryEu / rate)).EUt(rate).save(output);
    }
}
