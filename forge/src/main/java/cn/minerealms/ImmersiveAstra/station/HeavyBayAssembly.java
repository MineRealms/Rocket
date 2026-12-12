package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.hv.HvMissionPurpose;
import cn.minerealms.ImmersiveAstra.hv.HvProgramData;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.station.airlock.StationPressure;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.LinkedHashMap;

/** Assembles the station's designated IV bay from physical components on the station. */
final class HeavyBayAssembly {
    private static final StationModule MODULE = StationModule.ASSEMBLY;
    private static final int ASSEMBLY_EU = 120_000;

    private record Cell(BlockPos pos, BlockState state) {}

    private HeavyBayAssembly() {}

    static void order(ServerLevel level, StationData.Station station, Player player) {
        if (!station.canBuild(player.getUUID()) || !HeavyCargoBerth.ready(level, station)
                || station.travel != StationData.Travel.IDLE || station.expansionJob != 0
                || !StationModules.upgraded(level, station, StationModule.EV_WORKSHOP, true)) {
            feedback(player, "unavailable");
            return;
        }
        var data = HvProgramData.get(level.getServer());
        boolean unloaded = data.missions().stream().anyMatch(mission -> station.id.equals(mission.station)
                && mission.vehicle == HvVehicle.H40 && mission.purpose == HvMissionPurpose.FREIGHT
                && mission.cargoReceived && !mission.cargoPickedUp);
        if (!unloaded) {
            feedback(player, "no_receipt");
            return;
        }
        if (station.energy < ASSEMBLY_EU) {
            feedback(player, "energy", ASSEMBLY_EU);
            return;
        }
        if (StationModules.formedAtPort(level, station, MODULE)) {
            feedback(player, "already_built");
            return;
        }
        var layout = station.layout();
        var front = MODULE.facing(layout);
        var parts = new ArrayList<Cell>();
        var bill = new LinkedHashMap<Item, Integer>();
        for (int depth = MODULE.startDepth(layout); depth < MODULE.length(layout); depth++) {
            for (int y = MODULE.min(layout); y <= MODULE.max(layout); y++) {
                for (int x = MODULE.min(layout); x <= MODULE.max(layout); x++) {
                    char symbol = MODULE.symbol(x, y, depth, layout);
                    if (symbol == ' ') continue;
                    var pos = MODULE.cell(station.anchor(), x, y, depth, layout);
                    if (!level.hasChunkAt(pos)) {
                        feedback(player, "obstructed", pos.toShortString());
                        return;
                    }
                    var expected = switch (symbol) {
                        case 'A' -> Blocks.AIR.defaultBlockState();
                        case 'S' -> StationModules.machine(MODULE).getBlock().defaultBlockState();
                        case 'R' -> GTBlocks.CASING_STEEL_SOLID.get().defaultBlockState();
                        case 'F' -> StationBlocks.FLOOR.get().defaultBlockState();
                        case 'C' -> StationBlocks.CASING.get().defaultBlockState();
                        case 'P', 'D' -> StationBulkhead.panel(front.getAxis());
                        case 'W' -> StationBlocks.WINDOW.get().defaultBlockState();
                        case 'E', 'I', 'O' -> StationModules.part(MODULE, symbol).defaultBlockState();
                        default -> throw new IllegalStateException("Unexpected IV assembly cell: " + symbol);
                    };
                    var actual = level.getBlockState(pos);
                    if (actual.equals(expected) || actual.isAir() && expected.isAir()) continue;
                    if (!actual.isAir() || !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty()) {
                        feedback(player, "obstructed", pos.toShortString());
                        return;
                    }
                    parts.add(new Cell(pos, expected));
                    bill.merge(expected.getBlock().asItem(), 1, Integer::sum);
                }
            }
        }
        if (parts.isEmpty()) {
            feedback(player, "already_built");
            return;
        }
        if (!StationExpansion.canPay(player, bill)) return;
        // The server thread owns the complete operation. Roll back only cells that started empty.
        var placed = new ArrayList<BlockPos>();
        for (var cell : parts) {
            if (!level.setBlock(cell.pos(), cell.state(), Block.UPDATE_CLIENTS)) break;
            placed.add(cell.pos());
        }
        if (placed.size() != parts.size() || !StationExpansion.pay(player, bill)) {
            for (int index = placed.size() - 1; index >= 0; index--) {
                level.setBlock(placed.get(index), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            return;
        }
        for (var pos : placed) {
            var machine = MetaMachine.getMachine(level, pos);
            if (machine != null) machine.setFrontFacing(front);
        }
        station.energy -= ASSEMBLY_EU;
        station.revision++;
        StationPressure.invalidate(level, station);
        StationData.get(level.getServer()).setDirty();
        feedback(player, "complete");
    }

    private static void feedback(Player player, String message, Object... arguments) {
        player.displayClientMessage(Component.translatable("immersiveastra.h40.assembly." + message, arguments), false);
    }
}
