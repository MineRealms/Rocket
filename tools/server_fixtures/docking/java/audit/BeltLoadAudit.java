package audit;

import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import io.netty.buffer.Unpooled;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.HashMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;

/**
 * Real sparse-world chunk generation and vanilla packet encoding. No client connections,
 * view-distance sweep, socket traffic or rendering. Intended for a disposable world only.
 */
public final class BeltLoadAudit {
    private static final int STEPS = 8;
    private static final long[] times = new long[16 * STEPS];
    private static int scenario, step, samples, startLoaded, highLoaded, nextTick;
    private static long bytes, startGc, startPauses, startHeap, peakHeap, sum;
    private static long heap() {
        return ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed();
    }
    private static long gc(boolean time) {
        long n = 0;
        for (var bean : ManagementFactory.getGarbageCollectorMXBeans())
            n += Math.max(0, time ? bean.getCollectionTime() : bean.getCollectionCount());
        return n;
    }
    public static void tick(MinecraftServer server) {
        if (scenario >= 6 || server.getTickCount() < Math.max(60, nextTick)) return;
        try {
            var level = server.getLevel(Expeditions.BELT);
            var source = level.getChunkSource();
            int users = 1 << (scenario / 2 * 2);
            boolean split = scenario % 2 != 0;
            if (step == 0) {
                startLoaded = highLoaded = source.getLoadedChunksCount();
                startGc = gc(false);
                startPauses = gc(true);
                startHeap = peakHeap = heap();
                bytes = sum = samples = 0;
            }
            var sizes = new HashMap<Long, Integer>();
            for (int i = 0; i < users; i++) {
                // Disjoint starting windows keep earlier scenarios from warming later ones.
                int x = 1400 + scenario * 320 + step;
                int z = -1600 + (split ? i * 72 : 0);
                long key = ChunkPos.asLong(x,z);
                if (!sizes.containsKey(key)) {
                    long begin = System.nanoTime();
                    var chunk = level.getChunk(x,z);
                    long cost = System.nanoTime() - begin;
                    sum += cost;
                    times[samples++] = cost;
                    var buffer = new FriendlyByteBuf(Unpooled.buffer());
                    try {
                        new ClientboundLevelChunkWithLightPacket(chunk, source.getLightEngine(), null, null).write(buffer);
                        sizes.put(key, buffer.readableBytes());
                    } finally { buffer.release(); }
                }
                bytes += sizes.get(key);
                peakHeap = Math.max(peakHeap, heap());
                highLoaded = Math.max(highLoaded, source.getLoadedChunksCount());
            }
            nextTick = server.getTickCount() + 10;
            if (++step < STEPS) return;
            Arrays.sort(times, 0, samples);
            if (samples != STEPS * (split ? users : 1) || bytes <= 0) throw new AssertionError("incomplete trace");
            System.out.println("BELT_LOAD users=" + users + " split=" + split + " chunks=" + samples
                    + " p95_us=" + times[(samples*95+99)/100-1]/1000 + " mean_us=" + sum/samples/1000
                    + " packet_bytes=" + bytes + " loaded_start=" + startLoaded + " loaded_high=" + highLoaded
                    + " heap_start=" + startHeap + " heap_high=" + peakHeap
                    + " gc=" + (gc(false)-startGc) + " gc_ms=" + (gc(true)-startPauses));
            step = 0;
            nextTick += 40;
            if (++scenario < 6) return;
            System.out.println("BELT_LOAD PASS");
        } catch (Throwable failure) {
            System.err.println("BELT_LOAD FAIL " + failure);
            failure.printStackTrace();
            scenario = 6;
        }
        server.halt(false);
    }
}
