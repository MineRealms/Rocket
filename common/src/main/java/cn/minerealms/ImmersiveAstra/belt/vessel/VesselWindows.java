package cn.minerealms.ImmersiveAstra.belt.vessel;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;
import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselLedger.Ship;

/**
 * Reproject the loaded surroundings into the cabin reference frame. Rendering only:
 * no copied BEs, no chunk requests, no interactions and no collision in the cabin.
 * Tiles are stable in exterior coordinates, so rotating a ship never rebakes its surroundings.
 */
final class VesselWindows {
    private static final int MAX_TILES=20, MAX_CELLS=6144;
    private final Map<BlockPos,Tile> tiles=new HashMap<>();
    private final Map<UUID,VesselView> traffic=new HashMap<>();
    private long revision;
    private BlockPos last;

    private static final class Tile {
        VesselView image;
        long version;
        Map<BlockPos,BlockState> cells;
    }

    void close(){
        for(var tile:tiles.values())if(tile.image!=null)tile.image.discard();
        for(var view:traffic.values())view.discard();
        traffic.clear();tiles.clear();last=null;
    }

    private static Vec3 imageOf(Ship ship,Quaternionf inverse,Vec3 at){
        var delta=at.subtract(ship.origin);
        var local=inverse.transform(new Vector3f((float)delta.x,(float)delta.y,(float)delta.z));
        return Vec3.atCenterOf(ship.plot).add(local.x,local.y,local.z);
    }
    private static VesselView image(ServerLevel inside){
        var v=VesselViews.create(inside);
        v.noPhysics=true;
        return v;
    }
    private static boolean spawn(ServerLevel l,VesselView view){
        if(l.addFreshEntity(view))return true;
        view.discard();return false;
    }
    private void rescan(ServerLevel outside,ServerLevel inside,Ship s,BlockPos center){
        var order=new ArrayList<BlockPos>();
        for(int x=-2;x<=2;x++)for(int y=-2;y<=2;y++)for(int z=-2;z<=2;z++){
            var pos=center.offset(8*x,8*y,8*z);
            if(pos.distToCenterSqr(s.origin)<22*22)order.add(pos);
        }
        order.sort(Comparator.comparingDouble(p->p.distToCenterSqr(s.origin)));
        var keep=new HashSet<BlockPos>();
        int left=MAX_CELLS;
        for(var pos:order){
            if(keep.size()>=MAX_TILES||left<512)break;
            int cx=pos.getX()>>4,cz=pos.getZ()>>4;
            var chunk=outside.getChunkSource().getChunkNow(cx,cz);
            if(chunk==null||outside.isOutsideBuildHeight(pos)||chunk.getSection(outside.getSectionIndex(pos.getY())).hasOnlyAir())continue;
            var cells=new HashMap<BlockPos,BlockState>();
            for(var at:BlockPos.betweenClosed(pos.offset(-4,-4,-4),pos.offset(3,3,3))){
                var st=chunk.getBlockState(at);
                if(!st.isAir())cells.put(at.subtract(pos),st);
            }
            if(cells.isEmpty())continue;
            left-=cells.size();
            keep.add(pos);
            var t=tiles.computeIfAbsent(pos,k->new Tile());
            if(!cells.equals(t.cells)){t.cells=cells;t.version=++revision;}
        }
        tiles.entrySet().removeIf(e->{
            if(keep.contains(e.getKey()))return false;
            if(e.getValue().image!=null)e.getValue().image.discard();
            return true;
        });
        last=center;
    }
    void update(ServerLevel outside,ServerLevel inside,Ship s,VesselLedger book,int tick){
        var inverse=new Quaternionf(s.body.attitude).conjugate();
        var pos=BlockPos.containing(s.origin);
        var center=new BlockPos((pos.getX()&~7)+4,(pos.getY()&~7)+4,(pos.getZ()&~7)+4);
        if(!center.equals(last)||java.lang.Math.floorMod(s.id.hashCode(),10)==tick%10)
            rescan(outside,inside,s,center);
        for(var e:tiles.entrySet()){
            var t=e.getValue();
            boolean fresh=t.image==null||t.image.isRemoved();
            if(fresh)t.image=image(inside);
            t.image.project(imageOf(s,inverse,Vec3.atCenterOf(e.getKey())),inverse,t.cells,t.version);
            if(fresh)spawn(inside,t.image);
        }
        var seen=new HashSet<UUID>();
        for(var other:book.ships.values()){
            if(other==s||other.view==null||other.view.level()!=outside||other.view.isRemoved()
                    ||other.origin.distanceToSqr(s.origin)>32*32||seen.size()>=6)continue;
            seen.add(other.id);
            var view=traffic.get(other.id);
            boolean fresh=view==null||view.isRemoved();
            if(fresh)traffic.put(other.id,view=image(inside));
            view.project(imageOf(s,inverse,other.origin),new Quaternionf(inverse).mul(other.body.attitude),other.cells,other.revision);
            if(fresh)spawn(inside,view);
        }
        traffic.entrySet().removeIf(e->{
            if(seen.contains(e.getKey()))return false;
            e.getValue().discard();return true;
        });
    }
}
