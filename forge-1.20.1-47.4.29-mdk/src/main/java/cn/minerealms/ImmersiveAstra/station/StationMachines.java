package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.eventbus.api.IEventBus;
import cn.minerealms.ImmersiveAstra.station.lighting.StationLighting;
import static com.gregtechceu.gtceu.api.pattern.Predicates.*;

public final class StationMachines {
    public static MultiblockMachineDefinition CORE;
    private StationMachines(){}
    public static void init(IEventBus bus){
        bus.addGenericListener(MachineDefinition.class,StationMachines::register);
        StationModules.init(bus);
        StationHatchRelay.init();
    }
    private static void register(GTCEuAPI.RegisterEvent<ResourceLocation,MachineDefinition> event){
        CORE=LaunchComplexRegistration.REGISTRATE.multiblock("s0_orbital_command_core",StationMachine::new)
            .langValue("S-0 Orbital Mission Core").rotationState(RotationState.NON_Y_AXIS).allowFlip(false).allowExtendedFacing(false).tier(GTValues.HV)
            .pattern(def -> pattern(def, StationLayout.PHASED))
            .workableCasingModel(ResourceLocation.parse("gtceu:block/casings/solid/machine_casing_solid_steel"),ResourceLocation.parse("gtceu:block/multiblock/assembly_line")).register();
    }

    static BlockPattern pattern(MultiblockMachineDefinition def, StationLayout layout) {
        var pattern = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
        int min = StationTemplate.coreMin(layout);
        int max = StationTemplate.coreMax(layout);
        for (int depth = 0; depth < layout.serviceLength; depth++) {
            String[] rows = new String[max - min + 1];
            for (int y = min; y <= max; y++) {
                var row = new StringBuilder(rows.length);
                for (int x = min; x <= max; x++) row.append(StationTemplate.symbol(x, y, depth, layout));
                rows[y - min] = row.toString();
            }
            pattern.aisle(rows);
        }
        return pattern.where('S', controller(blocks(def.getBlock())))
                .where('D', blocks(StationBlocks.FLOOR.get())).where('W', blocks(StationBlocks.WINDOW.get()))
                .where('C', blocks(StationBlocks.CASING.get())).where('H', blocks(Blocks.IRON_DOOR))
                .where('R', blocks(GTBlocks.CASING_STEEL_SOLID.get()))
                .where('P', blocks(StationBlocks.BULKHEAD.get()))
                .where('I', blocks(GTMachines.ITEM_IMPORT_BUS[GTValues.HV].getBlock()))
                .where('O', blocks(GTMachines.ITEM_EXPORT_BUS[GTValues.HV].getBlock()))
                .where('F', blocks(GTMachines.FLUID_IMPORT_HATCH[GTValues.HV].getBlock()))
                .where('E', blocks(GTMachines.ENERGY_INPUT_HATCH[GTValues.HV].getBlock()))
                .where('A', any()).where(' ', layout.cylindrical() ? any() : air().or(blocks(
                        StationLighting.PANEL.get(), StationLighting.INDUSTRIAL.get(), StationLighting.STRIP_2.get(),
                        StationLighting.STRIP_3.get(), StationLighting.STRIP_4.get()))).build();
    }
}
