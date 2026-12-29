package cn.minerealms.ImmersiveAstra.mining;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes;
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
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.gregtechceu.gtceu.utils.GTStringUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fluids.FluidStack;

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
            var recipe = upgradedRig(rig.id, rig, 360 + i * 120).inputItems(plate, alloys[i], 4 << i)
                    .outputItems(machine(rig));
            if (i > 0) recipe.inputItems(machine(tiers[i - 1]));
            recipe.save(out);
        }
        addOptionalRecipes(out);
    }

    private static void addOptionalRecipes(Consumer<FinishedRecipe> out) {
        var alloy = AstraIndustryRecipes.optionalPlate(ResourceLocation.parse("gtca:hastealloy_276"));
        if (alloy != null) {
            upgradedRig("gtca_zpm_drill_head", MiningRig.ZPM, 720).inputItems(alloy, 32)
                    .inputItems(machine(MiningRig.LUV)).outputItems(machine(MiningRig.ZPM)).save(out);
        }
        var radiationCasing = AstraIndustryRecipes.optionalItem("gtnn",
                ResourceLocation.parse("gtnn:radiation_proof_machine_casing"));
        if (radiationCasing != null) {
            var shielding = new ItemStack(radiationCasing, 8);
            upgradedRig("gtnn_zpm_radiation_shield", MiningRig.ZPM, 720).inputItems(shielding)
                    .inputItems(plate, GTMaterials.HastelloyC276, 16).inputItems(machine(MiningRig.LUV))
                    .outputItems(machine(MiningRig.ZPM)).save(out);
        }
        if (!ModList.get().isLoaded("pollution")) return;
        var mana = ResourceLocation.parse("pollution:impuremana");
        var fluid = BuiltInRegistries.FLUID.getOptional(mana).orElse(null);
        if (fluid != null && fluid != Fluids.EMPTY) {
            GTRecipeTypes.MIXER_RECIPES.recipeBuilder(id("space_mining/thaumic_drilling_fluid"))
                    .circuitMeta(19).inputItems(com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust, GTMaterials.Barite, 2)
                    .inputFluids(GTMaterials.DistilledWater.getFluid(1000), new FluidStack(fluid, 144))
                    .outputFluids(GTMaterials.DrillingFluid.getFluid(2000)).EUt(GTValues.VA[GTValues.IV]).duration(240).save(out);
        }
    }

    private static GTRecipeBuilder upgradedRig(String name, MiningRig rig, int duration) {
        boolean line = rig.tier >= GTValues.LuV;
        var type = line ? GTRecipeTypes.ASSEMBLY_LINE_RECIPES : GTRecipeTypes.ASSEMBLER_RECIPES;
        var recipe = type.recipeBuilder(id("space_mining/" + name))
                .inputItems(GTMachines.HULL[rig.tier].asStack()).inputItems(CustomTags.CIRCUITS_ARRAY[rig.tier], 2)
                .EUt(GTValues.VA[rig.tier]).duration(duration);
        if (!line) return recipe.circuitMeta(19);
        if (rig == MiningRig.LUV) recipe.scannerResearch(machine(MiningRig.IV).asStack());
        if (rig == MiningRig.ZPM) {
            var sample = machine(MiningRig.LUV).asStack();
            // One scanner recipe unlocks every material variant against the same data stick.
            if (name.equals(rig.id)) recipe.scannerResearch(sample);
            else recipe.researchWithoutRecipe(GTStringUtils.itemStackToString(sample));
        }
        if (rig == MiningRig.UV) {
            return recipe.inputFluids(GTMaterials.SolderingAlloy.getFluid(2304), GTMaterials.Lubricant.getFluid(3000))
                    .stationResearch(research -> research.researchStack(machine(MiningRig.ZPM).asStack())
                            .CWUt(32).EUt(GTValues.VA[GTValues.ZPM]));
        }
        return recipe.inputFluids(GTMaterials.SolderingAlloy.getFluid(rig == MiningRig.LUV ? 576 : 1152))
                .inputFluids(GTMaterials.Lubricant.getFluid(rig == MiningRig.LUV ? 1000 : 2000));
    }
}
