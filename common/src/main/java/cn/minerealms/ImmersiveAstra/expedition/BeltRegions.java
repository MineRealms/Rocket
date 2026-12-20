package cn.minerealms.ImmersiveAstra.expedition;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;

/** Capture the pre-upgrade region set once. Never inspect region files inside a feature loop. */
public final class BeltRegions {
    private BeltRegions(){}
    private static final Map<ServerLevel,BeltField.Layout> layouts=new WeakHashMap<>();
    private static final Map<ServerLevel,BeltField.Layout> blockRegions=new WeakHashMap<>();
    // Before hybrid generation, even the largest virgin asteroids used projections.
    // Preserve that choice for the whole body if any of its chunks might be old.
    private static final Map<ServerLevel,BeltField.Layout> preHybrid=new WeakHashMap<>();
    private static final Pattern REGION=Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.mca");
    public static synchronized BeltField.Layout of(ServerLevel level){
        return layouts.computeIfAbsent(level,l->read(l,"ia-belt-v2.regions"));
    }
    public static List<BeltField.Rock> nearby(ServerLevel level,int x,int z,int range){
        return of(level).nearby(level.getSeed(),x,z,range);
    }
    // v2 saves may already contain sparse rock blocks even where v1 never generated.
    // Persist a second immutable boundary. Never project a virgin solid over a mined old region.
    public static synchronized void prepare(ServerLevel level){
        of(level);
        blockRegions.computeIfAbsent(level,l->read(l,"ia-entity-v1.regions"));
        preHybrid.computeIfAbsent(level,l->read(l,"ia-hybrid-v1.regions"));
    }
    public static synchronized boolean virtual(ServerLevel level,BeltField.Rock r){
        var old=blockRegions.get(level);
        if(old==null){prepare(level);old=blockRegions.get(level);}
        int i=Math.floorDiv(r.x()+128,256),j=Math.floorDiv(r.z()+128,256);
        if(old.frozen(i,j)||of(level).frozen(i,j))return false;
        return r.r()<BeltField.LARGE&&r.site()==BeltField.NONE||preHybrid.get(level).frozen(i,j);
    }
    public static List<BeltField.Rock> chunk(ServerLevel level,int x,int z){
        return BeltTiles.chunk(of(level),level.getSeed(),x&~15,z&~15);
    }
    private static BeltField.Layout read(ServerLevel level,String snapshotName){
        if(!level.dimension().equals(Expeditions.BELT)||level.getMaxBuildHeight()<BeltField.HEIGHT)
            return BeltField.LEGACY;
        Path folder=DimensionType.getStorageFolder(level.dimension(),level.getServer().getWorldPath(LevelResource.ROOT));
        Path snapshot=folder.resolve(snapshotName);
        try{
            if(!Files.exists(snapshot)){
                Files.createDirectories(folder);
                var regions=new TreeSet<String>();
                Path dir=folder.resolve("region");
                if(Files.isDirectory(dir)){
                    try(var files=Files.newDirectoryStream(dir,"r.*.*.mca")){
                        for(Path file:files){
                            String name=file.getFileName().toString();
                            if(REGION.matcher(name).matches()&&Files.size(file)>8192)regions.add(name);
                        }
                    }
                }
                Path temp=Files.createTempFile(folder,"ia-belt-",".tmp");
                Files.write(temp,regions);
                Files.move(temp,snapshot,StandardCopyOption.ATOMIC_MOVE);
            }
            var keys=new HashSet<Long>();
            for(String name:Files.readAllLines(snapshot)){
                var match=REGION.matcher(name);
                if(!match.matches())throw new IOException("Invalid belt layout entry");
                keys.add(BeltField.Layout.region(Integer.parseInt(match.group(1)),Integer.parseInt(match.group(2))));
            }
            return keys.isEmpty()?BeltField.NEW:new BeltField.Layout(keys);
        }catch(IOException|NumberFormatException ex){
            com.mojang.logging.LogUtils.getLogger().warn("Cannot open {}. Keeping the original asteroid field.",snapshot,ex);
            return BeltField.LEGACY;
        }
    }
}
