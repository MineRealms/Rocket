package cn.minerealms.ImmersiveAstra.launch.gt;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.launch.FoundationLayout;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.api.data.RotationState;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.IEventBus;

import static com.gregtechceu.gtceu.api.pattern.Predicates.*;
import static cn.minerealms.ImmersiveAstra.launch.gt.ServiceHatches.Role.*;

/** Loaded only by the GT-present branch of the mod constructor. */
public final class LaunchComplexRegistration {
    public static final GTRegistrate REGISTRATE = GTRegistrate.create(ExampleMod.MODID);
    public static MultiblockMachineDefinition LAUNCH_COMPLEX;

    private LaunchComplexRegistration() {}

    public static void init(IEventBus bus) {
        REGISTRATE.registerEventListeners(bus);
        bus.addGenericListener(MachineDefinition.class, LaunchComplexRegistration::registerMachines);
    }

    private static void registerMachines(GTCEuAPI.RegisterEvent<ResourceLocation, MachineDefinition> event) {
        LAUNCH_COMPLEX = REGISTRATE.multiblock("launch_complex", LaunchComplexMachine::new)
                .langValue("Launch Complex Controller")
                .rotationState(RotationState.NON_Y_AXIS)
                .allowFlip(false).allowExtendedFacing(false).tier(GTValues.EV)
                .pattern(definition -> pattern(definition, false))
                .workableCasingModel(ResourceLocation.fromNamespaceAndPath("gtceu",
                                "block/casings/solid/machine_casing_solid_steel"),
                        ResourceLocation.fromNamespaceAndPath("gtceu", "block/multiblock/assembly_line"))
                .register();
    }

    static com.gregtechceu.gtceu.api.pattern.BlockPattern pattern(MultiblockMachineDefinition definition, boolean legacy) {
        var pattern = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
        for (int z = legacy ? 0 : FoundationLayout.CONTROLLER_Z; z < FoundationLayout.DEPTH; z++) {
            var aisle = FoundationLayout.aisle(z, legacy);
            for (int y = 0; y < aisle.length; y++) aisle[y] = aisle[y].replaceAll("[EIFOD]", "H");
            pattern.aisle(aisle);
        }
        var steel = GTBlocks.CASING_STEEL_SOLID.get();
        return pattern.where('S', controller(blocks(definition.getBlock())))
                .where('C', blocks(steel))
                .where('H', ServiceHatches.ports(steel, GTValues.EV, POWER_IN, INPUT, OUTPUT, FLUID_IN, FLUID_IN, FLUID_OUT))
                .where(' ', any()).build();
    }
}
