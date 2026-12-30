package cn.minerealms.ImmersiveAstra.environment.industry;

import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.ModList;
import java.util.Map;
import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.*;
import static com.gregtechceu.gtceu.api.GTValues.*;
import static cn.minerealms.ImmersiveAstra.environment.industry.TreatmentMachines.machine;
import static cn.minerealms.ImmersiveAstra.environment.industry.TreatmentPlant.*;

final class IndustrialRecipes {
    private IndustrialRecipes() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.parse("immersiveastra:industry/"+path);
    }

    private static Item local(String name) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("immersiveastra:"+name))
                .orElseThrow(() -> new IllegalStateException("Missing IA component "+name));
    }

    private static Item optional(String mod, String name) {
        if (!ModList.get().isLoaded(mod)) return null;
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath(mod,name)).orElse(null);
    }

    private static Item matrix(int v) {
        return ServiceBlocks.MATRICES.get(v-EV).get().asItem();
    }

    // Each research recipe needs its own specimen as well as its own research ID.
    private static void research(GTRecipeBuilder recipe, String name, int v, Item sample) {
        String key = "immersiveastra/industry/"+name;
        if (v < UV) recipe.scannerResearch(r -> r.researchStack(new ItemStack(sample))
                .researchId(key).EUt(VA[v-2]).duration(600*(v-IV)));
        else recipe.stationResearch(r -> r.researchStack(new ItemStack(sample))
                .researchId(key).EUt(VA[v-1]).CWUt(v==UHV?96:32));
    }

    static void register(Consumer<FinishedRecipe> out, Map<TreatmentPlant, GTRecipeType> types) {
        var metal = java.util.List.of(GTMaterials.Titanium, GTMaterials.TungstenSteel,
                GTMaterials.RhodiumPlatedPalladium, GTMaterials.NaquadahAlloy, GTMaterials.Darmstadtium, GTMaterials.Neutronium);
        var wire = java.util.List.of(GTMaterials.Aluminium, GTMaterials.Platinum, GTMaterials.NiobiumTitanium,
                GTMaterials.VanadiumGallium, GTMaterials.YttriumBariumCuprate, GTMaterials.RutheniumTriniumAmericiumNeutronate);
        Item[] pumps = { GTItems.ELECTRIC_PUMP_EV.get(), GTItems.ELECTRIC_PUMP_IV.get(), GTItems.ELECTRIC_PUMP_LuV.get(),
                GTItems.ELECTRIC_PUMP_ZPM.get(), GTItems.ELECTRIC_PUMP_UV.get(), GTItems.ELECTRIC_PUMP_UV.get() };
        Item[] fields = { GTItems.FIELD_GENERATOR_EV.get(), GTItems.FIELD_GENERATOR_IV.get(), GTItems.FIELD_GENERATOR_LuV.get(),
                GTItems.FIELD_GENERATOR_ZPM.get(), GTItems.FIELD_GENERATOR_UV.get(), GTItems.FIELD_GENERATOR_UV.get() };
        for (int v=EV; v<=UHV; v++) {
            int i = v-EV;
            String key = VN[v].toLowerCase(java.util.Locale.ROOT)+"_process_matrix";
            var recipe = (v<LuV ? GTRecipeTypes.ASSEMBLER_RECIPES : GTRecipeTypes.ASSEMBLY_LINE_RECIPES)
                    .recipeBuilder(id(key)).inputItems(plate,metal.get(i),8+4*i)
                    .inputItems(wireGtDouble,wire.get(i),2+2*i)
                    .inputItems(CustomTags.CIRCUITS_ARRAY[v],1+i)
                    .inputItems(foil,v==EV?GTMaterials.Polytetrafluoroethylene:GTMaterials.Polybenzimidazole,4+4*i)
                    .inputFluids(GTMaterials.SolderingAlloy.getFluid(288*(i+1)));
            if (v>=IV) recipe.inputItems(matrix(v-1),2);
            if (v>=LuV) {
                research(recipe,key,v,matrix(v-1));
                recipe.inputItems(pumps[i],i).inputFluids(GTMaterials.Lubricant.getFluid(1000*i));
            }
            if (v>=ZPM) recipe.inputItems(fields[i],i-2).inputFluids(GTMaterials.Helium.getFluid(2000*i));
            if (v>=UV) recipe.inputItems(plate,GTMaterials.Tritanium,i*2);
            if (v==UHV) recipe.inputItems(plate,GTMaterials.Duranium,16).inputItems(GTItems.SENSOR_UV.get(),8)
                    .inputFluids(GTMaterials.NaquadahAlloy.getFluid(2304));
            recipe.outputItems(matrix(v),4).EUt(VA[v]).duration(240+160*i).save(out);
        }

        Item lens = optional("astralsorcery","glass_lens");
        Item thaumium = optional("thaumcraft","thaumium_ingot");
        Item voidMetal = optional("thaumcraft","void_ingot");
        for (var kind : TreatmentPlant.values()) {
            if (!kind.industrial()) continue;
            if (kind==ASTRAL && lens==null || kind==RIFT && (thaumium==null || voidMetal==null)) continue;
            int v=kind.tier, i=v-EV;
            Item component = switch(kind) {
                case GENERATOR -> local("biofuel_generator");
                case CULTURE -> local("cloning_machine");
                case FREIGHT -> GTItems.CONVEYOR_MODULE_IV.get();
                case DEFENSE -> GTItems.EMITTER_IV.get();
                case ASTRAL -> lens;
                case RIFT -> voidMetal;
                case OASIS, DISTRICT -> ServiceBlocks.EXCHANGER.get();
                case COOLING -> ServiceBlocks.COOLANT.get();
                case GRAVITY -> local("gravity_chip");
                default -> local("vessel_engine_mk"+kind.tierIndex());
            };
            var recipe=(v<LuV ? GTRecipeTypes.ASSEMBLER_RECIPES : GTRecipeTypes.ASSEMBLY_LINE_RECIPES)
                    .recipeBuilder(id(kind.id)).inputItems(GTMachines.HULL[Math.min(v,UV)].asStack())
                    .inputItems(CustomTags.CIRCUITS_ARRAY[v],2+i).inputItems(matrix(v),2+i)
                    .inputItems(component).inputItems(pumps[i],2+i)
                    .inputFluids(GTMaterials.SolderingAlloy.getFluid(576*(i+1)));
            if (v>=LuV) {
                Item sample = switch (kind) {
                    case DISTRICT -> machine(OASIS).asStack().getItem();
                    case RIFT -> local("orbital_rift_echo");
                    case OASIS, GRAVITY, COOLING -> local(kind.receiver());
                    default -> machine(kind.previousDrive()).asStack().getItem();
                };
                research(recipe,kind.id,v,sample);
                recipe.inputItems(fields[i],i).inputItems(plate,metal.get(i),4*i)
                        .inputFluids(GTMaterials.Lubricant.getFluid(i*1000));
                if (kind.engine() || kind==DISTRICT) recipe.inputItems(sample);
                if (kind==DISTRICT) recipe.inputItems(ServiceBlocks.DRONE.get());
                if (kind==RIFT) recipe.inputItems(thaumium,8);
                if (v>=ZPM) recipe.inputItems(wireGtDouble,wire.get(i),4*i)
                        .inputFluids(GTMaterials.Helium.getFluid(4000*i));
                if (v>=UV) recipe.inputItems(GTItems.EMITTER_UV.get(),2*i);
                if (v==UHV) recipe.inputItems(plate,GTMaterials.Tritanium,32)
                        .inputFluids(GTMaterials.Neutronium.getFluid(1152));
                if (kind==OASIS || kind==DISTRICT) {
                    Item film=optional("pollution","living_magic_biofilm");
                    if (film!=null) recipe.inputItems(film,kind==DISTRICT?8:2);
                }
                if (kind.engine() && v>=ZPM) {
                    Item armor=optional("gtnn","radiation_proof_machine_casing");
                    if (armor!=null) recipe.inputItems(armor,2*i);
                }
            }
            recipe.outputItems(machine(kind)).EUt(VA[v]).duration(360+200*i).save(out);
        }

        for (var kind : java.util.List.of(OASIS,DISTRICT)) {
            boolean city=kind==DISTRICT;
            types.get(kind).recipeBuilder(id(kind.id+"/resupply"))
                    .inputItems(ServiceBlocks.FILTER.get(),city?4:1)
                    .inputFluids(GTMaterials.Oxygen.getFluid(city?1600:480),GTMaterials.Water.getFluid(city?1200:350))
                    .outputItems(ServiceBlocks.SILT.get(),city?4:1).duration(100).EUt(VA[kind.tier]).save(out);
        }
        types.get(GRAVITY).recipeBuilder(id("field")).inputItems(ServiceBlocks.COOLANT.get())
                .inputFluids(GTMaterials.Helium.getFluid(250)).duration(16).EUt(VA[LuV]).save(out);
        types.get(COOLING).recipeBuilder(id("thermal")).inputItems(ServiceBlocks.COOLANT.get())
                .inputFluids(GTMaterials.DistilledWater.getFluid(500)).outputFluids(GTMaterials.Steam.getFluid(4000))
                .duration(16).EUt(VA[LuV]).save(out);
        types.get(DEFENSE).recipeBuilder(id("defense")).inputItems(ServiceBlocks.COOLANT.get())
                .inputFluids(GTMaterials.DistilledWater.getFluid(250)).duration(40).EUt(VA[IV]).save(out);
        types.get(GENERATOR).recipeBuilder(id("biofat")).inputItems(local("high_energy_biofat"),4)
                .inputFluids(GTMaterials.Oxygen.getFluid(1000)).outputFluids(GTMaterials.CarbonDioxide.getFluid(750))
                .duration(160).EUt(-VA[EV]).save(out);
        types.get(CULTURE).recipeBuilder(id("culture")).inputItems(local("cloning_cell_sample"),4)
                .inputItems(local("high_energy_biofat"),4).inputFluids(GTMaterials.DistilledWater.getFluid(4000))
                .outputItems(local("ice_pack_beast_spawn_egg"),4).duration(400).EUt(VA[IV]).save(out);
        var consignments = Map.of(Items.IRON_INGOT,Items.IRON_BLOCK,Items.GOLD_INGOT,Items.GOLD_BLOCK,
                Items.COPPER_INGOT,Items.COPPER_BLOCK,Items.RAW_COPPER,Items.RAW_COPPER_BLOCK,
                Items.RAW_IRON,Items.RAW_IRON_BLOCK,Items.RAW_GOLD,Items.RAW_GOLD_BLOCK,
                Items.COAL,Items.COAL_BLOCK,Items.REDSTONE,Items.REDSTONE_BLOCK);
        consignments.forEach((unit,bulk) -> types.get(FREIGHT)
                .recipeBuilder(id("freight/"+BuiltInRegistries.ITEM.getKey(unit).getPath())).inputItems(unit,54)
                .inputFluids(GTMaterials.Lubricant.getFluid(1000)).outputItems(bulk,6)
                .outputFluids(GTMaterials.Lubricant.getFluid(950)).duration(20).EUt(VA[IV]).save(out));
        if (lens!=null) types.get(ASTRAL).recipeBuilder(id("spectrum"))
                .notConsumable(local("orbital_spectrum")).inputItems(lens,2)
                .inputFluids(GTMaterials.Helium.getFluid(500)).outputItems(local("orbital_star_cell"),2)
                .duration(600).EUt(VA[IV]).save(out);
        if (thaumium!=null && voidMetal!=null) types.get(RIFT).recipeBuilder(id("rift"))
                .notConsumable(local("orbital_rift_echo")).inputItems(voidMetal,2)
                .inputFluids(GTMaterials.Helium.getFluid(2000)).outputItems(local("orbital_rift_reagent"))
                .duration(400).EUt(VA[LuV]).save(out);
        for (var kind : TreatmentPlant.values()) {
            if (!kind.engine()) continue;
            int t=kind.tierIndex();
            types.get(kind).recipeBuilder(id(kind.id+"/burn"))
                    .inputItems(ServiceBlocks.COOLANT.get(),t)
                    .inputFluids(GTMaterials.Hydrogen.getFluid(2000*t),GTMaterials.Oxygen.getFluid(1000*t))
                    .outputFluids(GTMaterials.Steam.getFluid(t*4000)).duration(200).EUt(VA[kind.tier]).save(out);
        }
    }
}
