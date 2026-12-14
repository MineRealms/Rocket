package cn.minerealms.ImmersiveAstra.belt.vessel;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Only the live plot owns inventory. The relocation journal is never used as a second inventory. */
final class VesselLedger {
    enum Phase { LIFTING, LIVE, LANDING, RETIRED, CONFLICT }
    static final class Ship {
        final UUID id,owner;
        final String world;
        final BlockPos plot,source;
        final Set<UUID> crew=new HashSet<>();
        final VesselDynamics body=new VesselDynamics();
        Phase phase=Phase.LIFTING;
        Vec3 origin,thrust=Vec3.ZERO,torque=Vec3.ZERO;
        UUID drive;
        BlockPos landing;
        Map<BlockPos,BlockState> cells=Map.of();
        long revision;
        net.minecraft.world.level.ChunkPos outerPin;
        boolean connected,helm;
        boolean pinned,dirty,brake=true,checkSource;
        int wake,editDelay;
        VesselView view;
        final VesselWindows windows=new VesselWindows();
        Ship(UUID id,UUID owner,String world,BlockPos source,BlockPos plot){
            this.id=id;this.owner=owner;this.world=world;this.source=source.immutable();this.plot=plot;
            origin=Vec3.atCenterOf(source);
        }
        boolean member(UUID player){return owner.equals(player)||crew.contains(player);}
        boolean contains(BlockPos at){return at.distManhattan(plot)<=21&&at.distSqr(plot)<=147
                &&Math.abs(at.getX()-plot.getX())<=7&&Math.abs(at.getY()-plot.getY())<=7&&Math.abs(at.getZ()-plot.getZ())<=7;}
        void halt(){helm=false;brake=true;thrust=Vec3.ZERO;torque=Vec3.ZERO;}
        CompoundTag data(){
            var t=new CompoundTag();
            t.putInt("Version",1);t.putUUID("Ship",id);t.putUUID("Owner",owner);t.putString("World",world);
            t.putLong("Source",source.asLong());t.putLong("Plot",plot.asLong());t.putString("Phase",phase.name());
            if(landing!=null)t.putLong("Landing",landing.asLong());
            if(drive!=null)t.putUUID("Drive",drive);
            var access=new ListTag();
            for(var user:crew)access.add(NbtUtils.createUUID(user));
            t.put("Crew",access);
            t.putDouble("X",origin.x);t.putDouble("Y",origin.y);t.putDouble("Z",origin.z);
            var q=body.attitude;
            t.putFloat("Qx",q.x);t.putFloat("Qy",q.y);t.putFloat("Qz",q.z);t.putFloat("Qw",q.w);
            return t;
        }
        static Ship from(CompoundTag t){
            if(t.getInt("Version")!=1)throw new IllegalArgumentException("unknown vessel version");
            var s=new Ship(t.getUUID("Ship"),t.getUUID("Owner"),t.getString("World"),
                    BlockPos.of(t.getLong("Source")),BlockPos.of(t.getLong("Plot")));
            s.phase=Phase.valueOf(t.getString("Phase"));s.checkSource=true;
            if(t.contains("Landing"))s.landing=BlockPos.of(t.getLong("Landing"));
            if(t.hasUUID("Drive"))s.drive=t.getUUID("Drive");
            for(var user:t.getList("Crew",Tag.TAG_INT_ARRAY))s.crew.add(NbtUtils.loadUUID(user));
            s.origin=new Vec3(t.getDouble("X"),t.getDouble("Y"),t.getDouble("Z"));
            var q=s.body.attitude.set(t.getFloat("Qx"),t.getFloat("Qy"),t.getFloat("Qz"),t.getFloat("Qw"));
            if(!Double.isFinite(s.origin.lengthSqr())||!q.isFinite()||q.lengthSquared()<.5)throw new IllegalArgumentException("bad pose");
            q.normalize();
            return s;
        }
    }
    private final Path dir;
    final Map<UUID,Ship> ships=new LinkedHashMap<>();
    final Map<Long,Ship> plots=new HashMap<>();
    private int serial;
    boolean offline;
    VesselLedger(MinecraftServer server){
        dir=server.getWorldPath(LevelResource.ROOT).resolve("data/ia_vessels");
        try{
            Files.createDirectories(dir);
            try(var files=Files.newDirectoryStream(dir,"*.dat")){
                for(var file:files)try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))){
                    var ship=Ship.from(Objects.requireNonNull(NbtIo.read(in)));
                    if(!path(ship).equals(file))throw new IOException("ship ID mismatch");
                    if(plots.put(ship.plot.asLong(),ship)!=null)throw new IOException("double plot reservation");
                    if(ship.phase==Phase.LIFTING||ship.phase==Phase.LANDING){
                        LogUtils.getLogger().error("Interrupted vessel handoff {} for {}. Quarantined plots at {} and {}. Keep the .transfer journal.",
                            ship.phase,ship.id,ship.plot,ship.landing==null?ship.source:ship.landing);
                        ship.phase=Phase.CONFLICT;
                    }
                    if(ship.phase!=Phase.RETIRED)ships.put(ship.id,ship);
                }
            }
        }catch(Exception e){offline=true;LogUtils.getLogger().error("Vessel index unavailable, leaving plots untouched",e);}
    }
    BlockPos allocate(){
        while(serial<1000000){
            int i=serial++;
            var at=new BlockPos(8200+(i%1000)*2048,128,8200+(i/1000)*2048);
            if(!plots.containsKey(at.asLong()))return at;
        }
        throw new IllegalStateException("Vessel plots exhausted");
    }
    Ship at(BlockPos pos){
        var center=new BlockPos(8200+2048*Math.floorDiv(pos.getX()-8200+1024,2048),
                128,8200+2048*Math.floorDiv(pos.getZ()-8200+1024,2048));
        var s=plots.get(center.asLong());
        return s!=null&&s.phase==Phase.LIVE?s:null;
    }
    private Path path(Ship ship){return dir.resolve(ship.id+".dat");}
    boolean write(Ship ship){return save(ship,path(ship),ship.data());}
    boolean intent(Ship ship,CompoundTag blocks){
        return save(ship,dir.resolve(ship.id+".transfer"),blocks);
    }
    void clearIntent(Ship ship){
        try{Files.deleteIfExists(dir.resolve(ship.id+".transfer"));}
        catch(IOException e){LogUtils.getLogger().warn("Stale transit snapshot {}",ship.id,e);}
    }
    private boolean save(Ship ship,Path file,CompoundTag data){
        if(offline)return false;
        var tmp=dir.resolve(ship.id+".tmp");
        try{
            try(var stream=new FileOutputStream(tmp.toFile());var out=new DataOutputStream(new BufferedOutputStream(stream))){
                NbtIo.write(data,out);out.flush();stream.getChannel().force(true);
            }
            for(int i=0;;i++)try{
                Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);break;
            }catch(AccessDeniedException busy){
                if(i>=5)throw busy;
                java.util.concurrent.locks.LockSupport.parkNanos(1_000_000L<<i);
            }
            if(file.equals(path(ship))){
                plots.put(ship.plot.asLong(),ship);
                if(ship.phase==Phase.RETIRED)ships.remove(ship.id);
                else ships.put(ship.id,ship);
                ship.dirty=false;
            }
            return true;
        }catch(Exception e){
            offline=true;LogUtils.getLogger().error("Error committing vessel {}",ship.id,e);return false;
        }
    }
}
