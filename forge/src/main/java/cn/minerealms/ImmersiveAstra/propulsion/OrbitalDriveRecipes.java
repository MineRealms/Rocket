package cn.minerealms.ImmersiveAstra.propulsion;

import cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyards;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import java.util.function.Consumer;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import static cn.minerealms.ImmersiveAstra.propulsion.OrbitalDriveParts.*;
import static com.gregtechceu.gtceu.api.GTValues.*;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.*;

public final class OrbitalDriveRecipes {
    private OrbitalDriveRecipes() {}

    public static void register(Consumer<FinishedRecipe> output) {
        hardware(output);
        engines(output);
        supplies(output);
    }

    private static void hardware(Consumer<FinishedRecipe> output) {
        nozzle("drive_nozzle_liner", 380)
                .inputItems(plate, GTMaterials.TungstenSteel, 4).save(output);
        if (ModList.get().isLoaded("gtca")) {
            var id = ResourceLocation.fromNamespaceAndPath("gtca", "inconel718_plate");
            if (ForgeRegistries.ITEMS.containsKey(id)) {
                nozzle("drive_nozzle_liner_inconel", 300)
                        .inputItems(ForgeRegistries.ITEMS.getValue(id), 4).save(output);
            }
        }

        assembler("orbital_drive_bay", IV, 640)
                .inputItems(GTMachines.HULL[IV].asStack())
                .inputItems(plate, GTMaterials.TungstenSteel, 8)
                .inputItems(CustomTags.IV_CIRCUITS, 2)
                .inputItems(GTItems.ELECTRIC_PUMP_IV.get(), 2)
                .inputItems(GTItems.SENSOR_IV.get())
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(576))
                .outputItems(OrbitalShipyards.driveBay().asStack()).save(output);

        assembler("rcs_chemical", EV, 280)
                .inputItems(plate, GTMaterials.Titanium, 4)
                .inputItems(GTItems.ELECTRIC_PUMP_EV.get())
                .inputItems(CustomTags.EV_CIRCUITS, 1)
                .inputItems(GTItems.ELECTRIC_PISTON_EV.get())
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(144))
                .outputItems(RCS_CHEMICAL_ITEM.get(), 2).save(output);
        assembler("rcs_electric", IV, 420)
                .inputItems(RCS_CHEMICAL_ITEM.get(), 2)
                .inputItems(GTItems.EMITTER_IV.get(), 2)
                .inputItems(CustomTags.IV_CIRCUITS, 2)
                .inputItems(wireGtSingle, GTMaterials.SamariumIronArsenicOxide, 4)
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(288))
                .outputItems(RCS_ELECTRIC_ITEM.get(), 2).save(output);

        scan("cryogenic_flow_manifold", LuV, 640, DRIVE_NOZZLE_LINER.get())
                .inputItems(DRIVE_NOZZLE_LINER.get(), 2)
                .inputItems(plate, GTMaterials.RhodiumPlatedPalladium, 4)
                .inputItems(pipeNormalFluid, GTMaterials.NiobiumTitanium, 4)
                .inputItems(GTItems.ELECTRIC_PUMP_LuV.get())
                .inputFluids(GTMaterials.Polybenzimidazole.getFluid(288))
                .outputItems(CRYOGENIC_FLOW_MANIFOLD.get(), 2).save(output);
        scan("magnetic_confinement_coil", ZPM, 720, GTItems.FIELD_GENERATOR_LuV.get())
                .inputItems(plate, GTMaterials.NaquadahAlloy, 4)
                .inputItems(wireGtDouble, GTMaterials.UraniumRhodiumDinaquadide, 4)
                .inputItems(GTItems.FIELD_GENERATOR_ZPM.get())
                .outputItems(MAGNETIC_CONFINEMENT_COIL.get(), 2).save(output);
        scan("expandable_radiator", ZPM, 520, CRYOGENIC_FLOW_MANIFOLD.get())
                .inputItems(CRYOGENIC_FLOW_MANIFOLD.get())
                .inputItems(plate, GTMaterials.NaquadahAlloy, 4)
                .inputItems(foil, GTMaterials.Graphene, 16)
                .inputItems(GTItems.ELECTRIC_MOTOR_ZPM.get())
                .outputItems(EXPANDABLE_RADIATOR.get(), 4).save(output);
        research("warp_field_ring", UHV, 1280, GTItems.FIELD_GENERATOR_UV.get())
                .inputItems(plate, GTMaterials.Neutronium, 6)
                .inputItems(wireGtDouble, GTMaterials.RutheniumTriniumAmericiumNeutronate, 4)
                .inputItems(GTItems.FIELD_GENERATOR_UV.get(), 2)
                .inputItems(MAGNETIC_CONFINEMENT_COIL.get(), 2)
                .inputItems(CustomTags.UHV_CIRCUITS, 1)
                .outputItems(WARP_FIELD_RING.get()).save(output);
    }

    private static void engines(Consumer<FinishedRecipe> output) {
        assembler("fission_engine_mk1", IV, 900)
                .inputItems(DRIVE_NOZZLE_LINER.get(), 2)
                .inputItems(DRIVE_CARTRIDGE_SHELL.get(), 2)
                .inputItems(plate, GTMaterials.TungstenSteel, 8)
                .inputItems(GTItems.ELECTRIC_PUMP_IV.get(), 2)
                .inputItems(GTItems.ELECTRIC_MOTOR_IV.get())
                .inputItems(CustomTags.IV_CIRCUITS, 2)
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(576))
                .outputItems(FISSION_ENGINE_MK1.get()).save(output);
        scan("fission_engine_mk2", LuV, 1200, FISSION_ENGINE_MK1.get())
                .inputItems(FISSION_ENGINE_MK1.get())
                .inputItems(CRYOGENIC_FLOW_MANIFOLD.get(), 2)
                .inputItems(plate, GTMaterials.RhodiumPlatedPalladium, 8)
                .inputItems(wireGtDouble, GTMaterials.IndiumTinBariumTitaniumCuprate, 2)
                .inputItems(GTItems.SENSOR_LuV.get(), 2)
                .inputItems(CustomTags.LuV_CIRCUITS, 2)
                .outputItems(FISSION_ENGINE_MK2.get()).save(output);
        scan("fusion_engine_mk1", ZPM, 1600, FISSION_ENGINE_MK2.get())
                .inputItems(FISSION_ENGINE_MK2.get())
                .inputItems(MAGNETIC_CONFINEMENT_COIL.get(), 4)
                .inputItems(EXPANDABLE_RADIATOR.get(), 2)
                .inputItems(plate, GTMaterials.NaquadahAlloy, 12)
                .inputItems(GTItems.ELECTRIC_PUMP_ZPM.get(), 2)
                .inputItems(CustomTags.ZPM_CIRCUITS, 4)
                .outputItems(FUSION_ENGINE_MK1.get()).save(output);
        research("fusion_engine_mk2", UV, 2000, FUSION_ENGINE_MK1.get())
                .inputItems(FUSION_ENGINE_MK1.get())
                .inputItems(MAGNETIC_CONFINEMENT_COIL.get(), 8)
                .inputItems(EXPANDABLE_RADIATOR.get(), 4)
                .inputItems(plate, GTMaterials.Darmstadtium, 12)
                .inputItems(wireGtDouble, GTMaterials.EnrichedNaquadahTriniumEuropiumDuranide, 4)
                .inputItems(GTItems.FIELD_GENERATOR_UV.get(), 2)
                .inputItems(CustomTags.UV_CIRCUITS, 4)
                .outputItems(FUSION_ENGINE_MK2.get()).save(output);
        research("warp_engine", UHV, 2400, FUSION_ENGINE_MK2.get())
                .inputItems(FUSION_ENGINE_MK2.get())
                .inputItems(WARP_FIELD_RING.get(), 2)
                .inputItems(EXPANDABLE_RADIATOR.get(), 8)
                .inputItems(plate, GTMaterials.Neutronium, 16)
                .inputItems(GTItems.SENSOR_UV.get(), 4)
                .inputItems(GTItems.EMITTER_UV.get(), 4)
                .inputItems(CustomTags.UHV_CIRCUITS, 4)
                .outputItems(WARP_ENGINE.get()).save(output);
    }

    private static void supplies(Consumer<FinishedRecipe> output) {
        assembler("drive_cartridge_shell", EV, 200)
                .inputItems(plate, GTMaterials.StainlessSteel, 4)
                .inputItems(foil, GTMaterials.Polybenzimidazole, 4)
                .circuitMeta(6).outputItems(DRIVE_CARTRIDGE_SHELL.get(), 4).save(output);
        assembler("recondition_spent_cartridge", EV, 70)
                .inputItems(SPENT_CARTRIDGE.get())
                .inputItems(foil, GTMaterials.Polybenzimidazole)
                .outputItems(DRIVE_CARTRIDGE_SHELL.get()).save(output);
        GTRecipeTypes.MACERATOR_RECIPES.recipeBuilder(id("scrap_spent_cartridge"))
                .EUt(VA[EV]).duration(100).inputItems(SPENT_CARTRIDGE.get())
                .outputItems(dust, GTMaterials.StainlessSteel).save(output);

        assembler("fission_cartridge", IV, 220)
                .inputItems(DRIVE_CARTRIDGE_SHELL.get(), 4)
                .inputItems(dust, GTMaterials.Uraninite, 4)
                .inputItems(plate, GTMaterials.TungstenSteel, 2)
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(144))
                .outputItems(FISSION_CARTRIDGE.get(), 4).save(output);
        scan("fusion_cartridge", ZPM, 460, FISSION_CARTRIDGE.get())
                .inputItems(DRIVE_CARTRIDGE_SHELL.get(), 4)
                .inputItems(foil, GTMaterials.NaquadahAlloy, 4)
                .inputFluids(GTMaterials.Helium3.getFluid(4000))
                .outputItems(FUSION_CARTRIDGE.get(), 4).save(output);
        research("warp_cell", UV, 660, FUSION_CARTRIDGE.get())
                .inputItems(DRIVE_CARTRIDGE_SHELL.get(), 4)
                .inputItems(GTItems.FIELD_GENERATOR_ZPM.get())
                .inputItems(wireGtSingle, GTMaterials.EnrichedNaquadahTriniumEuropiumDuranide, 2)
                .inputFluids(GTMaterials.NaquadahEnriched.getFluid(576))
                .outputItems(WARP_CELL.get(), 4).save(output);

        assembler("hull_patch", HV, 180)
                .inputItems(plate, GTMaterials.StainlessSteel, 4)
                .inputItems(foil, GTMaterials.Polyethylene, 4)
                .circuitMeta(6).outputItems(HULL_PATCH.get(), 4).save(output);
        assembler("repair_drone", IV, 360)
                .inputItems(GTItems.ROBOT_ARM_IV.get())
                .inputItems(GTItems.SENSOR_IV.get())
                .inputItems(CustomTags.IV_CIRCUITS, 1)
                .inputItems(plate, GTMaterials.Titanium, 4)
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(144))
                .outputItems(REPAIR_DRONE.get()).save(output);
    }

    private static GTRecipeBuilder nozzle(String name, int duration) {
        return assembler(name, IV, duration)
                .inputItems(plate, GTMaterials.Titanium, 2)
                .inputItems(GTItems.ELECTRIC_PISTON_IV.get())
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(288))
                .outputItems(DRIVE_NOZZLE_LINER.get(), 2);
    }

    private static GTRecipeBuilder assembler(String name, int tier, int duration) {
        return GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id(name)).EUt(VA[tier]).duration(duration);
    }

    private static GTRecipeBuilder line(String name, int tier, int duration) {
        return GTRecipeTypes.ASSEMBLY_LINE_RECIPES.recipeBuilder(id(name)).EUt(VA[tier]).duration(duration)
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(576));
    }

    private static GTRecipeBuilder scan(String name, int tier, int duration, Item sample) {
        return line(name, tier, duration).scannerResearch(r -> r.researchStack(new ItemStack(sample))
                .researchId("immersiveastra/orbital_drive/" + name).duration(1200).EUt(VA[tier - 2]));
    }

    private static GTRecipeBuilder research(String name, int tier, int duration, Item sample) {
        return line(name, tier, duration).stationResearch(r -> r.researchStack(new ItemStack(sample))
                .researchId("immersiveastra/orbital_drive/" + name).CWUt(tier == UHV ? 96 : 32).EUt(VA[tier - 1]));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("immersiveastra", "orbital_drive/" + path);
    }
}
