package cn.minerealms.ImmersiveAstra.freight;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.UUID;

/** Live identity of a freight machine. A rebuilt processor never inherits an old socket. */
public record FreightSocket(UUID owner, UUID id) {
    public static FreightSocket at(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return null;
        if (level.getBlockEntity(pos) instanceof FreightPortBlockEntity tile) {
            if (tile.isRemoved() || tile.owner() == null) return null;
            if (tile.role() == FreightBlocks.Role.PROCESSOR || tile.role() == FreightBlocks.Role.RELAY)
                return new FreightSocket(tile.owner(), tile.socketId());
            if (tile.role() == FreightBlocks.Role.CONSOLE) return null;
        }
        var port = FreightData.get(level.getServer()).port(new FreightAddress(level, pos));
        return FreightData.online(level.getServer(), port) ? new FreightSocket(port.owner, port.id) : null;
    }
}
