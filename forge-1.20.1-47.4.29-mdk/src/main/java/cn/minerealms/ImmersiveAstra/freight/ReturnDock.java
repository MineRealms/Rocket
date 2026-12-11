package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.hv.HvContent;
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
    private static MultiblockMachineDefinition definition;

    private ReturnDock() {}

    public static void init(IEventBus bus) {
        bus.addGenericListener(MachineDefinition.class, ReturnDock::registerMachine);
    }

    public static MultiblockMachineDefinition definition() {
        return definition;
    }

    private static void registerMachine(GTCEuAPI.RegisterEvent<ResourceLocation, MachineDefinition> event) {
        definition = LaunchComplexRegistration.REGISTRATE.multiblock(ID.getPath(), ReturnDockMachine::new)
                .langValue("Orbital Freight Recovery Dock").tier(GTValues.HV).rotationState(RotationState.NON_Y_AXIS)
                .allowFlip(false).allowExtendedFacing(false)
                .pattern(ReturnDock::pattern)
                .shapeInfos(def -> List.of(new MultiblockShapeInfo(pattern(def).getPreview(new int[]{1,1,1,1,1,1,1,1,1}))))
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

    private static BlockPattern pattern(MultiblockMachineDefinition def) {
        var shape = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
        for (int depth = 0; depth < DEPTH; depth++) {
            shape.aisle(aisle(depth));
        }
        var steel = GTBlocks.CASING_STEEL_SOLID.get();
        return shape.where('S', controller(blocks(def.getBlock())))
                .where('B', blocks(FreightBlocks.RECEIVE.get()))
                .where('C', blocks(steel))
                .where('D', blocks(GTBlocks.CASING_STAINLESS_CLEAN.get()))
                .where('L', blocks(TelemetryCenter.LIGHT.get()))
                .where('P', ServiceHatches.ports(steel, GTValues.HV, ServiceHatches.Role.POWER_IN))
                .where('A', air()).where(' ', any()).build();
    }

    static BlockPos socket(BlockPos controller, Direction front) {
        return controller.relative(front.getOpposite());
    }

    public static BlockPos landing(BlockPos controller, Direction front) {
        return controller.relative(front.getOpposite(), LANDING_DEPTH);
    }

    static ReturnDockMachine find(ServerLevel level, FreightPort port, UUID operator, BlockPos expected) {
        if (level == null) return null;
        var telemetry = TelemetryAssets.get(level.getServer());
        for (Direction front : Direction.Plane.HORIZONTAL) {
            BlockPos controller = port.address.pos().relative(front);
            if ((expected != null && !expected.equals(controller)) || !level.hasChunkAt(controller)) continue;
            if (!(MetaMachine.getMachine(level, controller) instanceof ReturnDockMachine dock)
                    || dock.getFrontFacing() != front || !dock.isFormed()) continue;
            var registration = telemetry.registered(level, controller);
            if (registration != null && registration.type().equals(ID)
                    && (registration.owner().equals(operator) || registration.owner().equals(port.owner))) return dock;
        }
        return null;
    }

    public static void recipes(Consumer<FinishedRecipe> recipes) {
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
