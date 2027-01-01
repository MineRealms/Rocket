package cn.minerealms.astracivilization.bandfolk;

import com.mojang.logging.LogUtils;
import java.io.File;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import org.slf4j.Logger;

/** One in-flight level.dat per open world. No entity, chunk, registry or WorldData access on the I/O worker. */
@net.neoforged.fml.common.EventBusSubscriber(modid="bandfolk")
public final class WorldCheckpoint {
    // Count completed opportunities, not wall ticks. If one tick has no spare
    // budget the next tick still prepares the skipped dimension. Keep no
    // references to levels between ticks or across server lifetimes.
    private static final ThreadLocal<Window> WINDOW=ThreadLocal.withInitial(Window::new);
    private static final class Window {
        long cycle=Long.MIN_VALUE;
        int next, count=Integer.MAX_VALUE, cooldown;
        long estimate=2_000_000L;
        long attemptedRevision=Long.MIN_VALUE;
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
            estimate=Math.min(20_000_000L,Math.max(nanos,estimate*3/4));
        }
        int take(long id) {
            if (cycle!=id) {cycle=id;next=0;count=Integer.MAX_VALUE;cooldown=0;}
            return next++;
        }
    }
    private static final Logger LOG=LogUtils.getLogger();
    private static final ThreadLocal<Sample> ACTIVE=new ThreadLocal<>();
    private static final class Sample {
        final long start=System.nanoTime();
        long worlds, metadata;
        boolean submitted;
    }
    private volatile CompletableFuture<Void> write;

    // Only the installed mod list and the static registry mapping are reusable.
    // NeoForge signals even a possible id change. Never cache player or world state.
    private static final ThreadLocal<RegistryFrame> FRAME=new ThreadLocal<>();
    private static final java.util.concurrent.atomic.AtomicLong MAPPINGS=new java.util.concurrent.atomic.AtomicLong();
    private record RegistryFrame(net.minecraft.server.MinecraftServer server,long revision,CompoundTag extra) {}

    // 1.21 counts down to the next automatic save and stretches the interval with the tick rate.
    private static int remaining=6000;
    private static long pass;

    public static void schedule(int ticksUntilAutosave) {
        if (ticksUntilAutosave>remaining) pass++;
        remaining=ticksUntilAutosave;
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void remapped(net.neoforged.neoforge.registries.IdMappingEvent event) {
        MAPPINGS.incrementAndGet();
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void started(net.neoforged.neoforge.event.server.ServerStartedEvent event) {
        // Do not serialize the registry while players and chunks are joining.
        // A save before the first idle window simply uses the loader as usual.
        FRAME.remove();
        WINDOW.remove();
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        var server=event.getServer();
        CheckpointFiles.collect(false);
        int left=remaining-1;
        if (Boolean.getBoolean("bandfolk.syncLevelSave")) return;
        // Avoid stacking registry work on a dimension pre-save, an active
        // load burst, or an already slow tick. No world handles leave the server.
        if (server.getTickCount()>=120 && (server.getTickCount()&31)==0 && event.hasTime()
                && !server.overworld().noSave && WINDOW.get().attemptedRevision!=MAPPINGS.get()
                && cn.minerealms.astracivilization.storage.NpcLifeMap.spareFrame(server.getTickCount())) {
            WINDOW.get().attemptedRevision=MAPPINGS.get();
            prepare(server);
            return;
        }
        // Drain dirty dimension data one loaded dimension at a time in the last
        // few seconds. Vanilla still checks every dirty flag at the real save.
        // Never touch chunks, entities, disabled worlds or save-off servers here.
        if (left>16 && left<=300 && !server.overworld().noSave && event.hasTime()) {
            var window=WINDOW.get();
            if (window.pause(pass)) return;
            // Reserve recent worst-case preparation time for incoming chunks.
            // Do not consume the dimension cursor on a skipped opportunity.
            if (!cn.minerealms.astracivilization.storage.NpcLifeMap.preparationFits(
                    server.getTickCount(),window.estimate,left)) return;
            int index=window.take(pass);
            if (index>=window.count) return;
            int seen=0;
            for (var level:server.getAllLevels()) if (seen++==index) {
                if (!level.noSave) {
                    long start=System.nanoTime();
                    CheckpointFiles.begin();
                    try { level.getDataStorage().save(); }
                    finally { CheckpointFiles.end(); }
                    long elapsed=System.nanoTime()-start;
                    window.spent(elapsed);
                    long us=elapsed/1000;
                    if (us>1000) LOG.debug("Bandfolk dimension={} dirtyUs={}",level.dimension().location(),us);
                }
                break;
            }
            // Stop rescanning the whole level list when there is no work.
            if (seen<=index) window.count=seen;
        }
        if (left==3 && !current(FRAME.get(),server)) prepare(server);
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void stopping(net.neoforged.neoforge.event.server.ServerStoppingEvent event) {
        CheckpointFiles.collect(true);
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void stopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event) {
        CheckpointFiles.collect(true);
        ACTIVE.remove();
        WINDOW.remove();
        FRAME.remove();
    }

    private static boolean current(RegistryFrame frame,net.minecraft.server.MinecraftServer server) {
        return frame!=null && frame.server==server && frame.revision==MAPPINGS.get();
    }

    private static void prepare(net.minecraft.server.MinecraftServer server) {
        long start=System.nanoTime();
        long revision=MAPPINGS.get();
        FRAME.remove();
        try {
            var extra=new CompoundTag();
            net.neoforged.neoforge.common.CommonHooks.writeAdditionalLevelSaveData(server.getWorldData(),extra);
            if (extra.size()==1 && extra.getCompound("fml").size()==2
                    && extra.getCompound("fml").contains("Registries",10)
                    && extra.getCompound("fml").contains("LoadingModList",9))
                FRAME.set(new RegistryFrame(server,revision,extra));
            LOG.debug("Bandfolk registryUs={}",(System.nanoTime()-start)/1000);
        } catch (RuntimeException ex) {
            LOG.warn("Registry snapshot unavailable, retaining regular metadata generation",ex);
        }
    }

    public boolean prepared(File directory,net.minecraft.world.level.storage.WorldData world,CompoundTag root) {
        var saved=FRAME.get();
        if (saved==null || ACTIVE.get()==null || saved.revision!=MAPPINGS.get()
                || saved.server.getWorldData()!=world || root.size()!=1 || !root.contains("Data",10)) return false;
        var combined=new CompoundTag();
        combined.put("Data",root.get("Data"));
        combined.put("fml",saved.extra.get("fml"));
        return enqueue(directory,combined);
    }

    public static void enter(boolean periodic) {
        // A slow, unrelated pre-save must not freeze every player. A write
        // to the same file still joins its predecessor in CheckpointFiles.submit;
        // metadata waits for the whole batch via barrier(). Explicit saves drain.
        CheckpointFiles.collect(!periodic || Boolean.getBoolean("bandfolk.syncLevelSave"));
        if (periodic && !Boolean.getBoolean("bandfolk.syncLevelSave")) ACTIVE.set(new Sample());
        else ACTIVE.remove();
    }

    static boolean periodic() { return ACTIVE.get()!=null; }

    public static void worlds() {
        Sample s=ACTIVE.get();
        if (s!=null) {
            s.worlds=System.nanoTime();
            CheckpointFiles.begin();
        } else CheckpointFiles.collect(true);
    }

    public static void metadata() {
        Sample s=ACTIVE.get();
        if (s!=null) {
            CheckpointFiles.end();
            s.metadata=System.nanoTime();
        }
    }

    public static void leave() {
        Sample s=ACTIVE.get();
        if (s!=null && s.metadata==0) CheckpointFiles.end();
        ACTIVE.remove();
        if (s!=null && s.metadata!=0) {
            LOG.debug("Bandfolk autosave playersUs={} worldsUs={} metadataUs={} queued={}",
                    (s.worlds-s.start)/1000,(s.metadata-s.worlds)/1000,(System.nanoTime()-s.metadata)/1000,s.submitted);
        }
    }

    public synchronized void await() {
        var pending=write;
        if (pending!=null) {
            pending.join();
            write=null;
        }
    }

    public synchronized boolean enqueue(File directory, CompoundTag root) {
        Sample s=ACTIVE.get();
        if (s==null || s.submitted || s.metadata==0 || write!=null || Boolean.getBoolean("bandfolk.syncLevelSave")) return false;
        if (!root.contains("Data",10) || !root.contains("fml",10)) return false;
        // The mod/id snapshot is read-only and independent of live game state.
        // Data (including player's inventory) and third-party payloads may alias live state.
        CompoundTag snapshot=new CompoundTag();
        for (String key:root.getAllKeys()) {
            var value=root.get(key);
            snapshot.put(key,key.equals("fml")?value:value.copy());
        }
        try {
            write=CheckpointFiles.barrier().thenRunAsync(()->store(directory,snapshot),Util.ioPool());
            s.submitted=true;
            return true;
        } catch (java.util.concurrent.RejectedExecutionException e) {
            return false;
        }
    }

    private static void store(File directory,CompoundTag snapshot) {
        long start=System.nanoTime();
        File primary=new File(directory,"level.dat");
        File previous=new File(directory,"level.dat_old");
        try {
            File tmp=File.createTempFile("level",".dat",directory);
            NbtIo.writeCompressed(snapshot,tmp.toPath());
            Util.safeReplaceFile(primary.toPath(),tmp.toPath(),previous.toPath());
            if (tmp.exists() || !primary.isFile()) throw new java.io.IOException("World metadata replacement failed: "+tmp);
            LOG.debug("Bandfolk committed level.dat bytes={} ioUs={}",primary.length(),(System.nanoTime()-start)/1000);
        } catch (Exception e) {
            LOG.error("Cannot commit world metadata in {}. Retaining recovery files.",directory,e);
        }
    }
}
