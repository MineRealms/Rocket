package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.eventbus.api.IEventBus;
import cn.minerealms.ImmersiveAstra.station.lighting.StationLighting;
import static com.gregtechceu.gtceu.api.pattern.Predicates.*;
import static cn.minerealms.ImmersiveAstra.launch.gt.ServiceHatches.Role.*;

public final class StationMachines {
    public static MultiblockMachineDefinition CORE;
    private StationMachines(){}
    public static void init(IEventBus bus){
        bus.addGenericListener(MachineDefinition.class,StationMachines::register);
        StationModules.init(bus);
        StationHatchRelay.init();
        StationWallPower.init();
    }
    private static void register(GTCEuAPI.RegisterEvent<ResourceLocation,MachineDefinition> event){
        CORE=LaunchComplexRegistration.REGISTRATE.multiblock("s0_orbital_command_core",StationMachine::new)
            .langValue("S-0 Orbital Mission Core").rotationState(RotationState.NON_Y_AXIS).allowFlip(false).allowExtendedFacing(false).tier(GTValues.HV)
            .pattern(def -> pattern(def, StationLayout.PHASED))
            .workableCasingModel(ResourceLocation.parse("gtceu:block/casings/solid/machine_casing_solid_steel"),ResourceLocation.parse("gtceu:block/multiblock/assembly_line")).register();
    }

    static boolean serviceCell(char symbol, int y, int depth) {
        return "IOFE".indexOf(symbol) >= 0 || symbol == 'C' && depth == 0 && y >= 1 && y <= 2;
    }

    static BlockPattern pattern(MultiblockMachineDefinition def, StationLayout layout) {
        var pattern = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
        int min = StationTemplate.coreMin(layout);
        int max = StationTemplate.coreMax(layout);
        for (int depth = 0; depth < layout.serviceLength; depth++) {
            String[] rows = new String[max - min + 1];
            for (int y = min; y <= max; y++) {
                var row = new StringBuilder(rows.length);
                for (int x = min; x <= max; x++) {
                    char symbol = StationTemplate.symbol(x, y, depth, layout);
                    if (serviceCell(symbol, y, depth)) symbol = 'T';
                    if (layout==StationLayout.PHASED && (x==-1 || x==5) && y>=1 && y<=3 && Math.abs(depth-15)<=1) symbol=symbol=='W'?'Q':'q';
                    row.append(symbol);
                }
                rows[y - min] = row.toString();
            }
            pattern.aisle(rows);
        }
        return pattern.where('S', controller(blocks(def.getBlock())))
                .where('Q', blocks(StationBlocks.WINDOW.get(), StationBlocks.BULKHEAD.get()))
                .where('q', blocks(StationSkin.panels()).or(blocks(StationSkin.ribs())).or(blocks(StationBlocks.BULKHEAD.get())))
                .where('D', blocks(StationSkin.decks())).where('W', blocks(StationBlocks.WINDOW.get()))
                .where('C', blocks(StationSkin.panels())).where('H', blocks(StationBlocks.BULKHEAD.get()))
                .where('R', blocks(StationSkin.ribs()))
                .where('P', any())
                .where('T', cn.minerealms.ImmersiveAstra.launch.gt.ServiceHatches.ports(StationBlocks.CASING.get(),
                        GTValues.HV, INPUT, OUTPUT, FLUID_IN, POWER_IN))
                .where('A', any()).where(' ', layout.cylindrical() ? any() : air().or(blocks(
                        StationLighting.PANEL.get(), StationLighting.INDUSTRIAL.get(), StationLighting.STRIP_2.get(),
                        StationLighting.STRIP_3.get(), StationLighting.STRIP_4.get()))).build();
    }
}
