package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetrySystems;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.RotationState;
import com.gregtechceu.gtceu.api.multiblock.BlockPattern;
import com.gregtechceu.gtceu.api.multiblock.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.util.RelativeDirection;
import com.gregtechceu.gtceu.data.block.GTBlocks;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import com.gregtechceu.gtceu.data.tag.CustomTags;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;

import static com.gregtechceu.gtceu.api.multiblock.Predicates.*;

public final class ReturnDock {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "return_dock");
    public static final int DEPTH = 9;
    public static final int LANDING_DEPTH = 5;
    public static final long UNLOAD_EU = 8_192;
    public static final DeferredHolder<Item, Item> RECOVERED_CAPSULE =
            Astra.ITEMS.register("c20_recovered_capsule", () -> new Item(new Item.Properties().stacksTo(16)));
    private static final ResourceLocation HEAVY_ID = ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "heavy_return_dock");
    private static MultiblockMachineDefinition definition, heavyDefinition;

    private ReturnDock() {}

    public static void init(IEventBus bus) {
        bus.addListener(ReturnDock::registerMachine);
    }

    public static MultiblockMachineDefinition definition() {
        return definition;
    }

    public static MultiblockMachineDefinition heavyDefinition() { return heavyDefinition; }

    private static void registerMachine(net.neoforged.neoforge.registries.RegisterEvent event) {
        if (definition != null) return;
        definition = registerDock(ID, false);
        heavyDefinition = registerDock(HEAVY_ID, true);
    }

    private static MultiblockMachineDefinition registerDock(ResourceLocation id, boolean heavy) {
        return cn.minerealms.ImmersiveAstra.AstraGTAddon.REGISTRATE.multiblock(id.getPath(), holder -> new ReturnDockMachine(holder, heavy))
                .langValue(heavy ? "Heavy Orbital Freight Recovery Dock" : "Orbital Freight Recovery Dock")
                .tier(heavy ? GTValues.IV : GTValues.HV).rotationState(RotationState.NON_Y_AXIS)
                .allowFlip(false).allowExtendedFacing(false)
                .pattern(def -> pattern(def, heavy))
                .simpleModel(ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "block/machine/base/" + id.getPath()))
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

    static net.minecraft.world.level.block.Block[] energyHatches(boolean heavy) {
        return java.util.Arrays.stream(GTMachines.ENERGY_INPUT_HATCH).skip(heavy ? GTValues.IV : GTValues.HV)
                .filter(java.util.Objects::nonNull).map(machine -> machine.getBlock())
                .toArray(net.minecraft.world.level.block.Block[]::new);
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
                .where('L', blocks(TelemetrySystems.LIGHT.get()))
                .where('P', blocks(steel).or(blocks(energyHatches(heavy)).setExactLimit(1).setPreviewCount(1)))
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

    public static void recipes(RecipeOutput recipes) {
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "freight/heavy_return_dock"))
                .inputItems(GTMachines.HULL[GTValues.IV].asStack())
                .inputItems(CustomTags.IV_CIRCUITS, 4)
                .inputItems(GTItems.SENSOR_IV.asStack(4))
                .inputItems(GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.asStack(8))
                .outputItems(heavyDefinition.asStack()).EUt(GTValues.VA[GTValues.IV]).duration(720).save(recipes);
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "freight/return_dock"))
                .inputItems(GTMachines.HULL[GTValues.HV].asStack())
                .inputItems(CustomTags.HV_CIRCUITS, 2)
                .inputItems(GTItems.SENSOR_HV.asStack(2))
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.asStack(2))
                .inputItems(GTBlocks.CASING_STAINLESS_CLEAN.asStack(4))
                .outputItems(definition.asStack()).EUt(GTValues.VA[GTValues.HV]).duration(360).save(recipes);
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "freight/refurbish_c20_capsule"))
                .inputItems(RECOVERED_CAPSULE.get())
                .inputItems(cn.minerealms.ImmersiveAstra.propulsion.Propulsion.THERMAL_SHIELD.get())
                .inputItems(cn.minerealms.ImmersiveAstra.propulsion.Propulsion.SEAL.get(), 2)
                .outputItems(cn.minerealms.ImmersiveAstra.propulsion.Propulsion.C20_CAPSULE.get())
                .EUt(GTValues.VA[GTValues.HV]).duration(480).save(recipes);
    }
}
