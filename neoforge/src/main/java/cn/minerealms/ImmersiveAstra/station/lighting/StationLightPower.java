package cn.minerealms.ImmersiveAstra.station.lighting;

import cn.minerealms.ImmersiveAstra.station.StationSystems;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

final class StationLightPower {
    static boolean draw(ServerLevel level, FixtureEntity light, int eu) {
        var face = light.getBlockState().getValue(FixtureBlock.FACING);
        return StationSystems.supplyLight(level, light.getBlockPos().relative(face.getOpposite()), eu)
                || cn.minerealms.ImmersiveAstra.elevator.ElevatorSystems.supplyLight(level, light.getBlockPos(), eu);
    }

    static boolean canAdjust(ServerPlayer player, FixtureEntity light) {
        return StationSystems.mayAdjust(player, light.getBlockPos(), light.owner());
    }
}
