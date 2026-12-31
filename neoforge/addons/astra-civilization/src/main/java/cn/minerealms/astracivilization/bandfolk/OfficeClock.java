package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

import net.minecraft.server.MinecraftServer;

/** Bound non-urgent office admissions without queueing world references, tickets or actions.
 * Single-threaded. Rescue, receipts of open jobs and manual tasks never wait here. */
final class OfficeClock {
    private static final Map<MinecraftServer,OfficeClock> CLOCKS=new WeakHashMap<>();
    private final LinkedHashMap<UUID,Long> due=new LinkedHashMap<>();
    private long at=Long.MIN_VALUE,begin;
    private int admitted;

    static boolean ready(ServerLevel l,UUID id,long now) {
        var clock=CLOCKS.computeIfAbsent(l.getServer(),ignored->new OfficeClock());
        if (Math.floorMod(now+id.hashCode(),40)!=0 && clock.due.isEmpty()) return false;
        return clock.accept(id,now,System.nanoTime());
    }

    boolean accept(UUID id,long now,long nanos) {
        if (at!=now) {
            if (at>now) due.clear();
            at=now;
            admitted=0;
            // A team may disband or pause while awaiting its turn.
            var it=due.values().iterator();
            while (it.hasNext()) {
                long first=it.next();
                if (now-first<=2) break;
                it.remove();
            }
        }
        boolean scheduled=Math.floorMod(now+id.hashCode(),40)==0;
        if (!scheduled && !due.containsKey(id)) return false;
        // Retain FIFO position across a full 40-tick cycle. A team still calling us
        // cannot age out just because a large crowd shares its phase.
        due.put(id,now);
        if (admitted>=4 || admitted>0 && nanos-begin>=2_000_000
                || !due.keySet().iterator().next().equals(id)) return false;
        if (admitted++==0) begin=nanos;
        due.remove(id);
        return true;
    }
}
