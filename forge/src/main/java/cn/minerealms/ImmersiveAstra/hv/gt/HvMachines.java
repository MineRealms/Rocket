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
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.IEventBus;
import static com.gregtechceu.gtceu.api.pattern.Predicates.*;
import static cn.minerealms.ImmersiveAstra.launch.gt.ServiceHatches.Role.*;

public final class HvMachines {
    public static MultiblockMachineDefinition LP0,LP1,LP2,LP3,TEST_STAND,TELEMETRY,PHOTOVOLTAIC;
    private HvMachines(){}
    public static void init(IEventBus bus) {
        bus.addGenericListener(MachineDefinition.class, HvMachines::register);
        MissionControlUI.register();
    }
    private static void register(GTCEuAPI.RegisterEvent<ResourceLocation,MachineDefinition> event){
        LP0=define("proto_launch_pad","LP-0 Prototype Launch Pad",HvGroundMachine.Kind.LP0,HvLayout.pad(HvVehicle.P01));
        LP1=define("light_launch_pad","LP-1 Light Launch Pad",HvGroundMachine.Kind.LP1,HvLayout.pad(HvVehicle.L10));
        LP2=define("medium_launch_pad","LP-2 Crew Launch Pad",HvGroundMachine.Kind.LP2,HvLayout.pad(HvVehicle.C20));
        LP3=define("heavy_launch_pad","LP-3 Heavy Freight Launch Pad",HvGroundMachine.Kind.LP3,HvLayout.pad(HvVehicle.H40));
        TEST_STAND=define("hv_test_stand","HV Propulsion Test Stand",HvGroundMachine.Kind.TEST,HvLayout.testStand());
        TELEMETRY=define("hv_telemetry_station","HV Telemetry Station",HvGroundMachine.Kind.TELEMETRY,HvLayout.telemetry());
        PHOTOVOLTAIC=define("hv_photovoltaic_station","HV Photovoltaic Station",HvGroundMachine.Kind.SOLAR,HvLayout.photovoltaic());
    }
    private static MultiblockMachineDefinition define(String id,String name,HvGroundMachine.Kind kind,HvLayout layout){
        return LaunchComplexRegistration.REGISTRATE.multiblock(id,holder->new HvGroundMachine(holder,kind))
            .langValue(name).rotationState(RotationState.NON_Y_AXIS).allowFlip(false).allowExtendedFacing(false).tier(HvGroundMachine.portTier(kind))
            .pattern(definition -> pattern(definition, layout))
            .workableCasingModel(ResourceLocation.fromNamespaceAndPath("gtceu", kind == HvGroundMachine.Kind.LP3
                    ? "block/casings/solid/machine_casing_robust_tungstensteel" : "block/casings/solid/machine_casing_solid_steel"),
                ResourceLocation.fromNamespaceAndPath("gtceu","block/multiblock/assembly_line")).register();
    }

    static com.gregtechceu.gtceu.api.pattern.BlockPattern pattern(MultiblockMachineDefinition definition, HvLayout layout) {
        var pattern = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
        for (int z = layout.startZ(); z < layout.depth(); z++) {
            var aisle = layout.aisle(z);
            for (int y = 0; y < aisle.length; y++) aisle[y] = aisle[y].replaceAll("[IOFE]", "H");
            if (z < 0) for (int y = 0; y < aisle.length; y++) aisle[y] = aisle[y].replace(' ', '.');
            pattern.aisle(aisle);
        }
        int tier = definition.getTier();
        var steel = tier == GTValues.IV ? GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get() : GTBlocks.CASING_STEEL_SOLID.get();
        var hatches = cn.minerealms.ImmersiveAstra.launch.gt.ServiceHatches.ports(steel, tier,
                layout.solar() ? POWER_OUT : POWER_IN, INPUT, OUTPUT);
        if (layout.fluids()) hatches = cn.minerealms.ImmersiveAstra.launch.gt.ServiceHatches.ports(steel, tier,
                POWER_IN, INPUT, OUTPUT, FLUID_IN, FLUID_IN);
        return pattern.where('S', controller(blocks(definition.getBlock())))
                .where('C', blocks(steel)).where('H', hatches)
                .where('P', blocks(cn.minerealms.ImmersiveAstra.hv.HvBlocks.PHOTOVOLTAIC_PANEL.get()))
                .where('.', any()).where(' ', air()).build();
    }
}
