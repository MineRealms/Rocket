package cn.minerealms.ImmersiveAstra.compat.industry;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.hv.HvContent;
import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration;
import cn.minerealms.ImmersiveAstra.station.StationBlocks;
import cn.minerealms.ImmersiveAstra.station.airlock.AirlockBlocks;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.List;
import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.GTValues.*;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.ring;

public final class AstraIndustryRecipes {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, IA.MODID);
    public static final RegistryObject<Item> PRESSURE_LAMINATE = component("pressure_laminate");
    public static final RegistryObject<Item> VACUUM_BAFFLE = component("vacuum_baffle");
    public static final RegistryObject<Item> CRYOGENIC_MANIFOLD = component("cryogenic_manifold");
    public static final RegistryObject<Item> LINEAR_DRIVE = component("linear_drive");
    public static final RegistryObject<Item> GUIDANCE_CARRIAGE = component("guidance_carriage");
    public static final RegistryObject<Item> ORBITAL_LOAD_RING = component("orbital_load_ring");
    public static final RegistryObject<Item> ORBITAL_THERMAL_PANEL = component("orbital_thermal_panel");

    private AstraIndustryRecipes() {}

    public static void init(IEventBus bus) {
        ITEMS.register(bus);
    }

    public static List<RegistryObject<Item>> components() {
        return List.of(PRESSURE_LAMINATE, VACUUM_BAFFLE, CRYOGENIC_MANIFOLD, LINEAR_DRIVE, GUIDANCE_CARRIAGE,
                ORBITAL_LOAD_RING, ORBITAL_THERMAL_PANEL);
    }

    /** LuV equipment always needs a researched line, including orbital controllers. */
    public static GTRecipeBuilder luvLine(ResourceLocation id, ItemStack sample, int duration) {
        return GTRecipeTypes.ASSEMBLY_LINE_RECIPES.recipeBuilder(id)
                .scannerResearch(sample)
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(576))
                .EUt(VA[LuV]).duration(duration);
    }

    private static Item expedition(String id) {
        return cn.minerealms.ImmersiveAstra.expedition.ExpeditionPlatform.item(id);
    }

    public static void register(Consumer<FinishedRecipe> provider) {
        PlanetaryRecipes.register(provider);
        PlanetGasRecipes.register(provider);
        // Transfer stages are reusable. A launch consumes sealed cells covering the return leg.
        recipe(GTRecipeTypes.ASSEMBLER_RECIPES, "ev/orbital_atlas", EV, 320)
                .inputItems(GTItems.SENSOR_EV.get()).inputItems(CustomTags.EV_CIRCUITS, 2)
                .inputItems(PRESSURE_LAMINATE.get(), 2).inputItems(plate, GTMaterials.Titanium, 4)
                .outputItems(expedition("orbital_atlas")).save(provider);
        recipe(GTRecipeTypes.ASSEMBLER_RECIPES, "iv/belt_pack", IV, 480)
                .inputItems(GTItems.ELECTRIC_PUMP_IV.get(), 2).inputItems(CustomTags.IV_CIRCUITS)
                .inputItems(plate, GTMaterials.TungstenSteel, 4).inputItems(VACUUM_BAFFLE.get())
                .outputItems(expedition("belt_pack")).save(provider);
        recipe(GTRecipeTypes.ASSEMBLER_RECIPES, "iv/argon_drive", IV, 840)
                .inputItems(GTItems.ELECTRIC_MOTOR_IV.get(), 2).inputItems(GTItems.SENSOR_IV.get())
                .inputItems(CustomTags.IV_CIRCUITS, 4).inputItems(VACUUM_BAFFLE.get(), 4)
                .inputItems(plate, GTMaterials.TungstenSteel, 12).inputItems(ORBITAL_LOAD_RING.get(), 2)
                .outputItems(expedition("argon_drive")).save(provider);
        recipe(GTRecipeTypes.ASSEMBLY_LINE_RECIPES, "luv/xenon_drive", LuV, 1400)
                .scannerResearch(expedition("argon_drive").getDefaultInstance())
                .inputItems(expedition("argon_drive")).inputItems(CRYOGENIC_MANIFOLD.get(), 4)
                .inputItems(GTItems.ELECTRIC_PUMP_LuV.get(), 4).inputItems(CustomTags.LuV_CIRCUITS, 6)
                .inputItems(plate, GTMaterials.NiobiumTitanium, 16)
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(1152))
                .inputFluids(GTMaterials.Polybenzimidazole.getFluid(576))
                .outputItems(expedition("xenon_drive")).save(provider);
        recipe(GTRecipeTypes.ASSEMBLY_LINE_RECIPES, "zpm/helium_drive", ZPM, 2100)
                .scannerResearch(expedition("xenon_drive").getDefaultInstance())
                .inputItems(expedition("xenon_drive")).inputItems(LINEAR_DRIVE.get(), 4)
                .inputItems(GTItems.SENSOR_ZPM.get(), 4).inputItems(CustomTags.ZPM_CIRCUITS, 8)
                .inputItems(plate, GTMaterials.NaquadahAlloy, 16)
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(2304))
                .inputFluids(GTMaterials.Lubricant.getFluid(4000))
                .outputItems(expedition("helium_drive")).save(provider);
        recipe(GTRecipeTypes.ASSEMBLER_RECIPES, "iv/argon_cell", IV, 120)
                .inputItems(plate, GTMaterials.Titanium, 2).inputFluids(GTMaterials.Argon.getFluid(4000))
                .outputItems(expedition("argon_cell"), 2).save(provider);
        recipe(GTRecipeTypes.ASSEMBLY_LINE_RECIPES, "luv/xenon_cell", LuV, 180)
                .scannerResearch(expedition("argon_cell").getDefaultInstance())
                .inputItems(PRESSURE_LAMINATE.get(), 2).inputItems(plate, GTMaterials.Titanium, 2)
                .inputItems(plate, GTMaterials.Polytetrafluoroethylene, 2)
                .inputItems(plate, GTMaterials.TungstenSteel, 2).inputFluids(GTMaterials.Xenon.getFluid(1000))
                .outputItems(expedition("xenon_cell"), 2).save(provider);
        recipe(GTRecipeTypes.ASSEMBLY_LINE_RECIPES, "zpm/helium_cell", ZPM, 240)
                .scannerResearch(expedition("xenon_cell").getDefaultInstance())
                .inputItems(PRESSURE_LAMINATE.get(), 2).inputItems(plate, GTMaterials.TungstenSteel, 2)
                .inputItems(plate, GTMaterials.Polybenzimidazole, 2)
                .inputItems(plate, GTMaterials.NiobiumTitanium, 2).inputFluids(GTMaterials.Helium3.getFluid(2000))
                .outputItems(expedition("helium_cell"), 2).save(provider);
        recipe(GTRecipeTypes.CENTRIFUGE_RECIPES, "iv/nickel_seam", IV, 240)
                .inputItems(expedition("nickel_seam"), 4)
                .outputItems(com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust, GTMaterials.Nickel, 2)
                .outputItems(com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust, GTMaterials.Iron, 4).save(provider);
        recipe(GTRecipeTypes.CENTRIFUGE_RECIPES, "iv/olivine_seam", IV, 180)
                .inputItems(expedition("olivine_seam"), 4)
                .outputItems(com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust, GTMaterials.Olivine, 4).save(provider);
        recipe(GTRecipeTypes.CENTRIFUGE_RECIPES, "iv/carbon_seam", IV, 160)
                .inputItems(expedition("carbon_seam"), 4)
                .outputItems(com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust, GTMaterials.Carbon, 4)
                .outputFluids(GTMaterials.Water.getFluid(1000)).save(provider);
        recipe(GTRecipeTypes.CENTRIFUGE_RECIPES, "iv/ice_seam", IV, 140)
                .inputItems(expedition("ice_seam"), 4)
                .outputFluids(GTMaterials.Water.getFluid(4000)).outputFluids(GTMaterials.Argon.getFluid(500)).save(provider);
        recipe(GTRecipeTypes.ASSEMBLY_LINE_RECIPES, "luv/phase_core", LuV, 500)
                .scannerResearch(expedition("survey_record").getDefaultInstance())
                .inputItems(plate, GTMaterials.Titanium, 2).inputItems(PRESSURE_LAMINATE.get())
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(144))
                .inputItems(expedition("resonant_seam"), 2).inputItems(expedition("survey_record"))
                .outputItems(expedition("phase_sample"), 2).save(provider);
        recipe(GTRecipeTypes.CENTRIFUGE_RECIPES, "iv/phase_xenon", IV, 400)
                .inputItems(expedition("phase_sample"))
                .outputFluids(GTMaterials.Xenon.getFluid(250)).save(provider);

        // MV assembly still saves both a rubber plate and 140 ticks per four seals.
        recipe(GTRecipeTypes.ASSEMBLER_RECIPES, "lv/seal", LV, 240)
                .circuitMeta(4)
                .inputItems(plate, GTMaterials.Rubber, 3)
                .inputItems(ring, GTMaterials.Steel)
                .outputItems(HvContent.SEAL.get(), 4).save(provider);

        recipe(GTRecipeTypes.FORMING_PRESS_RECIPES, "ev/pressure_laminate", EV, 320)
                .inputItems(HvContent.TANK_PANEL.get(), 2)
                .inputItems(plate, GTMaterials.Titanium, 4)
                .inputItems(plate, GTMaterials.Polytetrafluoroethylene, 2)
                .outputItems(PRESSURE_LAMINATE.get(), 4).save(provider);

        Item dural = optionalPlate(ResourceLocation.parse("gtca:dural"));
        if (dural != null) {
            recipe(GTRecipeTypes.FORMING_PRESS_RECIPES, "ev/pressure_laminate_dural", EV, 320)
                    .inputItems(dural, 4)
                    .inputItems(plate, GTMaterials.Titanium, 4)
                    .inputItems(plate, GTMaterials.Polytetrafluoroethylene, 2)
                    .outputItems(PRESSURE_LAMINATE.get(), 6).save(provider);
        }

        recipe(GTRecipeTypes.ASSEMBLER_RECIPES, "ev/airlock_frames", EV, 200)
                .inputItems(PRESSURE_LAMINATE.get(), 2)
                .inputItems(StationBlocks.CASING_ITEM.get(), 8)
                .inputItems(HvContent.SEAL.get(), 4)
                .outputItems(AirlockBlocks.FRAME_ITEM.get(), 16).save(provider);

        var resin = LunarIndustrialRecipes.fluid(ResourceLocation.fromNamespaceAndPath("pollution", "moonlight_resin"));
        if (resin != null) {
            recipe(GTRecipeTypes.ASSEMBLER_RECIPES, "ev/airlock_frames_moonlight", EV, 200)
                    .inputItems(PRESSURE_LAMINATE.get(), 2)
                    .inputItems(StationBlocks.CASING_ITEM.get(), 8)
                    .inputFluids(new FluidStack(resin, 500))
                    .outputItems(AirlockBlocks.FRAME_ITEM.get(), 16).save(provider);
        }

        recipe(GTRecipeTypes.ASSEMBLER_RECIPES, "luv/launch_complex", LuV, 1000)
                .inputItems(GTMachines.HULL[LuV])
                .inputItems(CustomTags.LuV_CIRCUITS, 2)
                .inputItems(PRESSURE_LAMINATE.get(), 16)
                .inputItems(GTItems.ELECTRIC_PISTON_LuV.get(), 2)
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(288))
                .outputItems(LaunchComplexRegistration.LAUNCH_COMPLEX).save(provider);

        recipe(GTRecipeTypes.ASSEMBLER_RECIPES, "luv/s50_kit", LuV, 1800)
                .inputItems(plate, GTMaterials.HSSE, 24)
                .inputItems(CustomTags.LuV_CIRCUITS, 4)
                .inputItems(GTItems.ELECTRIC_PUMP_LuV.asStack(4))
                .inputItems(PRESSURE_LAMINATE.get(), 16)
                .inputItems(ORBITAL_THERMAL_PANEL.get(), 8)
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(576))
                .outputItems(cn.minerealms.ImmersiveAstra.IA.LAUNCH_VEHICLE_KIT.get()).save(provider);

        baffle("iv/vacuum_baffle", 600)
                .inputItems(plate, GTMaterials.TungstenSteel, 4).save(provider);
        Item inconel = optionalItem("gtca", ResourceLocation.fromNamespaceAndPath("gtca", "inconel718_plate"));
        if (inconel != null) {
            baffle("iv/vacuum_baffle_inconel", 480).inputItems(new ItemStack(inconel, 4)).save(provider);
        }

        recipe(GTRecipeTypes.ASSEMBLER_RECIPES, "iv/bulk_station_casing", IV, 360)
                .inputItems(VACUUM_BAFFLE.get())
                .inputItems(plate, GTMaterials.Aluminium, 12)
                .inputItems(plate, GTMaterials.Steel, 4)
                .inputItems(StationBlocks.BLANKET.get(), 4)
                .inputItems(HvContent.SEAL.get(), 8)
                .outputItems(StationBlocks.CASING_ITEM.get(), 32).save(provider);

        luvLine(ResourceLocation.fromNamespaceAndPath(IA.MODID, "industry/luv/cryogenic_manifold"),
                new ItemStack(VACUUM_BAFFLE.get()), 1000)
                .inputItems(VACUUM_BAFFLE.get(), 2)
                .inputItems(GTItems.ELECTRIC_PUMP_LuV.get(), 2)
                .inputItems(plate, GTMaterials.NiobiumTitanium, 4)
                .inputFluids(GTMaterials.Polybenzimidazole.getFluid(576))
                .outputItems(CRYOGENIC_MANIFOLD.get(), 2).save(provider);

        recipe(GTRecipeTypes.ASSEMBLY_LINE_RECIPES, "zpm/linear_drive", ZPM, 1400)
                .scannerResearch(CRYOGENIC_MANIFOLD.get().getDefaultInstance())
                .inputItems(CRYOGENIC_MANIFOLD.get(), 2)
                .inputItems(GTItems.ELECTRIC_MOTOR_ZPM.get(), 2)
                .inputItems(GTItems.SENSOR_ZPM.get(), 2)
                .inputItems(plate, GTMaterials.NaquadahAlloy, 4)
                .inputItems(CustomTags.ZPM_CIRCUITS, 2)
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(576))
                .inputFluids(GTMaterials.Lubricant.getFluid(2000))
                .outputItems(LINEAR_DRIVE.get(), 2).save(provider);

        recipe(GTRecipeTypes.ASSEMBLY_LINE_RECIPES, "uv/guidance_carriage", UV, 2000)
                .stationResearch(r -> r.researchStack(LINEAR_DRIVE.get().getDefaultInstance()).CWUt(32).EUt(VA[ZPM]))
                .inputItems(LINEAR_DRIVE.get(), 2)
                .inputItems(GTItems.FIELD_GENERATOR_UV.get())
                .inputItems(plate, GTMaterials.NaquadahAlloy, 8)
                .inputItems(CustomTags.UV_CIRCUITS, 2)
                .inputFluids(GTMaterials.Polybenzimidazole.getFluid(576))
                .inputFluids(GTMaterials.Lubricant.getFluid(4000))
                .outputItems(GUIDANCE_CARRIAGE.get(), 2).save(provider);
    }

    private static GTRecipeBuilder baffle(String path, int duration) {
        return recipe(GTRecipeTypes.ASSEMBLER_RECIPES, path, IV, duration)
                .inputItems(PRESSURE_LAMINATE.get(), 4)
                .inputItems(plate, GTMaterials.Iridium, 2)
                .inputFluids(GTMaterials.Polybenzimidazole.getFluid(288))
                .outputItems(VACUUM_BAFFLE.get(), 4);
    }

    private static RegistryObject<Item> component(String name) {
        return ITEMS.register(name, () -> new Item(new Item.Properties()));
    }

    public static Item optionalItem(String modId, ResourceLocation id) {
        return ModList.get().isLoaded(modId) ? LunarIndustrialRecipes.item(id) : null;
    }

    public static Item optionalPlate(ResourceLocation materialId) {
        if (!ModList.get().isLoaded(materialId.getNamespace())) return null;
        var material = GTCEuAPI.materialManager.getMaterial(materialId.toString());
        if (material == null) return null;
        var stack = ChemicalHelper.get(plate, material);
        return stack.isEmpty() ? null : stack.getItem();
    }

    private static GTRecipeBuilder recipe(GTRecipeType type, String path, int tier, int duration) {
        return type.recipeBuilder(ResourceLocation.fromNamespaceAndPath(IA.MODID, "industry/" + path))
                .EUt(VA[tier]).duration(duration);
    }
}
