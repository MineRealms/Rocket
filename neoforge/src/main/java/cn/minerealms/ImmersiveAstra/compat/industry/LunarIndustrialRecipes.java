package cn.minerealms.ImmersiveAstra.compat.industry;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import cn.minerealms.ImmersiveAstra.lunar.LunarSystems;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import com.gregtechceu.gtceu.common.recipe.builder.GTRecipeBuilder;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.fml.ModList;
import net.minecraft.core.registries.BuiltInRegistries;


import static com.gregtechceu.gtceu.api.tag.TagPrefix.dust;
import static com.gregtechceu.gtceu.api.tag.TagPrefix.plate;
import static com.gregtechceu.gtceu.api.tag.TagPrefix.ring;

/**
 * Optional GTCA / GTNN manufacturing alternatives for HV lunar hardware (docs/30, docs/31).
 *
 * <p>Every external input is resolved through a checked registry ID; a recipe whose
 * inputs are not all present is skipped as a whole, so no null, air or empty fluid reaches a GT
 * builder. No GTCA/GTNN class is referenced. Outputs are only existing hardware; mission items
 * (samples, data, certificates) are never produced. All recipes run in the HV assembler
 * (max 9 item inputs, 1 fluid input in GTM 7.5.3) and need no EV/IV component.
 */
public final class LunarIndustrialRecipes {
    /** GTCA Dural (Al9Cu2MgMn): MV mixer, HV EBF at 2800 K. */
    static final ResourceLocation GTCA_DURAL_PLATE = id("gtca", "dural_plate");
    static final ResourceLocation GTCA_DURAL_FRAME = id("gtca", "dural_frame");
    /** GTCA diisononyl phthalate plasticizer: LV/MV chemical reactor chain from octane and o-xylene. */
    static final ResourceLocation GTCA_DINP = id("gtca", "diisononyl_phthalate");
    /** GTNN overworld ore materials, registered under the gtceu namespace. */
    static final ResourceLocation GTNN_KAOLINITE_DUST = id("gtceu", "kaolinite_dust");
    static final ResourceLocation GTNN_WOLLASTONITE_DUST = id("gtceu", "wollastonite_dust");

    private LunarIndustrialRecipes() {}

    public static void register(RecipeOutput provider) {
        int hv = GTValues.VA[GTValues.HV];
        Item duralPlate = item(GTCA_DURAL_PLATE);
        Item duralFrame = item(GTCA_DURAL_FRAME);
        Fluid dinp = fluid(GTCA_DINP);
        Item kaolinite = ModList.get().isLoaded("gtnn") ? item(GTNN_KAOLINITE_DUST) : null;
        Item wollastonite = item(GTNN_WOLLASTONITE_DUST);

        if (duralPlate != null) {
            // Base: 4 steel + 2 stainless plates, 500 t. Dural hull ring is lighter and faster.
            assembler("gtca", "docking_collar_dural")
                    .inputItems(new ItemStack(duralPlate, 4))
                    .inputItems(plate, GTMaterials.StainlessSteel, 2)
                    .inputItems(ring, GTMaterials.Steel, 2)
                    .inputItems(Propulsion.SEAL.get(), 4)
                    .inputItems(GTItems.ELECTRIC_MOTOR_HV.get())
                    .inputItems(GTItems.INTEGRATED_CIRCUIT_HV.get())
                    .outputItems(Propulsion.DOCKING_COLLAR.get())
                    .EUt(hv).duration(450)
                    .save(provider);

        }

        if (duralFrame != null) {
            // Use a framed undercarriage so it is distinct from the plate-based transfer stage.
            assembler("gtca", "lunar_lander_dural")
                    .inputItems(new ItemStack(duralFrame, 2))
                    .inputItems(plate, GTMaterials.Aluminium, 4)
                    .inputItems(Propulsion.TANK_PANEL.get(), 4)
                    .inputItems(GTItems.ELECTRIC_PUMP_HV.get())
                    .inputItems(GTItems.ELECTRIC_MOTOR_HV.get())
                    .inputItems(GTItems.SENSOR_HV.get())
                    .inputItems(Propulsion.P01_AVIONICS.get())
                    .outputItems(LunarSystems.LANDER.get())
                    .EUt(hv).duration(800)
                    .save(provider);
        }

        if (duralPlate != null && duralFrame != null) {
            // Base: 4 steel + 4 aluminium plates -> 4 frames, 450 t. Same yield, shorter time.
            assembler("gtca", "s0_station_frame_dural")
                    .inputItems(new ItemStack(duralFrame, 1))
                    .inputItems(new ItemStack(duralPlate, 4))
                    .inputItems(Propulsion.SEAL.get(), 2)
                    .inputItems(ring, GTMaterials.Steel, 2)
                    .outputItems(BuiltInRegistries.ITEM.getOptional(id(Astra.MOD_ID, "s0_station_frame")).orElseThrow(), 4)
                    .EUt(hv).duration(360)
                    .save(provider);
        }

        if (dinp != null) {
            // Base hv_seal: 2 rubber plates + steel ring -> 4 seals (MV). Plasticized rubber halves rubber use.
            assembler("gtca", "hv_seal_plasticized")
                    .inputItems(plate, GTMaterials.Rubber, 1)
                    .inputItems(ring, GTMaterials.Steel, 1)
                    .inputFluids(new FluidStack(dinp, 144))
                    .outputItems(Propulsion.SEAL.get(), 4)
                    .EUt(hv).duration(120)
                    .save(provider);

            // Base: 4 rubber plates, 600 t. Plasticized suit layers use 2 rubber plates plus DINP.
            assembler("gtca", "hv_eva_kit_plasticized")
                    .inputItems(plate, GTMaterials.Rubber, 2)
                    .inputItems(new ItemStack(Items.GLASS))
                    .inputItems(Propulsion.SEAL.get(), 2)
                    .inputItems(GTItems.BATTERY_HV_LITHIUM.get())
                    .inputItems(dust, GTMaterials.Redstone, 2)
                    .inputItems(plate, GTMaterials.Steel, 2)
                    .inputItems(LunarSystems.SUPPLY_CARTRIDGE.get())
                    .inputFluids(new FluidStack(dinp, 500))
                    .outputItems(LunarSystems.EVA_KIT.get())
                    .EUt(hv).duration(600)
                    .save(provider);
        }

        if (kaolinite != null && wollastonite != null) {
            // Base: 6 carbon dust, 700 t. Kaolinite/wollastonite ceramic tiles replace the carbon layer.
            assembler("gtnn", "hv_thermal_shield_ceramic")
                    .inputItems(new ItemStack(kaolinite, 4))
                    .inputItems(new ItemStack(wollastonite, 2))
                    .inputItems(plate, GTMaterials.Steel, 2)
                    .inputItems(plate, GTMaterials.StainlessSteel, 2)
                    .inputItems(Propulsion.SEAL.get(), 2)
                    .inputItems(plate, GTMaterials.Copper, 2)
                    .outputItems(Propulsion.THERMAL_SHIELD.get())
                    .EUt(hv).duration(600)
                    .save(provider);
        }

        if (duralPlate != null && kaolinite != null && wollastonite != null) {
            // Joint GTCA+GTNN: two shields per run. Per shield it still consumes 4 kaolinite,
            // 2 wollastonite, 2 seals and 2 copper plates, and trades 2 steel + 2 stainless
            // plates for 1 Dural plate; 900 t for two instead of 1200 t on the ceramic route.
            assembler("gtca_gtnn", "hv_thermal_shield_dural_ceramic")
                    .inputItems(new ItemStack(duralPlate, 2))
                    .inputItems(new ItemStack(kaolinite, 8))
                    .inputItems(new ItemStack(wollastonite, 4))
                    .inputItems(Propulsion.SEAL.get(), 4)
                    .inputItems(plate, GTMaterials.Copper, 4)
                    .outputItems(Propulsion.THERMAL_SHIELD.get(), 2)
                    .EUt(hv).duration(900)
                    .save(provider);
        }
    }

    /** Returns the registered item, or null if the ID is absent or resolves to air. */
    static Item item(ResourceLocation id) {
        if (!ModList.get().isLoaded(id.getNamespace()) || !BuiltInRegistries.ITEM.containsKey(id)) return null;
        Item item = BuiltInRegistries.ITEM.get(id);
        return item == null || item == Items.AIR ? null : item;
    }

    /** Returns the registered source fluid, or null if the ID is absent or resolves to empty. */
    static Fluid fluid(ResourceLocation id) {
        if (!ModList.get().isLoaded(id.getNamespace()) || !BuiltInRegistries.FLUID.containsKey(id)) return null;
        Fluid fluid = BuiltInRegistries.FLUID.get(id);
        return fluid == null || fluid == Fluids.EMPTY ? null : fluid;
    }

    private static ResourceLocation id(String namespace, String path) {
        return ResourceLocation.fromNamespaceAndPath(namespace, path);
    }

    private static GTRecipeBuilder assembler(String provider, String name) {
        return GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(
                id(Astra.MOD_ID, "lunar_industrial/" + provider + "/" + name));
    }
}
