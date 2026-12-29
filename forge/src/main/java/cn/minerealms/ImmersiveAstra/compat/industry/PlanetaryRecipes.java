package cn.minerealms.ImmersiveAstra.compat.industry;

import cn.minerealms.ImmersiveAstra.planetary.shared.PlanetProcess;
import cn.minerealms.ImmersiveAstra.mining.PlanetMiningFluids;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.gregtechceu.gtceu.utils.GTStringUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.data.recipes.FinishedRecipe;
import java.util.function.Consumer;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fml.ModList;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;
import static com.gregtechceu.gtceu.api.GTValues.*;

final class PlanetaryRecipes {
    private PlanetaryRecipes() {}

    static void register(Consumer<FinishedRecipe> output) {
        boolean biofilm=item("pollution:living_magic_biofilm")!=null;
        var scanned = new java.util.HashSet<String>();
        for (var job:PlanetProcess.all(biofilm)) {
            var result=item(job.output());
            if (result==null) continue;
            var byproduct = job.byproduct() == null ? null : item(job.byproduct().name());
            if (job.byproduct() != null && byproduct == null) continue;
            var recovered = job.recoveredFluid() == null ? null : fluid(job.recoveredFluid());
            if (job.recoveredFluid() != null && (recovered == null || recovered.isEmpty())) continue;
            if (job.inputs().stream().anyMatch(in -> !in.name().startsWith("@") && item(in.name())==null)) continue;
            if (job.inputs().stream().anyMatch(in -> in.name().equals("@gtca_plate")) && gtca()==null) continue;
            var fluids=job.fluids().stream().map(PlanetaryRecipes::fluid).toList();
            if (fluids.stream().anyMatch(f -> f==null || f.isEmpty())) continue;
            var type=switch(job.machine()) {
                case LINE -> GTRecipeTypes.ASSEMBLY_LINE_RECIPES;
                case ASSEMBLER -> GTRecipeTypes.ASSEMBLER_RECIPES;
                case COMPRESSOR -> GTRecipeTypes.COMPRESSOR_RECIPES;
                case MIXER -> GTRecipeTypes.MIXER_RECIPES;
                case CENTRIFUGE -> GTRecipeTypes.CENTRIFUGE_RECIPES;
            };
            var recipe=type.recipeBuilder(ResourceLocation.fromNamespaceAndPath("immersiveastra","planetary/"+job.path()))
                    .duration(job.ticks()).EUt(GTValues.VA[job.tier()]);
            if (!job.research().isEmpty()) {
                var sample = item(job.research()).getDefaultInstance();
                // GT names its scanner recipe after the sample. Reuse it across valid alternatives.
                if (scanned.add(job.research())) recipe.scannerResearch(sample);
                else recipe.researchWithoutRecipe(GTStringUtils.itemStackToString(sample));
            }
            if (!job.catalyst().isEmpty()) recipe.notConsumable(item(job.catalyst()));
            if (job.circuit()>0) recipe.circuitMeta(job.circuit());
            for (var in:job.inputs()) ingredient(recipe,job.tier(),in);
            for (var fluid:fluids) recipe.inputFluids(fluid);
            recipe.outputItems(result,job.amount());
            if (byproduct != null) recipe.outputItems(byproduct,job.byproduct().count());
            if (recovered != null) recipe.outputFluids(recovered);
            recipe.save(output);
        }
    }

    private static Item item(String raw) {
        var id=ResourceLocation.parse(raw.contains(":") ? raw : "immersiveastra:"+raw);
        if (!id.getNamespace().equals("minecraft") && !id.getNamespace().equals("immersiveastra") &&
                !ModList.get().isLoaded(id.getNamespace())) return null;
        var item=BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        if (item==Items.AIR || item==null) {
            if (id.getNamespace().equals("immersiveastra")) throw new IllegalStateException("Missing local ingredient "+id);
            return null;
        }
        return item;
    }

    private static Item gtca() {
        return AstraIndustryRecipes.optionalPlate(ResourceLocation.parse("gtca:hastealloy_276"));
    }

    private static void ingredient(GTRecipeBuilder recipe,int tier,PlanetProcess.Input in) {
        int n=in.count();
        switch(in.name()) {
            case "@plate" -> recipe.inputItems(plate,switch(tier) {
                case EV -> GTMaterials.Titanium;
                case IV -> GTMaterials.TungstenSteel;
                case LuV -> GTMaterials.NiobiumTitanium;
                case ZPM -> GTMaterials.NaquadahAlloy;
                case UV -> GTMaterials.Darmstadtium;
                default -> throw new IllegalArgumentException("Bad tier "+tier);
            },n);
            case "@circuit" -> recipe.inputItems(switch(tier) {
                case EV -> CustomTags.EV_CIRCUITS;
                case IV -> CustomTags.IV_CIRCUITS;
                case LuV -> CustomTags.LuV_CIRCUITS;
                case ZPM -> CustomTags.ZPM_CIRCUITS;
                case UV -> CustomTags.UV_CIRCUITS;
                default -> throw new IllegalArgumentException("Bad tier "+tier);
            },n);
            case "@motor" -> recipe.inputItems(switch(tier) {
                case EV -> GTItems.ELECTRIC_MOTOR_EV.get();
                case IV -> GTItems.ELECTRIC_MOTOR_IV.get();
                case LuV -> GTItems.ELECTRIC_MOTOR_LuV.get();
                case ZPM -> GTItems.ELECTRIC_MOTOR_ZPM.get();
                case UV -> GTItems.ELECTRIC_MOTOR_UV.get();
                default -> throw new IllegalArgumentException("Bad tier "+tier);
            },n);
            case "@sensor" -> recipe.inputItems(switch(tier) {
                case EV -> GTItems.SENSOR_EV.get();
                case IV -> GTItems.SENSOR_IV.get();
                case LuV -> GTItems.SENSOR_LuV.get();
                case ZPM -> GTItems.SENSOR_ZPM.get();
                case UV -> GTItems.SENSOR_UV.get();
                default -> throw new IllegalArgumentException("Bad tier "+tier);
            },n);
            case "@pump" -> recipe.inputItems(GTItems.ELECTRIC_PUMP_LuV.get(),n);
            case "@gtca_plate" -> recipe.inputItems(gtca(),n);
            default -> recipe.inputItems(item(in.name()),n);
        }
    }

    private static FluidStack fluid(PlanetProcess.Input in) {
        int n=in.count();
        return switch(in.name()) {
            case "solder" -> GTMaterials.SolderingAlloy.getFluid(n);
            case "polymer" -> GTMaterials.Polytetrafluoroethylene.getFluid(n);
            case "drilling" -> GTMaterials.DrillingFluid.getFluid(n);
            case "lubricant" -> GTMaterials.Lubricant.getFluid(n);
            case "water" -> new FluidStack(Fluids.WATER,n);
            case "distilled_water" -> GTMaterials.DistilledWater.getFluid(n);
            case "helium_3" -> GTMaterials.Helium3.getFluid(n);
            case "sulfuric_acid" -> GTMaterials.SulfuricAcid.getFluid(n);
            case "sulfur_dioxide" -> GTMaterials.SulfurDioxide.getFluid(n);
            case "mercury" -> GTMaterials.Mercury.getFluid(n);
            case "helium" -> GTMaterials.Helium.getFluid(n);
            case "hydrogen" -> GTMaterials.Hydrogen.getFluid(n);
            case "argon" -> GTMaterials.Argon.getFluid(n);
            case "krypton" -> GTMaterials.Krypton.getFluid(n);
            case "ammonia" -> GTMaterials.Ammonia.getFluid(n);
            case "ethane" -> GTMaterials.Ethane.getFluid(n);
            case "nitrogen" -> GTMaterials.Nitrogen.getFluid(n);
            case PlanetProcess.UNKNOWN -> PlanetMiningFluids.unknownLiquid(n);
            default -> {
                var id=ResourceLocation.parse(in.name());
                if (!ModList.get().isLoaded(id.getNamespace())) yield null;
                var f=BuiltInRegistries.FLUID.getOptional(id).orElse(null);
                yield f==null || f==Fluids.EMPTY ? null : new FluidStack(f,n);
            }
        };
    }
}
