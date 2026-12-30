package cn.minerealms.ImmersiveAstra.environment;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;

/** Only the owner can export a full batch. Keep a ten-second operating reserve in the district. */
public final class HabitatExports {
    private HabitatExports() {}

    public static boolean supports(ServerPlayer player, BlockPos pos, HabitatController.Kind kind) {
        return find(player.serverLevel(), player, pos, kind) != null;
    }

    private static HabitatController find(ServerLevel level, ServerPlayer player, BlockPos pos, HabitatController.Kind kind) {
        var index = Habitats.INDEX.get(level);
        if (index == null) return null;
        var list = index.get(ChunkPos.asLong(pos));
        if (list == null) return null;
        for (var tile : list) {
            if (!tile.isRemoved() && tile.kind() == kind && player.getUUID().equals(tile.owner())
                    && tile.covers(pos) && tile.snapshot().active() && tile.snapshot().growing()) return tile;
        }
        return null;
    }

    public static boolean supply(ServerPlayer player, int air, int water, int power) {
        var tile = find(player.serverLevel(), player, player.blockPosition(), HabitatController.Kind.DISTRICT);
        if (tile == null || !tile.canConfigure(player)) return false;
        var kind = tile.kind();
        if (tile.storedOxygen() < air + 10 * kind.air || tile.storedWater() < water + 10 * kind.water
                || tile.storedPower() < power + 10 * kind.power) return false;
        tile.oxygen.drain(air, FluidAction.EXECUTE);
        tile.water.drain(water, FluidAction.EXECUTE);
        tile.battery.extractEnergy(power, false);
        tile.setChanged();
        return true;
    }
}
