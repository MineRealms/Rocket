package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.common.data.GTMachines;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.eventbus.api.IEventBus;
import static com.gregtechceu.gtceu.api.pattern.Predicates.*;

public final class StationMachines {
    public static MultiblockMachineDefinition CORE;
    private StationMachines(){}
    public static void init(IEventBus bus){
        bus.addGenericListener(MachineDefinition.class,StationMachines::register);
        StationHatchRelay.init();
    }
    private static void register(GTCEuAPI.RegisterEvent<ResourceLocation,MachineDefinition> event){
        CORE=LaunchComplexRegistration.REGISTRATE.multiblock("s0_orbital_command_core",StationMachine::new)
            .langValue("S-0 Orbital Mission Core").rotationState(RotationState.NON_Y_AXIS).allowFlip(false).allowExtendedFacing(false).tier(GTValues.HV)
            .pattern(def->{var p=FactoryBlockPattern.start(RelativeDirection.RIGHT,RelativeDirection.UP,RelativeDirection.BACK);
                for(int z=0;z<7;z++){String[] rows=new String[5];for(int y=0;y<5;y++){StringBuilder r=new StringBuilder();for(int x=0;x<5;x++)r.append(StationTemplate.symbol(x,y,z));rows[y]=r.toString();}p.aisle(rows);}
                return p.where('S',controller(blocks(def.getBlock()))).where('D',blocks(StationBlocks.FLOOR.get())).where('W',blocks(StationBlocks.WINDOW.get())).where('C',blocks(StationBlocks.CASING.get())).where('H',blocks(Blocks.IRON_DOOR))
                    .where('I',blocks(GTMachines.ITEM_IMPORT_BUS[GTValues.HV].getBlock())).where('O',blocks(GTMachines.ITEM_EXPORT_BUS[GTValues.HV].getBlock())).where('F',blocks(GTMachines.FLUID_IMPORT_HATCH[GTValues.HV].getBlock())).where('E',blocks(GTMachines.ENERGY_INPUT_HATCH[GTValues.HV].getBlock())).where(' ',air().or(blocks(cn.minerealms.ImmersiveAstra.station.lighting.StationLighting.PANEL.get(),
                            cn.minerealms.ImmersiveAstra.station.lighting.StationLighting.INDUSTRIAL.get(),
                            cn.minerealms.ImmersiveAstra.station.lighting.StationLighting.STRIP_2.get(),
                            cn.minerealms.ImmersiveAstra.station.lighting.StationLighting.STRIP_3.get(),
                            cn.minerealms.ImmersiveAstra.station.lighting.StationLighting.STRIP_4.get()))).build();})
            .workableCasingModel(ResourceLocation.parse("gtceu:block/casings/solid/machine_casing_solid_steel"),ResourceLocation.parse("gtceu:block/multiblock/assembly_line")).register();
    }
}
