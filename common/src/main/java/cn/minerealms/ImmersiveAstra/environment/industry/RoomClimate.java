package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.environment.HabitatRooms;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/** Shared entry points for industrial sources, service stations and the environment console. */
public final class RoomClimate {
    private RoomClimate() {}

    public static void tick(ServerLevel level) {
        HabitatRooms.tick(level);
    }

    public static void describe(ServerPlayer player, CompoundTag out) {
        out.put("room", HabitatRooms.describe(player));
    }

    public static Component action(ServerPlayer player, String action) {
        return HabitatRooms.action(player, action);
    }

    public static boolean intercept(ServerLevel level, BlockPos pos, String channel, int units) {
        return HabitatRooms.intercept(level, pos, channel, units);
    }

    public static BlockPos outlet(ServerLevel level, BlockPos pos) {
        return HabitatRooms.outlet(level, pos);
    }

    public static int recover(ServerLevel level, BlockPos pos, UUID owner, int units, boolean simulate) {
        return HabitatRooms.recover(level, pos, owner, units, simulate);
    }
}
