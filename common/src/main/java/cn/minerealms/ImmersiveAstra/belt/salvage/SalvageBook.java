package cn.minerealms.ImmersiveAstra.belt.salvage;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Server-thread ledger. Each transfer has a write-ahead intent and a single authoritative manifest.
 * Entities are transient views. Unloading one never releases or duplicates its cargo. */
final class SalvageBook {
    enum State { CUT, DRIFT, STOWED, PLACE, LANDED, CONFLICT }
    static final Map<MinecraftServer,SalvageBook> BOOKS=new WeakHashMap<>();
    static SalvageBook of(ServerLevel level){
        return BOOKS.computeIfAbsent(level.getServer(),s->new SalvageBook(s.getWorldPath(LevelResource.ROOT).resolve("data/ia_salvage")));
    }
    static final class Row {
        final UUID id;
        UUID owner;
        String dimension,sourceWorld="",releaseWorld="";
        BlockPos source,release;
        transient boolean verifySource;
        State state;
        Vec3 pos,target;
        Hull hull;
        CompoundTag cargo=new CompoundTag();
        boolean towing,delivered;
        long revision;
        transient boolean dirty;
        transient MovingHull view;
        transient UUID editor;
        Row(UUID id,ServerLevel level,Vec3 pos,UUID owner,Hull hull){
            this.id=id;this.pos=pos;this.owner=owner;this.hull=hull;
            dimension=dim(level);state=State.DRIFT;
        }
        Row(CompoundTag t){
            if(t.getInt("Schema")!=1)throw new IllegalArgumentException("Unknown salvage schema");
            id=t.getUUID("Id");owner=t.hasUUID("Owner")?t.getUUID("Owner"):null;
            state=State.valueOf(t.getString("State"));
            dimension=t.getString("World");revision=t.getLong("Revision");
            pos=read(t,"Pos");if(t.contains("Goal"))target=read(t,"Goal");
            delivered=t.getBoolean("Delivered");towing=t.getBoolean("Tow");cargo=CargoMetadata.portable(t.getCompound("Barrel").copy());
            if(t.contains("Source")){
                source=BlockPos.of(t.getLong("Source"));sourceWorld=t.getString("SourceWorld");
                verifySource=state==State.DRIFT||state==State.STOWED;
            }
            if(t.contains("Release")){
                release=BlockPos.of(t.getLong("Release"));releaseWorld=t.getString("ReleaseWorld");
            }
            hull=Hull.decode(t.getCompound("Hull"));
        }
        private static Vec3 read(CompoundTag t,String name){
            var data=t.getList(name,Tag.TAG_DOUBLE);
            if(data.size()!=3)throw new IllegalArgumentException("Invalid salvage position");
            var v=new Vec3(data.getDouble(0),data.getDouble(1),data.getDouble(2));
            if(!Double.isFinite(v.lengthSqr()))throw new IllegalArgumentException("Nonfinite salvage position");
            return v;
        }
        private static void write(CompoundTag t,String name,Vec3 v){
            var a=new ListTag();
            a.add(DoubleTag.valueOf(v.x));a.add(DoubleTag.valueOf(v.y));a.add(DoubleTag.valueOf(v.z));
            t.put(name,a);
        }
        CompoundTag snapshot(){
            var t=new CompoundTag();
            t.putInt("Schema",1);t.putUUID("Id",id);
            if(owner!=null)t.putUUID("Owner",owner);
            t.putString("State",state.name());t.putString("World",dimension);
            t.putLong("Revision",revision);t.putBoolean("Tow",towing);t.putBoolean("Delivered",delivered);
            if(source!=null){t.putLong("Source",source.asLong());t.putString("SourceWorld",sourceWorld);}
            if(release!=null){t.putLong("Release",release.asLong());t.putString("ReleaseWorld",releaseWorld);}
            write(t,"Pos",pos);if(target!=null)write(t,"Goal",target);
            t.put("Hull",hull.encode());t.put("Barrel",cargo);
            return t;
        }
        BlockPos anchor(){return BlockPos.containing(pos);}
        boolean active(){return state==State.DRIFT;}
        void hide(){
            if(view!=null&&!view.isRemoved())view.discard();
            view=null;
        }
    }
    final Map<UUID,Row> rows=new LinkedHashMap<>();
    // Index only claimed stationary cells. Ordinary block edits never scan historical ships.
    private record Location(String world,long pos){}
    private final Map<Location,Row> claims=new HashMap<>();
    private final Map<UUID,List<Location>> indexed=new HashMap<>();
    private void index(Row r){
        var previous=indexed.remove(r.id);
        if(previous!=null)for(var key:previous)claims.remove(key);
        if(r.active()||r.state==State.STOWED)return;
        var cells=new ArrayList<Location>(r.hull.cells.size());
        var anchor=r.anchor();
        for(var c:r.hull.cells){
            var key=new Location(r.dimension,anchor.offset(c.pos()).asLong());
            claims.put(key,r);cells.add(key);
        }
        indexed.put(r.id,cells);
    }
    Row claim(ServerLevel level,BlockPos pos){
        return claims.get(new Location(dim(level),pos.asLong()));
    }
    private final Set<String> unreadable=new HashSet<>();
    private final Path directory;
    private boolean offline;
    static String dim(ServerLevel level){return level.dimension().location().toString();}
    private SalvageBook(Path dir){
        directory=dir;
        try{
            Files.createDirectories(dir);
            try(var files=Files.newDirectoryStream(dir,"*.dat")){
                for(Path file:files)try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))){
                    var r=new Row(Objects.requireNonNull(NbtIo.read(in)));
                    if(!file.equals(path(r.id)))throw new IOException("Manifest ID mismatch");
                    rows.put(r.id,r);index(r);
                }catch(Exception e){
                    unreadable.add(file.getFileName().toString());
                    LogUtils.getLogger().error("Quarantined unreadable salvage ledger {}",file,e);
                }
            }
        }catch(IOException ex){
            offline=true;
            LogUtils.getLogger().error("Salvage storage unavailable",ex);
        }
    }
    Path path(UUID id){return directory.resolve(id+".dat");}
    boolean writable(){return !offline;}
    // Keep temp and destination on the same volume. Fail closed if atomic publication is unavailable.
    boolean commit(Row row){
        if(offline||unreadable.contains(row.id+".dat"))return false;
        try{
            row.revision++;
            var file=path(row.id);
            var temp=directory.resolve(row.id+".tmp");
            try(var raw=new FileOutputStream(temp.toFile());var stream=new DataOutputStream(new BufferedOutputStream(raw))){
                NbtIo.write(row.snapshot(),stream);
                stream.flush();
                raw.getChannel().force(true);
            }
            // On Windows an indexer can briefly deny deleting the old file. Retain the
            // synced temp file, never delete the previous revision or fall back to a copy.
            for(int attempt=0;;attempt++){
                try{
                    Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                    break;
                }catch(AccessDeniedException busy){
                    if(attempt>=5||Thread.currentThread().isInterrupted())throw busy;
                    java.util.concurrent.locks.LockSupport.parkNanos(1_000_000L<<attempt);
                }
            }
            row.dirty=false;
            rows.put(row.id,row);index(row);
            return true;
        }catch(Exception error){
            offline=true;
            LogUtils.getLogger().error("Freezing salvage operations on journal failure {}",row.id,error);
            return false;
        }
    }
    Row tow(UUID player){
        for(var row:rows.values())if(player.equals(row.owner)&&(row.towing||row.state==State.STOWED))return row;
        return null;
    }
    void flush(){
        for(var r:rows.values())if(r.dirty)commit(r);
    }
    static void stop(MinecraftServer server){
        var book=BOOKS.remove(server);
        if(book!=null)book.flush();
    }
}
