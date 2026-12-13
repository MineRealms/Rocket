package cn.minerealms.ImmersiveAstra.workflow;

import cn.minerealms.ImmersiveAstra.freight.LoopFacility;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenter;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

public final class LoopLogistics {
    private static final String[][] SHAPE = {{"CCCCC","CCSCC","CLCLC","CCCCC"},
        {"CCCCC","CRARC","CAAAC","CCCCC"}, {"CCCCC","CRARC","CAAAC","CCCCC"},
        {"CCCCC","CEEEC","CLCLC","CCCCC"}};
    private static final BlockPos FIRST = new BlockPos(111,81,111);

    public static void build(ServerLevel level) throws Exception {
        for (var kind : WorkflowFacilities.Kind.values()) {
            var control = FIRST.east(kind.ordinal()*7);
            for (int z=0; z<SHAPE.length; z++) {
                for (int y=0; y<SHAPE[z].length; y++) {
                    for (int x=0; x<SHAPE[z][y].length(); x++) {
                        char symbol = SHAPE[z][y].charAt(x);
                        boolean hatch = symbol == 'E' && x == 2;
                        var block = switch (symbol) {
                            case 'S' -> LoopFacility.block("immersiveastra:workflow_" + kind.id);
                            case 'A' -> Blocks.AIR;
                            case 'R' -> TelemetryCenter.RACK.get();
                            case 'L' -> TelemetryCenter.LIGHT.get();
                            default -> hatch ? GTMachines.ENERGY_INPUT_HATCH[kind.tier].getBlock() : TelemetryCenter.SHELL.get();
                        };
                        var pos = control.offset(x-2,y-1,z);
                        level.setBlockAndUpdate(pos,block.defaultBlockState());
                        var machine = MetaMachine.getMachine(level,pos);
                        if (machine != null) LoopFacility.facing(machine,hatch ? Direction.SOUTH : Direction.NORTH);
                    }
                }
            }
            LoopFacility.energy(level,control.south(4),Direction.NORTH,kind.tier,1);
        }
    }

    public static boolean ready(ServerLevel level, TelemetryAssets.Registered center) {
        for (var kind : WorkflowFacilities.Kind.values()) {
            var extension = (WorkflowExtension) MetaMachine.getMachine(level,FIRST.east(kind.ordinal()*7));
            LoopFacility.form(extension);
            if (extension.getOwnerUUID() == null || !extension.getOwnerUUID().equals(center.owner())) {
                extension.setOwnerUUID(center.owner());
            }
            if (!extension.bind(level,center,center.owner())) return false;
        }
        var online = WorkflowExtension.online(level,center.id());
        return online.contains(WorkflowFacilities.Kind.LOGISTICS) && online.contains(WorkflowFacilities.Kind.FLIGHT);
    }
}
