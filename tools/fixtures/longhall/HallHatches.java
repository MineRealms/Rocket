package cn.minerealms.ImmersiveAstra.station;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Standalone GT item and fluid interfaces for the longhall cargo cabin. */
final class HallHatches {
    private static final Direction FACE = Direction.WEST;

    private HallHatches() {}

    static void install(ServerLevel level, StationData.Station station, ServerPlayer player) {
        if (player.serverLevel() != level || !level.hasChunkAt(station.core())
                || !(MetaMachine.getMachine(level, station.core()) instanceof StationMachine core)
                || !core.relayActive() || !player.getUUID().equals(core.relayOwner())) return;
        installPair(level, station, player, core, 41,
                GTMachines.ITEM_IMPORT_BUS[GTValues.LV], GTMachines.ITEM_EXPORT_BUS[GTValues.LV]);
        installPair(level, station, player, core, 45,
                GTMachines.FLUID_IMPORT_HATCH[GTValues.LV], GTMachines.FLUID_EXPORT_HATCH[GTValues.LV]);
    }

    private static void installPair(ServerLevel level, StationData.Station station, ServerPlayer player,
                                    StationMachine core, int x, MachineDefinition input, MachineDefinition output) {
        var localInput = new BlockPos(x, 1, 12);
        var localOutput = new BlockPos(x, 3, 12);
        var cargo = station.annexes.stream().filter(annex ->
                annex.entrance().lower().equals(new BlockPos(39, 2, 15))
                        && annex.interior().contains(localInput) && annex.interior().contains(localOutput)).findFirst().orElse(null);
        if (cargo == null || !cargo.powerConnected(level, station)) return;

        var from = station.anchor().offset(localInput);
        var to = station.anchor().offset(localOutput);
        if (!suitable(level, station, from, input) || !suitable(level, station, to, output)) return;
        place(level, from, input);
        place(level, to, output);
        System.out.println("HORIZON linked X="+x+" "+StationHatchRelay.linkWallPair(level, player, core, from, to));
    }

    private static boolean suitable(ServerLevel level, StationData.Station station, BlockPos pos,
                                    MachineDefinition definition) {
        return level.hasChunkAt(pos) && StationTemplate.isLightingMount(level, station, pos.north())
                && (level.isEmptyBlock(pos) || level.getBlockState(pos).is(definition.getBlock()));
    }

    private static void place(ServerLevel level, BlockPos pos, MachineDefinition definition) {
        if (!level.isEmptyBlock(pos) || !level.setBlockAndUpdate(pos, definition.getBlock().defaultBlockState())) return;
        var machine = MetaMachine.getMachine(level, pos);
        if (machine != null) machine.setFrontFacing(FACE);
    }
}
