package cn.minerealms.ImmersiveAstra.transition;

import cn.minerealms.ImmersiveAstra.network.FlightNetwork;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.BitSet;
import java.util.Comparator;
import java.util.UUID;

/** A short lived arrival window; ticket propagation performs the asynchronous loading. */
final class ArrivalChunkLease implements AutoCloseable {
    private static final TicketType<UUID> TICKET = TicketType.create("immersiveastra_arrival", Comparator.<UUID>naturalOrder(), 1400);
    final ChunkPos center;
    private final ServerLevel level;
    private final int radius;
    private final UUID id;
    private final BitSet sent = new BitSet();
    private boolean closed;

    ArrivalChunkLease(ServerLevel level, ChunkPos center, int radius, UUID id) {
        this.level = level;
        this.center = center;
        this.radius = radius;
        this.id = id;
        level.getChunkSource().addRegionTicket(TICKET, center, radius, id);
    }

    int chunkCount() { return (radius * 2 + 1) * (radius * 2 + 1); }
    boolean sentAll() { return sent.cardinality() == chunkCount(); }

    int sendAvailable(ServerPlayer player, long revision, int budget) {
        if (closed || budget <= 0) return 0;
        int width = radius * 2 + 1;
        int delivered = 0;
        for (int index = 0; index < chunkCount() && delivered < budget; index++) {
            if (sent.get(index)) continue;
            int x = center.x - radius + index % width;
            int z = center.z - radius + index / width;
            LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
            if (chunk == null || !chunk.isLightCorrect()) continue;
            FlightNetwork.sendArrival(player, new FlightNetwork.ArrivalChunk(id, revision,
                    new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null)));
            sent.set(index);
            delivered++;
        }
        return delivered;
    }

    boolean loaded() {
        if (closed) return false;
        for (int x = center.x - radius; x <= center.x + radius; x++) {
            for (int z = center.z - radius; z <= center.z + radius; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return true;
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        level.getChunkSource().removeRegionTicket(TICKET, center, radius, id);
        sent.clear();
    }
}
