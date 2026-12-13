package cn.minerealms.ImmersiveAstra.mining;

import cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes;
import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import com.lowdragmc.lowdraglib.gui.texture.ProgressTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.EnumMap;
import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;
import static com.gregtechceu.gtceu.api.pattern.Predicates.*;

public final class SpaceMining {
    private static final EnumMap<MiningRig, MultiblockMachineDefinition> MACHINES = new EnumMap<>(MiningRig.class);
    private static final ResourceLocation TYPE = id("space_mining");
    static GTRecipeType recipes;

    private SpaceMining() {}

    public static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(IA.MODID, path); }
    public static MultiblockMachineDefinition machine(MiningRig rig) { return MACHINES.get(rig); }

    public static void init(IEventBus bus) {
        PlanetMiningFluids.init(bus);
        bus.addGenericListener(GTRecipeType.class, SpaceMining::registerType);
        bus.addGenericListener(MachineDefinition.class, SpaceMining::registerMachines);
        if (Boolean.getBoolean("astra.mining.fixture")) {
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(MiningVerification::commands);
        }
    }

    private static void registerType(GTCEuAPI.RegisterEvent<ResourceLocation, GTRecipeType> event) {
        recipes = new GTRecipeType(TYPE, GTRecipeTypes.MULTIBLOCK).setMaxIOSize(0, 1, 1, 1)
                .setEUIO(IO.IN).setProgressBar(GuiTextures.PROGRESS_BAR_ARROW, ProgressTexture.FillDirection.LEFT_TO_RIGHT);
        GTRegistries.register(BuiltInRegistries.RECIPE_TYPE, TYPE, recipes);
        GTRegistries.register(BuiltInRegistries.RECIPE_SERIALIZER, TYPE, new GTRecipeSerializer());
        event.register(TYPE, recipes);
    }

    private static void registerMachines(GTCEuAPI.RegisterEvent<ResourceLocation, MachineDefinition> event) {
        for (var rig : MiningRig.values()) {
            var machine = LaunchComplexRegistration.REGISTRATE.multiblock(rig.id, holder -> new SpaceMiningMachine(holder, rig))
                    .langValue(GTValues.VN[rig.tier] + " Space Mining Rig").tier(rig.tier).recipeType(recipes)
                    .rotationState(RotationState.NON_Y_AXIS).allowFlip(false).allowExtendedFacing(false)
                    .pattern(definition -> {
                        var pattern = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
                        for (int z = 0; z < rig.width; z++) {
                            var rows = new String[rig.height];
                            for (int y = 0; y < rig.height; y++) {
                                var row = new StringBuilder(rig.width);
                                for (int x = 0; x < rig.width; x++) row.append(rig.symbol(x, y, z));
                                rows[y] = row.toString();
                            }
                            pattern.aisle(rows);
                        }
                        pattern.where('S', controller(blocks(definition.getBlock()))).where(' ', any());
                        for (char symbol : "CDEIOF".toCharArray()) pattern.where(symbol, blocks(rig.block(symbol)));
                        return pattern.build();
                    }).workableCasingModel(ResourceLocation.parse("gtceu:block/casings/solid/machine_casing_" + rig.casingTexture),
                            ResourceLocation.parse("gtceu:block/multiblock/assembly_line")).register();
            MACHINES.put(rig, machine);
        }
    }

    public static void addRecipes(Consumer<FinishedRecipe> out) {
        var alloys = new com.gregtechceu.gtceu.api.data.chemical.material.Material[]{
                GTMaterials.Titanium, GTMaterials.TungstenSteel, GTMaterials.HastelloyX, GTMaterials.HastelloyC276,
                GTMaterials.NaquadahAlloy};
        var tiers = MiningRig.values();
        for (int i = 0; i < tiers.length; i++) {
            var rig = tiers[i];
            var key = id("space_mining/" + rig.id);
            int duration = 360 + i * 120;
            var recipe = switch (rig) {
                case LUV -> AstraIndustryRecipes.luvLine(key, machine(MiningRig.IV).asStack(), duration);
                case UV -> GTRecipeTypes.ASSEMBLY_LINE_RECIPES.recipeBuilder(key)
                        .inputFluids(GTMaterials.SolderingAlloy.getFluid(2304), GTMaterials.Lubricant.getFluid(3000))
                        .stationResearch(research -> research.researchStack(machine(MiningRig.ZPM).asStack())
                                .CWUt(32).EUt(GTValues.VA[GTValues.ZPM]))
                        .EUt(GTValues.VA[GTValues.UV]).duration(duration);
                default -> GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(key).circuitMeta(19)
                        .EUt(GTValues.VA[rig.tier]).duration(duration);
            };
            recipe
                    .inputItems(GTMachines.HULL[rig.tier].asStack()).inputItems(plate, alloys[i], 4 << i)
                    .inputItems(CustomTags.CIRCUITS_ARRAY[rig.tier], 2).outputItems(machine(rig));
            if (i > 0) recipe.inputItems(machine(tiers[i - 1]));
            recipe.save(out);
        }
        addOptionalRecipes(out);
    }

    private static void addOptionalRecipes(Consumer<FinishedRecipe> out) {
        var alloy = GTCEuAPI.materialManager.getMaterial("gtca:hastealloy_276");
        if (alloy != null) {
            gtAssembler("gtca_zpm_drill_head", MiningRig.ZPM).inputItems(plate, alloy, 32)
                    .inputItems(machine(MiningRig.LUV)).outputItems(machine(MiningRig.ZPM)).save(out);
        }
        var radiationCasing = ResourceLocation.parse("gtnn:radiation_proof_machine_casing");
        if (ForgeRegistries.ITEMS.containsKey(radiationCasing)) {
            var shielding = new ItemStack(ForgeRegistries.ITEMS.getValue(radiationCasing), 8);
            gtAssembler("gtnn_zpm_radiation_shield", MiningRig.ZPM).inputItems(shielding)
                    .inputItems(plate, GTMaterials.HastelloyC276, 16).inputItems(machine(MiningRig.LUV))
                    .outputItems(machine(MiningRig.ZPM)).save(out);
        }
        var mana = ResourceLocation.parse("pollution:impuremana");
        if (ForgeRegistries.FLUIDS.containsKey(mana)) {
            GTRecipeTypes.MIXER_RECIPES.recipeBuilder(id("space_mining/thaumic_drilling_fluid"))
                    .circuitMeta(19).inputItems(com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust, GTMaterials.Barite, 2)
                    .inputFluids(GTMaterials.DistilledWater.getFluid(1000), new FluidStack(ForgeRegistries.FLUIDS.getValue(mana), 144))
                    .outputFluids(GTMaterials.DrillingFluid.getFluid(2000)).EUt(GTValues.VA[GTValues.IV]).duration(240).save(out);
        }
    }

    private static com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder gtAssembler(String name, MiningRig rig) {
        return GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("space_mining/" + name)).circuitMeta(20)
                .inputItems(GTMachines.HULL[rig.tier].asStack()).inputItems(CustomTags.CIRCUITS_ARRAY[rig.tier], 2)
                .EUt(GTValues.VA[rig.tier]).duration(720);
    }
}
