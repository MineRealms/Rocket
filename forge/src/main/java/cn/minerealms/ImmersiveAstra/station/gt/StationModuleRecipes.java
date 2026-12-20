package cn.minerealms.ImmersiveAstra.station.gt;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes;
import cn.minerealms.ImmersiveAstra.hv.HvContent;
import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration;
import cn.minerealms.ImmersiveAstra.station.StationBlocks;
import cn.minerealms.ImmersiveAstra.station.StationEquipment;
import cn.minerealms.ImmersiveAstra.station.StationModule;
import cn.minerealms.ImmersiveAstra.station.StationModules;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.tterrag.registrate.util.entry.ItemEntry;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;
import static cn.minerealms.ImmersiveAstra.station.StationModule.*;

public final class StationModuleRecipes {
    public static final String REQUIRES_GRAVITY = "immersiveastra:requires_gravity";
    private static ItemEntry<Item> mount;
    private static ItemEntry<Item> rail;
    private static ItemEntry<Item> substrate;

    private StationModuleRecipes() {}

    public static void init() {
        mount = component("orbital_mount", "Orbital Mount");
        rail = component("orbital_calibrated_rail", "Calibrated Orbital Rail");
        substrate = component("orbital_microgravity_substrate", "Microgravity Substrate");
    }

    public static void register(Consumer<FinishedRecipe> provider) {
        GTRecipeTypes.ASSEMBLY_LINE_RECIPES.recipeBuilder(StationEquipment.PRECISION_FEED.getId())
                .inputItems(AstraIndustryRecipes.CRYOGENIC_MANIFOLD.get(), 2)
                .inputItems(GTItems.ELECTRIC_MOTOR_ZPM.get(), 2).inputItems(GTItems.SENSOR_ZPM.get(), 2)
                .inputItems(CustomTags.ZPM_CIRCUITS, 2).inputFluids(GTMaterials.SolderingAlloy.getFluid(576))
                .outputItems(StationEquipment.PRECISION_FEED.get()).duration(1400).EUt(GTValues.VA[GTValues.ZPM]).save(provider);
        GTRecipeTypes.ASSEMBLY_LINE_RECIPES.recipeBuilder(StationEquipment.LAMINATED_MATRIX.getId())
                .scannerResearch(rail.asStack()).inputItems(plate, GTMaterials.NiobiumTitanium, 4)
                .inputItems(rail.get(), 2).inputFluids(GTMaterials.Polybenzimidazole.getFluid(576))
                .outputItems(StationEquipment.LAMINATED_MATRIX.get()).duration(700).EUt(GTValues.VA[GTValues.LuV]).save(provider);
        controller(HV_WORKSHOP, 11).inputItems(StationBlocks.CASING_ITEM.get(), 4)
                .inputItems(CustomTags.HV_CIRCUITS, 2).save(provider);
        controller(EV_WORKSHOP, 12).inputItems(StationModules.machine(HV_WORKSHOP))
                .inputItems(AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 4).save(provider);
        controller(ASSEMBLY, 13).inputItems(AstraIndustryRecipes.VACUUM_BAFFLE.get(), 4)
                .inputItems(GTItems.ROBOT_ARM_IV.get(), 2).save(provider);
        controller(GRAVITY, 14).inputItems(mount.get(), 2)
                .inputItems(GTItems.FIELD_GENERATOR_IV.get()).save(provider);
        controller(VACUUM, 15).inputItems(mount.get(), 2)
                .inputItems(AstraIndustryRecipes.CRYOGENIC_MANIFOLD.get()).save(provider);
        controller(MATERIALS, 16).inputItems(rail.get(), 2)
                .inputItems(AstraIndustryRecipes.CRYOGENIC_MANIFOLD.get(), 2).save(provider);
        controller(CLEANROOM, 17).inputItems(substrate.get(), 2)
                .inputItems(GTItems.ELECTRIC_PUMP_ZPM.get()).save(provider);
        controller(PRECISION, 18).inputItems(rail.get(), 2).inputItems(substrate.get(), 2)
                .inputItems(GTItems.ROBOT_ARM_ZPM.get(), 2).save(provider);
        controller(SMELTERY, 19).inputItems(AstraIndustryRecipes.ORBITAL_LOAD_RING.get(), 2)
                .inputItems(AstraIndustryRecipes.ORBITAL_THERMAL_PANEL.get(), 4)
                .inputItems(GTItems.ELECTRIC_PUMP_IV.get(), 2).save(provider);
        controller(GRAVITY_CONTROL, 20).inputItems(StationModules.machine(GRAVITY))
                .inputItems(GTItems.FIELD_GENERATOR_LuV.get())
                .inputItems(AstraIndustryRecipes.CRYOGENIC_MANIFOLD.get()).save(provider);
        StationEngineeringRecipes.register(provider);

        craft(StationModules.recipes(ASSEMBLY), "mount", ASSEMBLY, 300)
                .circuitMeta(1).inputItems(plate, GTMaterials.TungstenSteel, 4)
                .inputItems(AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 2)
                .outputItems(mount.get(), 4).save(provider);
        craft(StationModules.recipes(ASSEMBLY), "calibrated_rail", ASSEMBLY, 480)
                .addData(REQUIRES_GRAVITY, true)
                .inputItems(mount.get(), 2).inputItems(plate, GTMaterials.Titanium, 4)
                .outputItems(rail.get(), 4).save(provider);
        loadRing("load_ring", 600).inputItems(plate, GTMaterials.Titanium, 4).save(provider);
        var inconel = AstraIndustryRecipes.optionalPlate(ResourceLocation.parse("gtca:inconel_690"));
        if (inconel != null) {
            loadRing("load_ring_inconel_690", 480).inputItems(inconel, 4).save(provider);
        }

        thermalPanel("thermal_panel", 460).inputItems(plate, GTMaterials.Aluminium, 4).save(provider);
        var kaolinite = AstraIndustryRecipes.optionalItem("gtnn", ResourceLocation.parse("gtceu:kaolinite_dust"));
        var wollastonite = AstraIndustryRecipes.optionalItem("gtnn", ResourceLocation.parse("gtceu:wollastonite_dust"));
        if (kaolinite != null && wollastonite != null) {
            thermalPanel("thermal_panel_ceramic", 380)
                    .inputItems(kaolinite, 4).inputItems(wollastonite, 2).save(provider);
        }
        craft(StationModules.recipes(ASSEMBLY), "bulkhead_batch", ASSEMBLY, 320)
                .inputItems(AstraIndustryRecipes.ORBITAL_LOAD_RING.get())
                .inputItems(StationBlocks.CASING_ITEM.get(), 4)
                .inputItems(plate, GTMaterials.Rubber, 4)
                .outputItems(StationBlocks.BULKHEAD_ITEM.get(), 8).save(provider);
        craft(StationModules.recipes(MATERIALS), "vacuum_baffles", MATERIALS, 600)
                .inputItems(AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 4)
                .inputItems(plate, GTMaterials.TungstenSteel, 4).inputItems(plate, GTMaterials.Iridium, 2)
                .inputFluids(GTMaterials.Polybenzimidazole.getFluid(288))
                .outputItems(AstraIndustryRecipes.VACUUM_BAFFLE.get(), 8).save(provider);
        craft(StationModules.recipes(MATERIALS), "microgravity_substrate", MATERIALS, 700)
                .inputItems(rail.get(), 2).inputItems(plate, GTMaterials.NiobiumTitanium, 4)
                .inputFluids(GTMaterials.Polybenzimidazole.getFluid(576))
                .outputItems(substrate.get(), 4).save(provider);
        craft(StationModules.recipes(MATERIALS), "microgravity_substrate_from_matrix", MATERIALS, 700)
                .inputItems(StationEquipment.LAMINATED_MATRIX.get()).inputItems(HvContent.SEAL.get(), 2)
                .outputItems(substrate.get(), 4).save(provider);
        craft(StationModules.recipes(MATERIALS), "cryogenic_manifolds", MATERIALS, 780)
                .inputItems(AstraIndustryRecipes.ORBITAL_LOAD_RING.get())
                .inputItems(AstraIndustryRecipes.ORBITAL_THERMAL_PANEL.get(), 2)
                .inputItems(GTItems.ELECTRIC_PUMP_LuV.get(), 2)
                .inputItems(plate, GTMaterials.NiobiumTitanium, 2)
                .inputFluids(GTMaterials.Polybenzimidazole.getFluid(576))
                .outputItems(AstraIndustryRecipes.CRYOGENIC_MANIFOLD.get(), 2).save(provider);
        craft(StationModules.recipes(PRECISION), "precision_linear_drive", PRECISION, 1400)
                .inputItems(substrate.get(), 2).inputItems(AstraIndustryRecipes.CRYOGENIC_MANIFOLD.get(), 2)
                .inputItems(GTItems.ELECTRIC_MOTOR_ZPM.get(), 2).inputItems(GTItems.SENSOR_ZPM.get(), 2)
                .inputItems(CustomTags.ZPM_CIRCUITS, 2)
                .outputItems(AstraIndustryRecipes.LINEAR_DRIVE.get(), 3).save(provider);
        craft(StationModules.recipes(PRECISION), "precision_linear_drive_from_feed", PRECISION, 1400)
                .inputItems(substrate.get(), 2).inputItems(StationEquipment.PRECISION_FEED.get())
                .outputItems(AstraIndustryRecipes.LINEAR_DRIVE.get(), 3).save(provider);
    }

    public static boolean requiresGravity(GTRecipe recipe) {
        return recipe != null && (recipe.data != null && recipe.data.getBoolean(REQUIRES_GRAVITY)
                || recipe.getId().getPath().endsWith("/calibrated_rail"));
    }

    private static GTRecipeBuilder loadRing(String path, int duration) {
        return craft(StationModules.recipes(ASSEMBLY), path, ASSEMBLY, duration)
                .addData(REQUIRES_GRAVITY, true)
                .inputItems(mount.get(), 2)
                .inputItems(AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 2)
                .outputItems(AstraIndustryRecipes.ORBITAL_LOAD_RING.get(), 2);
    }

    private static GTRecipeBuilder thermalPanel(String path, int duration) {
        return craft(StationModules.recipes(ASSEMBLY), path, ASSEMBLY, duration)
                .inputItems(AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 2)
                .inputItems(plate, GTMaterials.Copper, 4)
                .outputItems(AstraIndustryRecipes.ORBITAL_THERMAL_PANEL.get(), 4);
    }

    private static GTRecipeBuilder controller(StationModule module, int circuit) {
        if (module.tier == GTValues.LuV) {
            var sample = switch (module) {
                case VACUUM -> mount.asStack();
                case MATERIALS -> rail.asStack();
                case GRAVITY_CONTROL -> StationModules.machine(GRAVITY).asStack();
                default -> throw new IllegalArgumentException("Missing research for " + module.id);
            };
            return AstraIndustryRecipes.luvLine(ResourceLocation.fromNamespaceAndPath(IA.MODID,
                            "station_modules/" + module.id), sample, 400)
                    .inputItems(GTMachines.HULL[module.tier].asStack()).outputItems(StationModules.machine(module));
        }
        return craft(GTRecipeTypes.ASSEMBLER_RECIPES, module.id, module, 400).circuitMeta(circuit)
                .inputItems(GTMachines.HULL[module.tier].asStack()).outputItems(StationModules.machine(module));
    }

    private static GTRecipeBuilder craft(GTRecipeType type, String path, StationModule module, int duration) {
        var builder = type.recipeBuilder(ResourceLocation.fromNamespaceAndPath(IA.MODID, "station_modules/" + path))
                .duration(duration);
        // The LuV bay runs four IV circuits in parallel. Assembly of the bay itself requires a LuV line.
        return module == MATERIALS ? builder.EUt(GTValues.VA[GTValues.IV], 4) : builder.EUt(GTValues.VA[module.tier]);
    }

    private static ItemEntry<Item> component(String id, String name) {
        return LaunchComplexRegistration.REGISTRATE.item(id, Item::new).lang(name).register();
    }
}
