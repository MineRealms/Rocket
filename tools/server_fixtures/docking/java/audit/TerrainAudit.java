package cn.minerealms.ImmersiveAstra.terrain;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;

/** Dedicated server only. Run on an isolated, fresh Overworld. */
public final class TerrainAudit {
    private static final int COUNT = 128 * 128;
    private static final int ORIGIN = 65536;
    private static final Set<Integer> colors = new HashSet<>();
    private static int cursor, finishedAt;
    private static boolean done;
    private static long nanos;

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void run(MinecraftServer server) {
        if (done || server.getTickCount() < 24) return;
        try {
            var level = server.overworld();
            var source = level.getChunkSource();
            var cache = WorldTerrainAtlasService.data(level);
            if (cursor == 0) {
                check(!cache.isDirty(), "fresh cache expected");
                System.out.println("TERRAIN_AUDIT generator=" + source.getGenerator().getClass().getName());
            }
            if (cursor < COUNT) {
                // Accelerate the regular budget for a complete atlas without a 55 minute wait.
                long start = System.nanoTime();
                for (int n = 0; n < 32; n++, cursor++) {
                    int x = ORIGIN + cursor % 128 * 256;
                    int z = -ORIGIN - cursor / 128 * 256;
                    var sample = cache.sample(level, x, z);
                    check(!sample.measured() && sample.cold() && sample.color() >>> 24 != 0, "expected estimate");
                    colors.add(sample.color());
                    var replay = cache.sample(level, x, z);
                    check(!replay.measured() && !replay.cold() && replay.color() == sample.color(), "estimate replay");
                    check(source.getChunkNow(x >> 4, z >> 4) == null, "sample loaded a remote chunk");
                }
                nanos += System.nanoTime() - start;
                finishedAt = server.getTickCount();
                return;
            }
            if (server.getTickCount() - finishedAt < 40) return;
            check(!cache.isDirty() && cache.write(new CompoundTag()).getList("samples", Tag.TAG_COMPOUND).isEmpty(),
                    "estimates leaked into persistent data");
            var root = server.getWorldPath(LevelResource.ROOT);
            for (String folder : new String[]{"region", "poi", "entities"}) {
                for (int rx = 127; rx <= 192; rx++) for (int rz = -193; rz <= -127; rz++)
                    check(!Files.exists(root.resolve(folder).resolve("r." + rx + "." + rz + ".mca")), "remote file in " + folder);
            }
            for (int i = 0; i < COUNT; i++)
                check(source.getChunkNow((ORIGIN >> 4) + i % 128 * 16, -(ORIGIN >> 4) - i / 128 * 16) == null,
                        "deferred chunk request");
            var old = new CompoundTag();
            old.putInt("format", 2);
            var list = new ListTag();
            var point = new CompoundTag();
            point.putLong("p", ((long) ORIGIN << 32) ^ (-ORIGIN & 0xffffffffL));
            point.putInt("v", 0xaabbccdd);
            list.add(point);
            old.put("samples", list);
            cache.read(old);
            var saved = cache.sample(level, ORIGIN, -ORIGIN);
            check(saved.measured() && saved.color() == 0xaabbccdd, "v2 sample must outrank estimate");
            cache.clear();
            check(cache.sample(level, ORIGIN, -ORIGIN).cold(), "refresh must clear both caches");
            // Only this control explicitly loads a chunk, at spawn outside the audited rectangle.
            var spawn = level.getSharedSpawnPos();
            var control = level.getChunk(spawn.getX() >> 4, spawn.getZ() >> 4);
            var measured = cache.sample(level, control.getPos().getMinBlockX(), control.getPos().getMinBlockZ());
            check(measured.measured() && measured.color() >>> 24 != 0, "loaded chunk was not measured");
            check(cache.write(new CompoundTag()).getList("samples", Tag.TAG_COMPOUND).size() == 1, "only control should persist");
            System.out.println("TERRAIN_AUDIT COMPLETE estimates=" + COUNT + " distinct=" + colors.size()
                    + " remote_mca=0 v2=ok measured=1 sampling_ms=" + nanos / 1_000_000);
        } catch (Throwable error) {
            System.err.println("TERRAIN_AUDIT FAIL " + error);
            error.printStackTrace();
        }
        done = true;
        server.halt(false);
    }
}
