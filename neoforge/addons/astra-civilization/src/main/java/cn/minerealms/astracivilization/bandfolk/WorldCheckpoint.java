package cn.minerealms.astracivilization.bandfolk;

import com.mojang.logging.LogUtils;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BooleanSupplier;
import net.minecraft.Util;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;

/** NeoForge already queues SavedData. Defer only compression and replacement of a frozen level.dat. */
public final class WorldCheckpoint {
    // Count completed opportunities, not wall ticks. If one tick has no spare
    // budget the next tick still prepares the skipped dimension. Keep no
    // references to levels between ticks or across server lifetimes.
    private static final ThreadLocal<Window> WINDOW=ThreadLocal.withInitial(Window::new);
    private static final class Window {
        long cycle=Long.MIN_VALUE;
        int next, count=Integer.MAX_VALUE, cooldown;
        // One busy dimension must not turn into several consecutive long
        // ticks. Only skip preparation opportunities. The actual save always
        // rechecks all dirty data, including worlds added after this pass.
        boolean pause(long id) {
            if (cycle!=id || next>=count || cooldown<=0) return false;
            --cooldown;
            return true;
        }
        void spent(long nanos) {
            cooldown=(int)Math.min(6,nanos/2_000_000L);
        }
        int take(long id) {
            if (cycle!=id) {cycle=id;next=0;count=Integer.MAX_VALUE;cooldown=0;}
            return next++;
        }
    }
    private static final ThreadLocal<Path> AUTO=new ThreadLocal<>();
    private CompletableFuture<Void> writing;

    public static void prepare(MinecraftServer server,int remaining,BooleanSupplier spare) {
        if (remaining>0 && remaining<=5) cn.minerealms.astracivilization.storage.NpcLifeMap.reserveSave(server.getTickCount()+remaining);
        if (remaining<16 || remaining>300 || Boolean.getBoolean("bandfolk.syncLevelSave")
                || server.overworld().noSave || !spare.getAsBoolean()) return;
        var window=WINDOW.get();
        long cycle=server.getTickCount()+(long)remaining;
        if (window.pause(cycle)) return;
        int index=window.take(cycle);
        if (index>=window.count) return;
        int seen=0;
        for (var level:server.getAllLevels()) if (seen++==index) {
            if (!level.noSave) {
                long start=System.nanoTime();
                level.getDataStorage().save();
                window.spent(System.nanoTime()-start);
            }
            break;
        }
        if (seen<=index) window.count=seen;
    }

    public static void begin(MinecraftServer server) {
        if (server.isSameThread() && !Boolean.getBoolean("bandfolk.syncLevelSave"))
            AUTO.set(server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize());
    }

    public static void end() { AUTO.remove(); WINDOW.remove(); }

    public synchronized void await() {
        if (writing!=null) {
            writing.join();
            writing=null;
        }
    }

    public synchronized boolean submit(LevelStorageSource.LevelDirectory dir,CompoundTag tag) {
        await();
        var target=AUTO.get();
        if (target==null || !target.equals(dir.path().toAbsolutePath().normalize())
                || !tag.contains("Data",10) || tag.sizeInBytes()>(16L<<20)) return false;
        AUTO.remove();
        // Includes the host inventory and all mod hooks. Do not keep references
        // to living data, the level access, a player or a server on the worker.
        var snapshot=tag.copy();
        var primary=dir.dataFile();
        var previous=dir.oldDataFile();
        try {
            writing=CompletableFuture.runAsync(()->store(target,primary,previous,snapshot),Util.ioPool());
            return true;
        } catch (RejectedExecutionException stopping) {
            return false;
        }
    }

    private static void store(Path dir,Path primary,Path previous,CompoundTag snapshot) {
        long start=System.nanoTime();
        try {
            Path tmp=Files.createTempFile(dir,"level",".dat");
            NbtIo.writeCompressed(snapshot,tmp);
            Util.safeReplaceFile(primary,tmp,previous);
            if (Files.exists(tmp) || !Files.isRegularFile(primary))
                throw new java.io.IOException("Could not replace level.dat from "+tmp);
            LogUtils.getLogger().debug("Bandfolk committed level.dat bytes={} ioUs={}",
                    Files.size(primary),(System.nanoTime()-start)/1000);
        } catch (Exception problem) {
            LogUtils.getLogger().error("Cannot commit world metadata in {}. Retaining recovery files.",dir,problem);
        }
    }
}
