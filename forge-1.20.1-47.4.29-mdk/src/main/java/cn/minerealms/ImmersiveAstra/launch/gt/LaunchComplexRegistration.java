package cn.minerealms.ImmersiveAstra.launch.gt;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.launch.FoundationLayout;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.api.data.RotationState;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.IEventBus;

import static com.gregtechceu.gtceu.api.pattern.Predicates.*;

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
                .pattern(definition -> {
                    var pattern = FactoryBlockPattern.start(RelativeDirection.RIGHT,
                            RelativeDirection.UP, RelativeDirection.BACK);
                    for (int z = 0; z < FoundationLayout.DEPTH; z++) pattern.aisle(FoundationLayout.aisle(z));
                    return pattern
                            .where('S', controller(blocks(definition.getBlock())))
                            .where('C', blocks(GTBlocks.CASING_STEEL_SOLID.get()))
                            .where('E', blocks(GTMachines.ENERGY_INPUT_HATCH[GTValues.EV].getBlock()))
                            .where('I', blocks(GTMachines.ITEM_IMPORT_BUS[GTValues.EV].getBlock()))
                            .where('F', blocks(GTMachines.FLUID_IMPORT_HATCH[GTValues.EV].getBlock()))
                            .where('O', blocks(GTMachines.ITEM_EXPORT_BUS[GTValues.EV].getBlock()))
                            .where('D', blocks(GTMachines.FLUID_EXPORT_HATCH[GTValues.EV].getBlock()))
                            .where(' ', any()).build();
                })
                .workableCasingModel(ResourceLocation.fromNamespaceAndPath("gtceu",
                                "block/casings/solid/machine_casing_solid_steel"),
                        ResourceLocation.fromNamespaceAndPath("gtceu", "block/multiblock/assembly_line"))
                .register();
    }
}
