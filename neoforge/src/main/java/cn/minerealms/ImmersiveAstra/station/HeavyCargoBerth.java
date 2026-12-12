package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import com.gregtechceu.gtceu.data.block.GTBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Fixed S-0 heavy cargo interface. The hull side collar meets the west face of the ring. */
public final class HeavyCargoBerth {
    private HeavyCargoBerth() {}

    public static BlockPos collar(StationService station) {
        return BlockPos.containing(station.berth().add(-27, 1, 0));
    }

    public static Vec3 shipPosition(StationService station) {
        var collar = collar(station);
        var shipCollar = new Vec3(4.75, 66, 0) // heavy/manifest.json, h40.freight_collar
                .subtract(0, HvVehicle.H40.payloadOrigin, 0);
        return Vec3.atCenterOf(collar).add(-.5, 0, 0).subtract(shipCollar);
    }

    public static boolean ready(ServerLevel level, StationService station) {
        if (!station.stacked() || !station.ready() || !station.orbiting("earth")) return false;
        var collar = collar(station);
        for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
            var cell = collar.offset(0, y, z);
            if (!level.hasChunkAt(cell)) return false;
            var state = level.getBlockState(cell);
            if (y == 0 && z == 0) {
                if (!state.isAir()) return false;
            } else if (!state.is(GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get())) return false;
        }
        return true;
    }
}
