package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

final class StationUtilities {
    static final int HEAT_LIMIT = 2400;
    private StationUtilities() {}

    static void measure(ServerLevel level, StationData.Station station) {
        int cooling = 0, couplers = 0;
        var anchor = station.anchor();
        for (int side : new int[]{-1, 1}) {
            if (level.getBlockState(anchor.offset(2 + 3 * side, 1, 9)).is(StationEquipment.POWER_COUPLER.get())) couplers++;
            for (int z = 8; z <= 10; z++) {
                for (int span = 6; span <= 8; span++) {
                    BlockPos pos = anchor.offset(2 + span * side, 2, z);
                    if (!level.hasChunkAt(pos) || !level.getBlockState(pos).is(StationEquipment.RADIATOR.get())
                            || !level.isEmptyBlock(pos.above()) || !level.isEmptyBlock(pos.below())) break;
                    cooling++;
                }
            }
        }
        station.radiatorCount = cooling;
        station.busCount = couplers;
    }

    static void cycle(StationData.Station station) {
        station.busDraw = 0;
        station.industrialHeat = Math.max(0, station.industrialHeat - 4 - 3 * station.radiatorCount);
    }

    static int power(StationModule module) {
        return switch (module) {
            case ASSEMBLY, SMELTERY -> 64;
            case MATERIALS -> 96;
            case PRECISION -> 128;
            default -> 0;
        };
    }

    static int heat(StationModule module) {
        return switch (module) {
            case ASSEMBLY -> 3;
            case SMELTERY -> 5;
            case MATERIALS -> 6;
            case PRECISION -> 9;
            default -> 0;
        };
    }

    static int busLimit(StationData.Station station) { return 96 + 160 * station.busCount; }

    static String restriction(StationData.Station station, int eu, int heat) {
        if (!station.phased()) return null;
        if (station.industrialHeat + heat > HEAT_LIMIT) return "cooling";
        if (station.energy < eu || station.busDraw + eu > busLimit(station)) return "grid";
        return null;
    }

    static void draw(StationData.Station station, int eu, int heat) {
        if (!station.phased()) return;
        station.wake();
        station.energy -= eu;
        station.busDraw += eu;
        station.industrialHeat += heat;
    }
}
