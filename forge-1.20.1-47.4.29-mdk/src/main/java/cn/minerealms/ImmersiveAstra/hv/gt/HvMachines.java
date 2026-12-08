package cn.minerealms.ImmersiveAstra.hv.gt;

import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.IEventBus;
import static com.gregtechceu.gtceu.api.pattern.Predicates.*;

public final class HvMachines {
    public static MultiblockMachineDefinition LP0,LP1,LP2,TEST_STAND,TELEMETRY,PHOTOVOLTAIC;
    private HvMachines(){}
    public static void init(IEventBus bus){bus.addGenericListener(MachineDefinition.class,HvMachines::register);}
    private static void register(GTCEuAPI.RegisterEvent<ResourceLocation,MachineDefinition> event){
        LP0=define("proto_launch_pad","LP-0 Prototype Launch Pad",HvGroundMachine.Kind.LP0,HvLayout.pad(HvVehicle.P01));
        LP1=define("light_launch_pad","LP-1 Light Launch Pad",HvGroundMachine.Kind.LP1,HvLayout.pad(HvVehicle.L10));
        LP2=define("medium_launch_pad","LP-2 Crew Launch Pad",HvGroundMachine.Kind.LP2,HvLayout.pad(HvVehicle.C20));
        TEST_STAND=define("hv_test_stand","HV Propulsion Test Stand",HvGroundMachine.Kind.TEST,HvLayout.testStand());
        TELEMETRY=define("hv_telemetry_station","HV Telemetry Station",HvGroundMachine.Kind.TELEMETRY,HvLayout.telemetry());
        PHOTOVOLTAIC=define("hv_photovoltaic_station","HV Photovoltaic Station",HvGroundMachine.Kind.SOLAR,HvLayout.photovoltaic());
    }
    private static MultiblockMachineDefinition define(String id,String name,HvGroundMachine.Kind kind,HvLayout layout){
        return LaunchComplexRegistration.REGISTRATE.multiblock(id,holder->new HvGroundMachine(holder,kind))
            .langValue(name).rotationState(RotationState.NON_Y_AXIS).allowFlip(false).allowExtendedFacing(false).tier(GTValues.HV)
            .pattern(definition->{var pattern=FactoryBlockPattern.start(RelativeDirection.RIGHT,RelativeDirection.UP,RelativeDirection.BACK);
                for(int z=0;z<layout.depth();z++)pattern.aisle(layout.aisle(z));
                return pattern.where('S',controller(blocks(definition.getBlock())))
                    .where('C',blocks(GTBlocks.CASING_STEEL_SOLID.get()))
                    .where('P',blocks(cn.minerealms.ImmersiveAstra.hv.HvBlocks.PHOTOVOLTAIC_PANEL.get()))
                    .where('I',blocks(GTMachines.ITEM_IMPORT_BUS[GTValues.HV].getBlock()))
                    .where('O',blocks(GTMachines.ITEM_EXPORT_BUS[GTValues.HV].getBlock()))
                    .where('F',blocks(GTMachines.FLUID_IMPORT_HATCH[GTValues.HV].getBlock()))
                    .where('E',blocks((kind==HvGroundMachine.Kind.SOLAR?GTMachines.ENERGY_OUTPUT_HATCH:GTMachines.ENERGY_INPUT_HATCH)[GTValues.HV].getBlock()))
                    .where(' ',air()).build();})
            .workableCasingModel(ResourceLocation.fromNamespaceAndPath("gtceu","block/casings/solid/machine_casing_solid_steel"),
                ResourceLocation.fromNamespaceAndPath("gtceu","block/multiblock/assembly_line")).register();
    }
}
