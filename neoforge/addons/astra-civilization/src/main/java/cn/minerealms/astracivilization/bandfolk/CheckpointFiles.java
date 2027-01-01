package cn.minerealms.astracivilization.bandfolk;

import com.mojang.logging.LogUtils;
import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.Util;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.world.level.saveddata.SavedData;

/** Live SavedData is visited only by the server. Compression operates on private NBT copies.
 * A second write, explicit save or shutdown must never overtake the pending snapshot. */
public final class CheckpointFiles {
    private static final int MAX_FILES=160;
    private static final long MAX_BYTES=24L<<20;
    private static final ThreadLocal<CheckpointFiles> LOCAL=new ThreadLocal<>();
    // Several versions of one dirty file can be queued. A single ordered
    // writer serializes them, and *all* versions count against both budgets.
    private final List<Map.Entry<Path,Pending>> writes=new ArrayList<>();
    private record Pending(SavedData source,long bytes,CompletableFuture<Void> result) {}
    // Save everything from a single freeze of the main thread, then issue one
    // ordered batch. Submitting each file on its own can start dozens of I/O
    // workers and contend with snapshot creation on a multi-dimension server.
    private record Save(Path target,CompoundTag snapshot,CompletableFuture<Void> receipt) {}
    private final List<Save> ready=new ArrayList<>();
    private long bytes, serialization, copying;
    private CompletableFuture<Void> tail=CompletableFuture.completedFuture(null);
    private boolean accepting;
    private int submitted;
    private long copied;

    // NeoForge writes ordinary saves on its own queue. An older copy there must land before a newer one from here.
    private static boolean direct;

    private CheckpointFiles() {}
    static void begin() {
        if (direct) {
            direct=false;
            try { net.neoforged.neoforge.common.IOUtilities.waitUntilIOWorkerComplete(); }
            catch (CompletionException failure) { LogUtils.getLogger().error("An earlier world data write failed",failure); }
        }
        var q=LOCAL.get();
        if (q==null) { q=new CheckpointFiles(); LOCAL.set(q); }
        q.accepting=true;
        q.serialization=q.copying=0;
        q.submitted=0;
        q.copied=0;
    }

    static int submitted() {
        var q=LOCAL.get();
        return q==null?0:q.submitted;
    }

    static void end() {
        var q=LOCAL.get();
        if (q==null) return;
        q.accepting=false;
        q.dispatch();
        if (q.submitted>0 && WorldCheckpoint.periodic())
            LogUtils.getLogger().debug("Bandfolk checkpoint files={} snapshotBytes={} serializeUs={} copyUs={}",
                    q.submitted,q.copied,q.serialization/1000,q.copying/1000);
    }

    private static void writeBatch(List<Save> batch) {
        for (var file:batch) {
            try {
                commit(file.target,file.snapshot);
                file.receipt.complete(null);
            } catch (Throwable ex) {
                file.receipt.completeExceptionally(ex);
            }
        }
    }

    private void dispatch() {
        if (ready.isEmpty()) return;
        var batch=List.copyOf(ready);
        ready.clear();
        // The task only retains immutable private data, never the live SavedData.
        try {
            tail=tail.thenRunAsync(()->writeBatch(batch),Util.ioPool())
                    .exceptionally(ex->{
                        for (var file:batch) file.receipt.completeExceptionally(ex);
                        return null;
                    });
        } catch (RejectedExecutionException stopping) {
            tail.join();
            writeBatch(batch);
        }
    }

    static CompletableFuture<Void> barrier() {
        var q=LOCAL.get();
        if (q==null || q.writes.isEmpty()) return CompletableFuture.completedFuture(null);
        q.dispatch();
        return q.tail;
    }

    static void collect(boolean wait) {
        var q=LOCAL.get();
        if (q==null) return;
        q.accepting=false;
        q.dispatch();
        var it=q.writes.iterator();
        while (it.hasNext()) {
            var row=it.next();
            if (!wait && !row.getValue().result.isDone()) continue;
            q.finish(row.getKey(),row.getValue());
            it.remove();
        }
        if (q.writes.isEmpty()) LOCAL.remove();
    }

    private void finish(Path target, Pending pending) {
        bytes-=pending.bytes;
        try { pending.result.join(); }
        catch (CompletionException | CancellationException failure) {
            pending.source.setDirty();
            LogUtils.getLogger().error("Cannot write {}. Kept old file and marked data for retry.",target,failure);
        }
    }

    // A manual save or a synchronous size fallback must run after earlier
    // writes to that file. A normal periodic resubmission never waits here.
    private void beforeDirectWrite(Path target) {
        var it=writes.iterator();
        while (it.hasNext()) {
            var row=it.next();
            if (!row.getKey().equals(target)) continue;
            dispatch();
            finish(target,row.getValue());
            it.remove();
        }
    }

    public static boolean submit(SavedData data,File file,HolderLookup.Provider registries) {
        boolean taken=stage(data,file,registries);
        if (!taken && data.isDirty()) direct=true;
        return taken;
    }

    private static boolean stage(SavedData data,File file,HolderLookup.Provider registries) {
        var q=LOCAL.get();
        if (q==null) return false;
        if (q.writes.isEmpty() && !q.accepting) return false;
        if (q.accepting && !data.isDirty()) return false;
        Path target=file.toPath().toAbsolutePath().normalize();
        if (!q.accepting || q.writes.size()>=MAX_FILES || q.bytes>=MAX_BYTES
                || !file.getName().endsWith(".dat")) {
            q.beforeDirectWrite(target);
            return false;
        }
        long began=System.nanoTime();
        var root=new CompoundTag();
        root.put("data",data.save(new CompoundTag(),registries));
        NbtUtils.addCurrentDataVersion(root);
        long size=root.sizeInBytes();
        long converted=System.nanoTime();
        q.serialization+=converted-began;
        // Never serialize a mod's live object twice on a fallback.
        if (size>0 && size<=MAX_BYTES-q.bytes) {
            // BandData is final and builds a detached tree, including order and
            // gathering progress. Other mods may return references to live tags.
            var snapshot=data instanceof BandData ? root : root.copy();
            q.copying+=System.nanoTime()-converted;
            var receipt=new CompletableFuture<Void>();
            q.ready.add(new Save(target,snapshot,receipt));
            q.writes.add(Map.entry(target,new Pending(data,size,receipt)));
            q.bytes+=size;
            q.copied+=size;
            q.submitted++;
            data.setDirty(false);
            return true;
        }
        q.beforeDirectWrite(target);
        try {
            commit(target,root);
            data.setDirty(false);
        } catch (CompletionException failure) {
            data.setDirty();
            LogUtils.getLogger().error("Unable to save {}",target,failure);
        }
        return true;
    }

    static void commit(Path target,CompoundTag snapshot) {
        Path tmp=null;
        try {
            // Preserve vanilla's write-through behaviour for linked data files.
            // The check runs here to keep filesystem probes off the tick thread.
            if (Files.isSymbolicLink(target)) {
                NbtIo.writeCompressed(snapshot,target);
                return;
            }
            tmp=Files.createTempFile(target.getParent(),"bf-save-",".part");
            NbtIo.writeCompressed(snapshot,tmp);
            try {
                Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING);
            }
            tmp=null;
        } catch (IOException e) { throw new CompletionException(e); }
        finally {
            if (tmp!=null) try { Files.deleteIfExists(tmp); }
            catch (IOException e) { LogUtils.getLogger().warn("Temporary snapshot remains at {}",tmp,e); }
        }
    }
}
