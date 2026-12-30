package cn.minerealms.ImmersiveAstra.belt.vessel;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Only the live plot owns inventory. The relocation journal is never used as a second inventory. */
final class VesselLedger {
    enum Phase { LIFTING, LIVE, WRECK, LANDING, RETIRED, CONFLICT }
    static final class Ship {
        final UUID id,owner;
        String world,homeWorld;
        UUID portId,coreId,stationId;
        boolean sandbox;
        boolean breakup,fieldRecovered;
        int patches;
        String display="";
        net.minecraft.core.BlockPos homePos(){return portPos;}
        int tier;
        long energy;
        long shiftUntil; // absolute server game tick, never wall time
        long nextModuleWork; // transient shared cooldown for external maintenance modules
        BlockPos portPos;
        net.minecraft.core.Direction forward=net.minecraft.core.Direction.SOUTH;
        final DockPassage passage=new DockPassage();
        final HullWeather weather=new HullWeather();
        BeltMeteor meteor; // Short-lived exterior projection, never an inventory or a saved ship.
        final VesselNavigation.Nav nav=new VesselNavigation.Nav();
        final VesselEquipment systems=new VesselEquipment();
        int ticketRadius(){return tier==0?2:4;}
        int width(){return tier==0?7:5+2*tier;}
        int front(){return tier==0?7:1+6*tier;}
        int limit(){return switch(tier){case 2->3072;case 3->6144;case 4->10240;case 5->16384;default->1536;};}
        BlockPos min(){return plot.offset(-width(),-width(),tier==0?-7:-6);}
        BlockPos max(){return plot.offset(width(),width(),front());}
        long capacity(){return 8_000_000L*tier*tier;}
        boolean paired(){return portId!=null;}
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
        int wake,editDelay,turnTicks;
        VesselView view,gantry;
        final VesselWindows windows=new VesselWindows();
        Ship(UUID id,UUID owner,String world,BlockPos source,BlockPos plot){
            this.id=id;this.owner=owner;this.world=world;this.source=source.immutable();this.plot=plot;
            origin=Vec3.atCenterOf(source);
        }
        boolean member(UUID player){return owner.equals(player)||crew.contains(player);}
        boolean contains(BlockPos at){return VesselTransfer.within(at,min(),max());}
        void halt(){turnTicks=0;helm=false;brake=true;thrust=Vec3.ZERO;torque=Vec3.ZERO;}
        CompoundTag data(){
            var t=new CompoundTag();
            t.putInt("Version",1);t.putUUID("Ship",id);t.putUUID("Owner",owner);t.putString("World",world);
            t.putLong("Source",source.asLong());t.putLong("Plot",plot.asLong());t.putString("Phase",phase.name());
            if(paired()){
                t.putBoolean("Sandbox",sandbox);t.putString("Name",display);t.putUUID("Station",stationId);t.putUUID("Port",portId);t.putUUID("Core",coreId);
                t.putLong("Dock",portPos.asLong());t.putInt("Tier",tier);
                t.putString("Home",homeWorld);t.putString("Forward",forward.getName());
                t.putLong("EU",energy);t.put("Flight",nav.write());t.putIntArray("Weather",weather.save());
                if(shiftUntil>0 && phase==Phase.LIVE)t.putLong("ShiftUntil",shiftUntil);
                t.putBoolean("Breakup",breakup);t.putInt("SparePatches",patches);
                if(fieldRecovered)t.putBoolean("FieldRecovered",true);
            }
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
            if(t.hasUUID("Port")){
                s.sandbox=t.getBoolean("Sandbox");s.display=t.getString("Name");s.stationId=t.getUUID("Station");s.portId=t.getUUID("Port");s.coreId=t.getUUID("Core");s.portPos=BlockPos.of(t.getLong("Dock"));
                s.homeWorld=t.getString("Home");s.tier=t.getInt("Tier");
                s.forward=Objects.requireNonNull(net.minecraft.core.Direction.byName(t.getString("Forward")));
                if(s.tier<1||s.tier>5||s.forward.getStepY()!=0)throw new IllegalArgumentException("bad dock record");
                s.energy=Math.max(0,Math.min(s.capacity(),t.getLong("EU")));s.nav.read(t.getCompound("Flight"));s.weather.load(t.getIntArray("Weather"));
                if(s.phase==Phase.LIVE)s.shiftUntil=t.getLong("ShiftUntil");
                s.breakup=t.getBoolean("Breakup");s.patches=t.getInt("SparePatches");
                s.fieldRecovered=t.getBoolean("FieldRecovered");
                if(t.contains("FieldRecovered")&&(!t.contains("FieldRecovered",Tag.TAG_BYTE)
                        ||!s.breakup||!s.weather.distress()||s.phase==Phase.LIVE))
                    throw new IllegalArgumentException("Invalid field recovery record");
                if(s.patches<0||s.patches>VesselStores.CAPACITY||t.contains("SparePatches")&&!t.contains("SparePatches",Tag.TAG_INT))
                    throw new IllegalArgumentException("Invalid spare locker");
            }
            if(s.phase==Phase.WRECK&&(!s.paired()||!s.breakup||!s.weather.distress()
                    ||VesselNavigation.status(s).stage()!=VesselNavigation.Stage.FREE))
                throw new IllegalArgumentException("Invalid wreck record");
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
            var ports=new HashMap<UUID,Ship>();
            var cores=new HashMap<UUID,Ship>();
            try(var files=Files.newDirectoryStream(dir,"*.dat")){
                for(var file:files)try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))){
                    var ship=Ship.from(Objects.requireNonNull(NbtIo.read(in)));
                    if(!path(ship).equals(file))throw new IOException("ship ID mismatch");
                    if(plots.put(ship.plot.asLong(),ship)!=null)throw new IOException("double plot reservation");
                    // The intent is written before the phase change, and removed after
                    // commit. Either crash window can leave a seemingly final record.
                    if(ship.phase==Phase.LIFTING||ship.phase==Phase.LANDING||!noIntent(ship)){
                        LogUtils.getLogger().error("Interrupted vessel handoff {} for {}. Quarantined plots at {} and {}. Keep the .transfer journal.",
                            ship.phase,ship.id,ship.plot,ship.landing==null?ship.source:ship.landing);
                        ship.phase=Phase.CONFLICT;
                    }
                    if(ship.paired()){
                        unique(ports,ship.portId,ship);
                        unique(cores,ship.coreId,ship);
                    }
                }
            }
            try(var files=Files.newDirectoryStream(dir,"*.transfer")){
                for(var file:files){
                    var name=file.getFileName().toString();
                    if(!Files.isRegularFile(dir.resolve(name.replace(".transfer",".dat")),LinkOption.NOFOLLOW_LINKS))
                        throw new IOException("Transfer journal without vessel record "+name);
                }
            }
            // A crash between the two intent writes or deletions can leave just one
            // journal. Either half must quarantine the other plot before exposure.
            var byId=new HashMap<UUID,Ship>();
            for(var ship:plots.values())byId.put(ship.id,ship);
            for(var ship:plots.values())if(!noIntent(ship)){
                var journal=journal(ship);
                if(!journal.contains("FieldTransfer")&&!journal.contains("FieldPeer"))continue;
                var peer=byId.get(journal.getUUID("FieldPeer"));
                if(peer==null||peer==ship||!journal.hasUUID("FieldTransfer")||!ship.id.equals(journal.getUUID("Ship")))
                    throw new IOException("Bad field transfer journal "+ship.id);
                peer.phase=Phase.CONFLICT;
            }
            for(var ship:plots.values())if(ship.phase!=Phase.RETIRED)ships.put(ship.id,ship);
        }catch(Exception e){offline=true;LogUtils.getLogger().error("Vessel index unavailable, leaving plots untouched",e);}
    }
    private static void unique(Map<UUID,Ship> identities,UUID serial,Ship ship){
        var prior=identities.putIfAbsent(serial,ship);
        if(prior!=null){
            prior.phase=ship.phase=Phase.CONFLICT;
            LogUtils.getLogger().error("Duplicate vessel serial {} on {} and {}",serial,prior.id,ship.id);
        }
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
        var s=reserved(pos);
        return !offline&&s!=null&&s.phase==Phase.LIVE?s:null;
    }
    Ship reserved(BlockPos pos){
        var center=new BlockPos(8200+2048*Math.floorDiv(pos.getX()-8200+1024,2048),
                128,8200+2048*Math.floorDiv(pos.getZ()-8200+1024,2048));
        return plots.get(center.asLong());
    }
    private Path path(Ship ship){return dir.resolve(ship.id+".dat");}
    boolean write(Ship ship){return save(ship,path(ship),ship.data());}
    boolean clearForRecovery(Ship ship){
        return !offline&&ships.get(ship.id)==ship&&plots.get(ship.plot.asLong())==ship
                &&noIntent(ship);
    }
    private boolean noIntent(Ship ship){
        return Files.notExists(dir.resolve(ship.id+".transfer"),LinkOption.NOFOLLOW_LINKS);
    }
    boolean intent(Ship ship,CompoundTag blocks){
        return noIntent(ship)&&save(ship,dir.resolve(ship.id+".transfer"),blocks);
    }
    CompoundTag journal(Ship ship) throws IOException {
        var file=dir.resolve(ship.id+".transfer");
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS) || Files.size(file)>32L*1024*1024)
            throw new IOException("missing or oversized journal");
        try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))){
            var data=NbtIo.read(in);
            if(data==null || in.read()!=-1)throw new IOException("invalid transfer journal");
            return data;
        }
    }
    void clearIntent(Ship ship){
        try{Files.deleteIfExists(dir.resolve(ship.id+".transfer"));}
        catch(IOException e){
            offline=true;
            LogUtils.getLogger().error("Vessel index paused; stale transit snapshot {}",ship.id,e);
        }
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
