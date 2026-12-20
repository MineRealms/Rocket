package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.docking.DockLayout;
import cn.minerealms.ImmersiveAstra.expedition.BeltField;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselLedger.Ship;

/** Public far field. Neither the seed nor station coordinates nor machine data leave the server. */
final class VesselVista {
    private VesselView marker;
    private Map<BlockPos,BlockState> port=Map.of();
    private BlockPos center;
    private Vec3 beltAnchor;
    private long revision;
    void close(){
        if(marker!=null)marker.discard();
        marker=null;port=Map.of();center=null;beltAnchor=null;
    }
    boolean represented(BlockPos at){
        return center!=null&&!port.isEmpty()&&port.containsKey(at.subtract(center));
    }
    private void samplePort(ServerLevel home,Ship s){
        if(home==null||!home.hasChunkAt(s.portPos))return;
        if(!s.sandbox&&VesselHooks.station(home,s.portPos,s.owner,false,false)==null){
            if(!port.isEmpty()){port=Map.of();revision++;}
            return;
        }
        center=s.source.relative(s.forward.getOpposite(),10);
        var next=new LinkedHashMap<BlockPos,BlockState>();
        for(var local:DockLayout.station().keySet()){
            var pos=s.source.offset(DockLayout.rotate(local,s.forward));
            if(!home.hasChunkAt(pos))return;
            var state=home.getBlockState(pos);
            if(!state.isAir())next.put(pos.subtract(center),state);
        }
        if(!next.equals(port)){port=next;revision++;}
    }
    private void field(ServerLevel belt,Vec3 anchor){
        if(belt==null||anchor==null)return;
        if(beltAnchor!=null&&beltAnchor.subtract(anchor).horizontalDistanceSqr()<96*96)return;
        beltAnchor=anchor;
        var rocks=cn.minerealms.ImmersiveAstra.expedition.BeltRegions.nearby(belt,(int)Math.floor(anchor.x),(int)Math.floor(anchor.z),1900);
        rocks.sort(Comparator.comparingDouble(r->anchor.distanceToSqr(r.x(),r.y(),r.z())));
        int[] cells=new int[Math.min(64,rocks.size())*8];
        var centers=new long[cells.length/8];
        for(int i=0;i<cells.length/8;i++){
            var r=rocks.get(i);int j=i*8;
            centers[i]=BlockPos.asLong(r.x(),r.y(),r.z());
            cells[j]=(int)Math.round(r.x()+.5-anchor.x);cells[j+1]=r.y();cells[j+2]=(int)Math.round(r.z()+.5-anchor.z);
            cells[j+3]=r.r();cells[j+4]=r.type()+5*r.shape();cells[j+5]=(int)Math.round(1000*r.height());
            cells[j+6]=(int)Math.round(1000*r.width());cells[j+7]=(int)Math.round(1000*Math.atan2(r.sin(),r.cos()));
        }
        var data=new CompoundTag();data.putIntArray("rocks",cells);data.putLongArray("centers",centers);
        marker.getEntityData().set(VesselView.WORKING,data);
    }
    void update(ServerLevel outside,ServerLevel inner,Ship s,Quaternionf inverse,int tick){
        if(!s.paired()||s.sandbox)return;
        boolean fresh=marker==null||marker.isRemoved();
        if(fresh){
            marker=VesselViews.create(inner);marker.noPhysics=true;marker.noCulling=true;beltAnchor=null;
            marker.getEntityData().set(VesselView.EQUIPMENT,4096);
        }
        boolean inBelt=outside.dimension().equals(Expeditions.BELT);
        var home=VesselDocks.home(inner.getServer(),s);
        if(fresh||tick%20==0)samplePort(home,s);
        var belt=inner.getServer().getLevel(Expeditions.BELT);
        var anchor=VesselNavigation.beltVista(s,inBelt);
        if(inBelt||anchor!=null&&belt!=null&&belt.hasChunkAt(BlockPos.containing(anchor)))field(belt,anchor);
        double y=s.origin.y;
        double fraction=inBelt?1-.5*Math.max(0,(y-BeltField.HEIGHT)/(VesselFlightProfile.APEX-BeltField.HEIGHT))
                :.5*Math.max(0,(y-s.source.getY()-.5)/(VesselFlightProfile.APEX-s.source.getY()-.5));
        var p=center==null?Vec3.ZERO:Vec3.atCenterOf(center).subtract(s.origin);
        var offset=inBelt&&beltAnchor!=null?beltAnchor.subtract(s.origin):Vec3.ZERO;
        var data=new CompoundTag();
        // The interior has its own fixed time. The exterior sun belongs to
        // the belt frame until the client applies the inverse ship attitude.
        var lighting=VesselHooks.beltLight();
        if(lighting!=null){
            var sun=lighting.light().starDirection();
            data.putFloat("sunX",(float)sun.getX());
            data.putFloat("sunY",(float)sun.getY());
            data.putFloat("sunZ",(float)sun.getZ());
        }
        data.putFloat("progress",(float)Math.max(0,Math.min(1,fraction)));
        data.putFloat("fx",s.forward.getStepX());data.putFloat("fz",s.forward.getStepZ());
        data.putFloat("px",inBelt?0:(float)p.x);
        data.putFloat("py",inBelt?-6000:(float)p.y);
        data.putFloat("pz",inBelt?0:(float)p.z);
        data.putFloat("bx",(float)offset.x);data.putFloat("bz",(float)offset.z);
        data.putFloat("by",inBelt?(float)y:6000);
        if(inBelt){
            data.putDouble("wx",s.origin.x);
            data.putDouble("wz",s.origin.z);
        }
        marker.getEntityData().set(VesselView.VISTA,data);
        marker.project(Vec3.atCenterOf(s.plot),inverse,port,revision);
        if(fresh&&!inner.addFreshEntity(marker))marker.discard();
    }
}
