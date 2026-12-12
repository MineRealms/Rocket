package cn.minerealms.ImmersiveAstra.station.lighting;

import cn.minerealms.ImmersiveAstra.elevator.HeavyElevatorConstruction;
import cn.minerealms.ImmersiveAstra.station.StationBlocks;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationMachine;
import cn.minerealms.ImmersiveAstra.station.StationService;
import cn.minerealms.ImmersiveAstra.station.StationTemplate;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

final class StationLightPower {
    private StationLightPower() {}

    static StationData.Station station(ServerLevel level, BlockPos pos) {
        if (!level.dimension().equals(StationService.host(level.getServer()))) return null;
        return StationData.get(level.getServer()).at(pos.getX(), pos.getZ());
    }

    static boolean draw(ServerLevel level, FixtureEntity entity, int eu) {
        if (!net.minecraftforge.fml.ModList.get().isLoaded("gtceu")) return false;
        BlockPos pos = entity.getBlockPos();
        var s = station(level, pos);
        if (s == null || s.status != StationData.Status.READY || s.energy < eu) return false;

        var state = entity.getBlockState();
        FixtureBlock block = (FixtureBlock) state.getBlock();
        if (block.shape == FixtureBlock.Shape.DECK) {
            if (!s.isHeavyElevator() || !HeavyElevatorConstruction.lampPosition(s, pos)) return false;
        } else {
            if (!s.isElevator() && (!level.hasChunkAt(s.core())
                    || !(MetaMachine.getMachine(level, s.core()) instanceof StationMachine core) || !core.isFormed())) {
                return false;
            }
            Direction mount = state.getValue(FixtureBlock.FACING).getOpposite();
            for (int index = 0; index < block.length; index++) {
                BlockPos backing = pos.relative(FixtureBlock.axis(state), index).relative(mount);
                if (!connects(level, s, backing)) return false;
            }
        }
        s.energy -= eu;
        StationData.get(level.getServer()).setDirty();
        return true;
    }

    private static boolean connects(ServerLevel level, StationData.Station station, BlockPos backing) {
        if (!panel(level, backing)) return false;
        if (station.isHeavyElevator()) return HeavyElevatorConstruction.isHull(station, backing);
        if (station.isElevator()) return station.contains(backing.getX(), backing.getZ())
                && backing.distManhattan(station.anchor()) <= 96;
        if (StationTemplate.isHullPanel(backing.subtract(station.anchor()))) return true;

        // Check short, physically connected extensions to the pressure hull without forcing chunks.
        if (backing.distManhattan(station.anchor()) > 40) return false;
        Set<BlockPos> seen = new HashSet<>();
        var frontier = new ArrayDeque<BlockPos>();
        seen.add(backing);
        frontier.add(backing);
        while (!frontier.isEmpty() && seen.size() <= 96) {
            BlockPos panel = frontier.removeFirst();
            if (StationTemplate.isHullPanel(panel.subtract(station.anchor()))) return true;
            for (Direction side : Direction.values()) {
                BlockPos next = panel.relative(side);
                if (next.distManhattan(backing) <= 8 && !seen.contains(next) && panel(level, next)) {
                    seen.add(next);
                    frontier.addLast(next);
                }
            }
        }
        return false;
    }

    private static boolean panel(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return false;
        var state = level.getBlockState(pos);
        return state.is(StationBlocks.FLOOR.get()) || state.is(StationBlocks.CASING.get())
                || state.is(StationBlocks.WINDOW.get()) || state.is(StationLighting.DECK.get())
                || state.is(com.gregtechceu.gtceu.common.data.GTBlocks.CASING_STAINLESS_CLEAN.get());
    }
}
