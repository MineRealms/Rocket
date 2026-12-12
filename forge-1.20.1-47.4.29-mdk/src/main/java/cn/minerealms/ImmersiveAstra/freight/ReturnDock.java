package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.hv.HvContent;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration;
import cn.minerealms.ImmersiveAstra.launch.gt.ServiceHatches;
import cn.minerealms.ImmersiveAstra.lunar.LunarContent;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenter;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.RegistryObject;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.pattern.Predicates.*;

public final class ReturnDock {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "return_dock");
    public static final int DEPTH = 9;
    public static final int LANDING_DEPTH = 5;
    public static final long UNLOAD_EU = 8_192;
    public static final RegistryObject<Item> RECOVERED_CAPSULE =
            ExampleMod.ITEMS.register("c20_recovered_capsule", () -> new Item(new Item.Properties().stacksTo(16)));
    private static final ResourceLocation HEAVY_ID = ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "heavy_return_dock");
    private static MultiblockMachineDefinition definition, heavyDefinition;

    private ReturnDock() {}

    public static void init(IEventBus bus) {
        bus.addGenericListener(MachineDefinition.class, ReturnDock::registerMachine);
    }

    public static MultiblockMachineDefinition definition() {
        return definition;
    }

    public static MultiblockMachineDefinition heavyDefinition() { return heavyDefinition; }

    private static void registerMachine(GTCEuAPI.RegisterEvent<ResourceLocation, MachineDefinition> event) {
        definition = registerDock(ID, false);
        heavyDefinition = registerDock(HEAVY_ID, true);
    }

    private static MultiblockMachineDefinition registerDock(ResourceLocation id, boolean heavy) {
        return LaunchComplexRegistration.REGISTRATE.multiblock(id.getPath(), holder -> new ReturnDockMachine(holder, heavy))
                .langValue(heavy ? "Heavy Orbital Freight Recovery Dock" : "Orbital Freight Recovery Dock")
                .tier(heavy ? GTValues.IV : GTValues.HV).rotationState(RotationState.NON_Y_AXIS)
                .allowFlip(false).allowExtendedFacing(false)
                .pattern(def -> pattern(def, heavy))
                .shapeInfos(def -> {
                    int[] aisles = new int[heavy ? 13 : DEPTH];
                    java.util.Arrays.fill(aisles, 1);
                    return List.of(new MultiblockShapeInfo(pattern(def, heavy).getPreview(aisles)));
                })
                .workableCasingModel(ResourceLocation.parse("gtceu:block/casings/solid/machine_casing_solid_steel"),
                        ResourceLocation.parse("gtceu:block/multiblock/assembly_line"))
                .register();
    }

    public static String[] aisle(int depth) {
        String deck = "CCCCCCCCC";
        String ground = "         ";
        String clearance = "         ";
        if (depth == 0) ground = " PP S PP ";
        if (depth == 1) ground = "    B    ";
        if (depth >= 3 && depth <= 7) {
            deck = "CCDDDDDCC";
            ground = depth == 3 || depth == 7 ? " LAAAAAL " : "  AAAAA  ";
            clearance = "  AAAAA  ";
        }
        return new String[]{deck, ground, clearance, clearance, clearance, clearance, clearance};
    }

    public static String[] heavyAisle(int depth) {
        String deck = depth >= 3 && depth <= 11 ? "CCDDDDDDDDDCC" : "CCCCCCCCCCCCC";
        String ground = depth == 0 ? "  PP  S  PP  " : depth == 1 ? "      B      " : "             ";
        String clearance = depth >= 3 && depth <= 11 ? "  AAAAAAAAA  " : "             ";
        if (depth >= 3 && depth <= 11) ground = depth == 3 || depth == 11 ? " LAAAAAAAAAL " : clearance;
        return new String[]{deck, ground, clearance, clearance, clearance, clearance, clearance,
                clearance, clearance, clearance, clearance};
    }

    private static BlockPattern pattern(MultiblockMachineDefinition def, boolean heavy) {
        var shape = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
        for (int depth = 0; depth < (heavy ? 13 : DEPTH); depth++) {
            shape.aisle(heavy ? heavyAisle(depth) : aisle(depth));
        }
        var steel = heavy ? GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get() : GTBlocks.CASING_STEEL_SOLID.get();
        return shape.where('S', controller(blocks(def.getBlock())))
                .where('B', blocks(FreightBlocks.RECEIVE.get()))
                .where('C', blocks(steel))
                .where('D', blocks(GTBlocks.CASING_STAINLESS_CLEAN.get()))
                .where('L', blocks(TelemetryCenter.LIGHT.get()))
                .where('P', ServiceHatches.ports(steel, heavy ? GTValues.IV : GTValues.HV, ServiceHatches.Role.POWER_IN))
                .where('A', air()).where(' ', any()).build();
    }

    static BlockPos socket(BlockPos controller, Direction front) {
        return controller.relative(front.getOpposite());
    }

    public static BlockPos landing(BlockPos controller, Direction front) {
        return controller.relative(front.getOpposite(), LANDING_DEPTH);
    }

    static ReturnDockMachine find(ServerLevel level, FreightPort port, UUID operator, BlockPos expected, HvVehicle vehicle) {
        if (level == null) return null;
        var telemetry = TelemetryAssets.get(level.getServer());
        for (Direction front : Direction.Plane.HORIZONTAL) {
            BlockPos controller = port.address.pos().relative(front);
            if ((expected != null && !expected.equals(controller)) || !level.hasChunkAt(controller)) continue;
            if (!(MetaMachine.getMachine(level, controller) instanceof ReturnDockMachine dock)
                    || dock.heavy() != (vehicle == HvVehicle.H40) || dock.getFrontFacing() != front || !dock.isFormed()) continue;
            var registration = telemetry.registered(level, controller);
            if (registration != null && registration.type().equals(dock.heavy() ? HEAVY_ID : ID)
                    && (registration.owner().equals(operator) || registration.owner().equals(port.owner))) return dock;
        }
        return null;
    }

    public static void recipes(Consumer<FinishedRecipe> recipes) {
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "freight/heavy_return_dock"))
                .inputItems(GTMachines.HULL[GTValues.IV].asStack())
                .inputItems(CustomTags.IV_CIRCUITS, 4)
                .inputItems(GTItems.SENSOR_IV.asStack(4))
                .inputItems(GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.asStack(8))
                .outputItems(heavyDefinition.asStack()).EUt(GTValues.VA[GTValues.IV]).duration(720).save(recipes);
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "freight/return_dock"))
                .inputItems(GTMachines.HULL[GTValues.HV].asStack())
                .inputItems(CustomTags.HV_CIRCUITS, 2)
                .inputItems(GTItems.SENSOR_HV.asStack(2))
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.asStack(2))
                .inputItems(GTBlocks.CASING_STAINLESS_CLEAN.asStack(4))
                .outputItems(definition.asStack()).EUt(GTValues.VA[GTValues.HV]).duration(360).save(recipes);
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "freight/refurbish_c20_capsule"))
                .inputItems(RECOVERED_CAPSULE.get())
                .inputItems(LunarContent.THERMAL_SHIELD.get())
                .inputItems(HvContent.SEAL.get(), 2)
                .outputItems(LunarContent.C20_CAPSULE.get())
                .EUt(GTValues.VA[GTValues.HV]).duration(480).save(recipes);
    }
}
