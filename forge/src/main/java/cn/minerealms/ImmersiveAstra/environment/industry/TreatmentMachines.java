package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.config.ConfigHolder;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.eventbus.api.IEventBus;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Objects;
import java.util.function.Consumer;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.*;
import static com.gregtechceu.gtceu.api.pattern.Predicates.*;
import static cn.minerealms.ImmersiveAstra.environment.industry.TreatmentPlant.*;

public final class TreatmentMachines {
    private static final EnumMap<TreatmentPlant,MultiblockMachineDefinition> MACHINES=new EnumMap<>(TreatmentPlant.class);
    private static final EnumMap<TreatmentPlant,GTRecipeType> TYPES=new EnumMap<>(TreatmentPlant.class);

    private TreatmentMachines() {}
    private static ResourceLocation id(String key) {return ResourceLocation.parse("immersiveastra:"+key);}
    public static MultiblockMachineDefinition machine(TreatmentPlant kind) {return MACHINES.get(kind);}

    public static void init(IEventBus bus) {
        bus.addGenericListener(GTRecipeType.class,TreatmentMachines::registerTypes);
        bus.addGenericListener(MachineDefinition.class,TreatmentMachines::registerMachines);
    }

    private static void registerTypes(GTCEuAPI.RegisterEvent<ResourceLocation,GTRecipeType> event) {
        for(var kind:TreatmentPlant.values()){
            var key=id(kind.id);
            var type=configure(kind,new GTRecipeType(key, GTRecipeTypes.MULTIBLOCK));
            GTRegistries.register(BuiltInRegistries.RECIPE_TYPE,key,type);
            GTRegistries.register(BuiltInRegistries.RECIPE_SERIALIZER,key,new GTRecipeSerializer());
            event.register(key,type);
        }
    }

    private static GTRecipeType configure(TreatmentPlant kind,GTRecipeType type) {
        type.setMaxIOSize(2,kind.itemOut()?1:0,kind.fluids(),kind.fluidOut()?1:0).setEUIO(kind==GENERATOR ? IO.OUT : IO.IN);
        TYPES.put(kind,type);
        return type;
    }

    private static void registerMachines(GTCEuAPI.RegisterEvent<ResourceLocation,MachineDefinition> event) {
        for(var kind:TreatmentPlant.values()){
            var machine=LaunchComplexRegistration.REGISTRATE.multiblock(kind.id,holder->new TreatmentMachine(holder,kind))
                    .tier(kind.tier).langValue(kind.title).recipeType(TYPES.get(kind))
                    .rotationState(RotationState.NON_Y_AXIS).allowFlip(false).allowExtendedFacing(false)
                    .pattern(definition->{
                        var pattern=FactoryBlockPattern.start(RelativeDirection.RIGHT,RelativeDirection.UP,RelativeDirection.BACK);
                        var used=new java.util.HashSet<Character>();
                        for(int z=0;z<kind.depth;z++){
                            String[] rows=new String[kind.height];
                            for(int y=0;y<kind.height;y++){
                                var row=new StringBuilder();
                                for(int x=0;x<kind.width;x++){
                                    var key=kind.symbol(x,y,z);
                                    used.add(key);
                                    row.append(key);
                                }
                                rows[y]=row.toString();
                            }
                            pattern.aisle(rows);
                        }
                        pattern.where('S',controller(blocks(definition.getBlock())))
                                .where('H',ports(kind)).where('.',air()).where(' ',any());
                        for(char key:"CGPTFBLU".toCharArray())if(used.contains(key))pattern.where(key,blocks(part(kind,key)));
                        return pattern.build();
                    }).workableCasingModel(ResourceLocation.parse("gtceu:block/casings/solid/machine_casing_"+kind.texture),
                            id("block/multiblock/"+kind.id)).register();
            machine.setGenerator(kind == GENERATOR);
            machine.setAppearance(()->part(kind,'C').defaultBlockState());
            machine.setPartAppearance((controller,part,side)->part(kind,'C').defaultBlockState());
            MACHINES.put(kind,machine);
        }
    }

    public static Block part(TreatmentPlant kind,char key) {
        return switch(key){
            case 'C' -> switch(kind){
                case SCRUBBER -> GTBlocks.CASING_PTFE_INERT.get();
                case PRESS -> GTBlocks.CASING_TITANIUM_STABLE.get();
                case GROUT -> GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get();
                default -> switch(kind.tier) {
                    case GTValues.EV -> GTBlocks.CASING_TITANIUM_STABLE.get();
                    case GTValues.IV -> GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get();
                    default -> GTBlocks.CASING_HSSE_STURDY.get();
                };
            };
            case 'L' -> ServiceBlocks.MATRICES.get(kind.tier-GTValues.EV).get();
            case 'U' -> BuiltInRegistries.BLOCK.getOptional(id(kind.receiver())).orElseThrow();
            case 'P' -> GTBlocks.CASING_TITANIUM_PIPE.get();
            case 'T' -> GTBlocks.CASING_TUNGSTENSTEEL_PIPE.get();
            case 'F' -> GTBlocks.FILTER_CASING.get();
            case 'B' -> (kind==PRESS?GTBlocks.CASING_TITANIUM_GEARBOX:GTBlocks.CASING_TUNGSTENSTEEL_GEARBOX).get();
            case 'G' -> GTBlocks.CASING_TEMPERED_GLASS.get();
            default -> throw new IllegalArgumentException("Unknown treatment part "+key);
        };
    }

    static boolean ownsSite(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos, java.util.UUID owner) {
        if (!level.dimension().equals(cn.minerealms.ImmersiveAstra.station.StationService.host(level.getServer()))) return false;
        var station = cn.minerealms.ImmersiveAstra.station.StationData.get(level.getServer()).at(pos.getX(), pos.getZ());
        return station != null && station.owns(owner);
    }

    public static boolean maintenance() {return ConfigHolder.INSTANCE.machines.enableMaintenance;}

    private static TraceabilityPredicate ports(TreatmentPlant kind) {
        Block[] energy=Arrays.stream(kind==GENERATOR ? GTMachines.ENERGY_OUTPUT_HATCH : GTMachines.ENERGY_INPUT_HATCH).skip(kind.tier).filter(Objects::nonNull)
                .map(MachineDefinition::getBlock).toArray(Block[]::new);
        var h=blocks(part(kind,'C'))
                .or(blocks(energy).setExactLimit(1).setPreviewCount(1))
                .or(abilities(PartAbility.IMPORT_ITEMS).setExactLimit(1).setPreviewCount(1))
                .or(abilities(PartAbility.IMPORT_FLUIDS).setExactLimit(kind.fluids()).setPreviewCount(kind.fluids()));
        if(maintenance())h=h.or(abilities(PartAbility.MAINTENANCE).setExactLimit(1).setPreviewCount(1));
        if(kind.itemOut())h=h.or(abilities(PartAbility.EXPORT_ITEMS).setExactLimit(1).setPreviewCount(1));
        if(kind.fluidOut())h=h.or(abilities(PartAbility.EXPORT_FLUIDS).setExactLimit(1).setPreviewCount(1));
        return h;
    }

    public static void recipes(Consumer<FinishedRecipe> out) {
        for(var kind:TreatmentPlant.values()){
            if(kind.industrial())continue;
            boolean line=kind.tier>=GTValues.LuV;
            var recipe=(line?GTRecipeTypes.ASSEMBLY_LINE_RECIPES:GTRecipeTypes.ASSEMBLER_RECIPES)
                    .recipeBuilder(id("environment/"+kind.id))
                    .inputItems(GTMachines.HULL[kind.tier].asStack())
                    .inputItems(CustomTags.CIRCUITS_ARRAY[kind.tier],4)
                    .inputItems(part(kind,'C').asItem(),4)
                    .duration(line?600:360).EUt(GTValues.VA[kind.tier]);
            switch(kind){
                case SCRUBBER -> recipe.inputItems(ServiceBlocks.CYCLONE.get()).inputItems(ServiceBlocks.SCRUBBER.get())
                        .inputItems(GTItems.ELECTRIC_PUMP_EV.get(),2);
                case PRESS -> recipe.inputItems(ServiceBlocks.PRESS.get()).inputItems(ServiceBlocks.EXCHANGER.get())
                        .inputItems(GTItems.ELECTRIC_PISTON_IV.get(),2);
                case GROUT -> recipe.inputItems(ServiceBlocks.PUMP.get()).inputItems(GTItems.ELECTRIC_PUMP_LuV.get(),4)
                        .inputItems(plate,GTMaterials.TungstenSteel,16).inputItems(machine(PRESS));
                case CLIMATE -> recipe.inputItems(machine(SCRUBBER)).inputItems(machine(PRESS))
                        .inputItems(GTItems.SENSOR_ZPM.get(),4).inputItems(GTItems.FIELD_GENERATOR_ZPM.get(),2)
                        .inputItems(plate,GTMaterials.NaquadahAlloy,16);
            }
            if(line)recipe.scannerResearch(machine(kind==GROUT?PRESS:GROUT).asStack())
                    .inputFluids(GTMaterials.SolderingAlloy.getFluid(1152),GTMaterials.Lubricant.getFluid(2000));
            else recipe.inputFluids(GTMaterials.SolderingAlloy.getFluid(576));
            recipe.outputItems(machine(kind)).save(out);
        }

        IndustrialRecipes.register(out, TYPES);
        TYPES.get(SCRUBBER).recipeBuilder(id("environment/dust")).inputItems(ServiceBlocks.FILTER.get(),4)
                .inputFluids(GTMaterials.Water.getFluid(4000)).outputItems(ServiceBlocks.SILT.get(),4)
                .outputFluids(GTMaterials.SaltWater.getFluid(3000)).duration(100).EUt(GTValues.VA[GTValues.EV]).save(out);
        TYPES.get(SCRUBBER).recipeBuilder(id("environment/acid")).inputItems(ServiceBlocks.ALKALI.get(),4)
                .inputFluids(GTMaterials.Water.getFluid(4000)).outputItems(ServiceBlocks.SLUDGE.get(),2)
                .outputFluids(GTMaterials.SaltWater.getFluid(2000)).duration(100).EUt(GTValues.VA[GTValues.EV]).save(out);
        TYPES.get(PRESS).recipeBuilder(id("environment/brine")).inputItems(ServiceBlocks.FILTER.get(),2)
                .inputItems(dust,GTMaterials.Carbon,2).inputFluids(GTMaterials.SaltWater.getFluid(3000))
                .outputItems(ServiceBlocks.CAKE.get(),1).outputFluids(GTMaterials.Water.getFluid(2000))
                .duration(80).EUt(GTValues.VA[GTValues.IV]).save(out);
        TYPES.get(PRESS).recipeBuilder(id("environment/sediment")).inputItems(ServiceBlocks.FILTER.get(),4)
                .inputItems(dust,GTMaterials.Calcite,2).inputFluids(GTMaterials.Water.getFluid(4000))
                .outputItems(ServiceBlocks.CAKE.get(),2).outputFluids(GTMaterials.DistilledWater.getFluid(2500))
                .duration(100).EUt(GTValues.VA[GTValues.IV]).save(out);
        TYPES.get(GROUT).recipeBuilder(id("environment/backfill")).inputItems(ServiceBlocks.CAKE.get(),4)
                .inputItems(dust,GTMaterials.Calcite,4).inputFluids(GTMaterials.Water.getFluid(2000))
                .duration(120).EUt(GTValues.VA[GTValues.LuV]).save(out);
        TYPES.get(CLIMATE).recipeBuilder(id("environment/atmosphere"))
                .inputItems(BuiltInRegistries.ITEM.getOptional(id("heavy_elevator_rail_laminate")).orElseThrow())
                .inputFluids(GTMaterials.Water.getFluid(1000),GTMaterials.Oxygen.getFluid(1000))
                .duration(200).EUt(GTValues.VA[GTValues.ZPM]).save(out);
    }
}
