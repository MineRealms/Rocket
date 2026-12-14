package cn.minerealms.ImmersiveAstra.shipyard;

import cn.minerealms.ImmersiveAstra.core.celestial.TransitPlan;
import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration;
import cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyardTier.Hull;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.lowdragmc.lowdraglib.gui.texture.ProgressTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.IEventBus;

import java.util.EnumMap;
import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;
import static com.gregtechceu.gtceu.api.pattern.Predicates.*;

public final class OrbitalShipyards {
    private static final EnumMap<OrbitalShipyardTier, MultiblockMachineDefinition> MACHINES =
            new EnumMap<>(OrbitalShipyardTier.class);
    private static final ResourceLocation TYPE = id("orbital_shipyard");
    private static GTRecipeType recipes;
    private static MultiblockMachineDefinition drive;
    public static MultiblockMachineDefinition driveBay() { return drive; }

    private OrbitalShipyards() {}

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("immersiveastra", path); }

    public static MultiblockMachineDefinition machine(OrbitalShipyardTier tier) { return MACHINES.get(tier); }

    public static void init(IEventBus bus) {
        bus.addGenericListener(GTRecipeType.class, OrbitalShipyards::registerType);
        bus.addGenericListener(MachineDefinition.class, OrbitalShipyards::registerMachines);
        MinecraftForge.EVENT_BUS.addListener(OrbitalShipyards::interact);
    }

    private static void registerType(GTCEuAPI.RegisterEvent<ResourceLocation, GTRecipeType> event) {
        recipes = new GTRecipeType(TYPE, GTRecipeTypes.MULTIBLOCK).setMaxIOSize(3, 0, 2, 0).setEUIO(IO.IN)
                .setProgressBar(GuiTextures.PROGRESS_BAR_ARROW, ProgressTexture.FillDirection.LEFT_TO_RIGHT);
        GTRegistries.register(BuiltInRegistries.RECIPE_TYPE, TYPE, recipes);
        GTRegistries.register(BuiltInRegistries.RECIPE_SERIALIZER, TYPE, new GTRecipeSerializer());
        event.register(TYPE, recipes);
    }

    private static void registerMachines(GTCEuAPI.RegisterEvent<ResourceLocation, MachineDefinition> event) {
        drive = LaunchComplexRegistration.REGISTRATE.multiblock("orbital_drive_bay", DriveBayMachine::new)
                .langValue("Orbital Drive Bay").tier(GTValues.IV).recipeType(GTRecipeTypes.ASSEMBLER_RECIPES)
                .rotationState(RotationState.NON_Y_AXIS).allowFlip(false).allowExtendedFacing(false)
                .pattern(definition -> FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK)
                        .aisle("CCC","ISO","CEC")
                        .aisle("TCT","FCF","TCT")
                        .aisle("CCC","CEC","CCC")
                        .where('S',controller(blocks(definition.getBlock())))
                        .where('C',blocks(GTBlocks.CASING_TITANIUM_STABLE.get()))
                        .where('T',frames(GTMaterials.TungstenSteel))
                        .where('I',blocks(GTMachines.ITEM_IMPORT_BUS[GTValues.IV].getBlock()))
                        .where('O',blocks(GTMachines.ITEM_EXPORT_BUS[GTValues.IV].getBlock()))
                        .where('F',blocks(GTMachines.FLUID_IMPORT_HATCH[GTValues.IV].getBlock()))
                        .where('E',abilities(com.gregtechceu.gtceu.api.machine.multiblock.PartAbility.INPUT_ENERGY))
                        .build())
                .workableCasingModel(ResourceLocation.parse("gtceu:block/casings/solid/machine_casing_stable_titanium"),
                        ResourceLocation.parse("gtceu:block/multiblock/assembly_line")).register();
        for (var yard : OrbitalShipyardTier.values()) {
            var machine = LaunchComplexRegistration.REGISTRATE.multiblock(yard.id(), holder -> new OrbitalShipyardMachine(holder, yard))
                    .langValue(yard.displayName()).tier(yard.voltageTier()).recipeType(recipes)
                    .rotationState(RotationState.NON_Y_AXIS).allowFlip(false).allowExtendedFacing(false)
                    .pattern(definition -> {
                        var pattern = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
                        for (int z = 0; z < yard.length(); z++) {
                            var rows = new String[yard.height()];
                            for (int y = 0; y < yard.height(); y++) {
                                var row = new StringBuilder(yard.width());
                                for (int x = 0; x < yard.width(); x++) row.append(yard.symbol(x, y, z));
                                rows[y] = row.toString();
                            }
                            pattern.aisle(rows);
                        }
                        int voltage = yard.voltageTier();
                        return pattern.where('S', controller(blocks(definition.getBlock()))).where(' ', any()).where('A', air())
                                .where('T', frames(alloy(yard))).where('C', blocks(GTBlocks.CASING_TITANIUM_STABLE.get()))
                                .where('I', blocks(GTMachines.ITEM_IMPORT_BUS[voltage].getBlock()))
                                .where('E', blocks(GTMachines.ENERGY_INPUT_HATCH[voltage].getBlock()))
                                .where('F', blocks(GTMachines.FLUID_IMPORT_HATCH[voltage].getBlock())).build();
                    }).workableCasingModel(ResourceLocation.parse("gtceu:block/casings/solid/machine_casing_stable_titanium"),
                            ResourceLocation.parse("gtceu:block/multiblock/assembly_line")).register();
            MACHINES.put(yard, machine);
        }
    }

    public static void addRecipes(Consumer<FinishedRecipe> out) {
        var tiers = OrbitalShipyardTier.values();
        for (int i = 0; i < tiers.length; i++) {
            var yard = tiers[i];
            int voltage = yard.voltageTier();
            boolean dryDock = yard == OrbitalShipyardTier.DRY_DOCK;
            var key = id("orbital_shipyard/" + yard.id());
            var recipe = (dryDock ? GTRecipeTypes.ASSEMBLY_LINE_RECIPES : GTRecipeTypes.ASSEMBLER_RECIPES).recipeBuilder(key)
                    .inputItems(GTMachines.HULL[voltage].asStack()).inputItems(plate, alloy(yard), 16 << i)
                    .inputItems(CustomTags.CIRCUITS_ARRAY[voltage], 4).outputItems(machine(yard))
                    .duration(480 + i * 240).EUt(GTValues.VA[voltage]);
            if (dryDock) {
                recipe.scannerResearch(machine(tiers[i - 1]).asStack())
                        .inputFluids(GTMaterials.SolderingAlloy.getFluid(1152), GTMaterials.Lubricant.getFluid(2000));
            } else recipe.circuitMeta(23);
            if (i > 0) recipe.inputItems(machine(tiers[i - 1]));
            recipe.save(out);
            for (var hull : yard.hulls()) {
                for (int stage = 0; stage < Hull.STAGES; stage++) stageRecipe(yard, hull, stage).save(out);
            }
        }
    }

    static GTRecipe service(int grade) {
        var builder=GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("drive_bay/service_"+grade));
        if(grade==0) return builder.inputFluids(GTMaterials.Hydrogen.getFluid(50)).duration(1).EUt(1).buildRawRecipe();
        var cartridge=net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id(TransitPlan.cartridge(grade)));
        var spent=net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id("spent_cartridge"));
        return builder.inputItems(new net.minecraft.world.item.ItemStack(cartridge))
                .inputFluids((grade==5?GTMaterials.Helium:GTMaterials.Hydrogen).getFluid(TransitPlan.fluid(grade)))
                .outputItems(new net.minecraft.world.item.ItemStack(spent))
                .duration(TransitPlan.serviceTicks(grade)).EUt(TransitPlan.power(grade)).buildRawRecipe();
    }

    static GTRecipe recipe(OrbitalShipyardTier yard, Hull hull, int stage) {
        return stageRecipe(yard, hull, stage).buildRawRecipe();
    }

    private static GTRecipeBuilder stageRecipe(OrbitalShipyardTier yard, Hull hull, int stage) {
        int multiplier = multiplier(hull);
        int voltage = yard.voltageTier();
        var recipe = recipes.recipeBuilder(id("orbital_shipyard/" + hull.key() + "_" + stage))
                .duration(hull.ticks(stage)).EUt(GTValues.VA[voltage]);
        return switch (stage) {
            case 0 -> recipe.inputItems(plate, hullPlate(yard, hull), 12 * multiplier)
                    .inputFluids(GTMaterials.SolderingAlloy.getFluid(144 * multiplier));
            case 1 -> recipe.inputItems(CustomTags.CIRCUITS_ARRAY[voltage], 2 * multiplier)
                    .inputItems(switch (hull) {
                        case PROBE -> GTItems.SENSOR_EV.get();
                        case SHUTTLE -> GTItems.ELECTRIC_MOTOR_IV.get();
                        case LANDER -> GTItems.ELECTRIC_PUMP_IV.get();
                        case FREIGHTER -> GTItems.ELECTRIC_MOTOR_LuV.get();
                    }, multiplier)
                    .inputItems(plate, GTMaterials.Polybenzimidazole, 2 * multiplier);
            case 2 -> recipe.inputFluids(fuel(hull).getFluid(hull.fuel()))
                    .inputFluids(GTMaterials.Oxygen.getFluid(500 * multiplier));
            default -> throw new IllegalArgumentException("Invalid shipyard stage " + stage);
        };
    }

    static Component bill(OrbitalShipyardTier yard, Hull hull, int stage) {
        int n = multiplier(hull);
        return switch (stage) {
            case 0 -> OrbitalShipyardMachine.message("bill.frame", 12 * n, hullPlate(yard, hull).getLocalizedName(), 144 * n);
            case 1 -> OrbitalShipyardMachine.message("bill.systems", 2 * n, n, 2 * n,
                    OrbitalShipyardMachine.message("part." + hull.key()));
            case 2 -> OrbitalShipyardMachine.message("bill.provision", hull.fuel(), 500 * n,
                    OrbitalShipyardMachine.message("fuel." + hull.key()));
            default -> Component.empty();
        };
    }

    private static int multiplier(Hull hull) {
        return switch (hull) {
            case PROBE -> 1;
            case SHUTTLE, LANDER -> 2;
            case FREIGHTER -> 4;
        };
    }

    private static Material fuel(Hull hull) {
        return switch (hull) {
            case PROBE -> GTMaterials.Nitrogen;
            case SHUTTLE -> GTMaterials.Argon;
            case LANDER -> GTMaterials.RocketFuel;
            case FREIGHTER -> GTMaterials.Xenon;
        };
    }

    // GT indexes recipes by input identities, not quantities. Keep each hull stage unambiguous.
    private static Material hullPlate(OrbitalShipyardTier yard, Hull hull) {
        return hull == Hull.LANDER ? GTMaterials.HSSG : alloy(yard);
    }

    private static Material alloy(OrbitalShipyardTier yard) {
        return switch (yard) {
            case ASSEMBLY_RACK -> GTMaterials.Titanium;
            case LAUNCH_PORT -> GTMaterials.TungstenSteel;
            case DRY_DOCK -> GTMaterials.HSSE;
        };
    }

    private static void interact(PlayerInteractEvent.RightClickBlock event) {
        if (event.getEntity() instanceof ServerPlayer pilot && event.getHand() == InteractionHand.MAIN_HAND
                && pilot.isAlive() && !pilot.isSpectator()
                && DriveBayMachine.interact(pilot,event.getPos())) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getHand() != InteractionHand.MAIN_HAND
                || !player.isShiftKeyDown() || !player.getMainHandItem().isEmpty() || !player.isAlive() || player.isSpectator()
                || !(MetaMachine.getMachine(player.serverLevel(), event.getPos()) instanceof OrbitalShipyardMachine yard)) return;
        yard.interact(player);
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }
}
