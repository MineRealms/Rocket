package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.belt.salvage.ExternalHulls;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Map;

import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselMath.*;

/**
 * Server-owned, free-flight rigid body. Velocity is the world COM displacement per tick.
 * Spin is in local radians/tick. Attitude rotates local vectors into the world. The
 * position stored by the entity remains the center of the core, not the center of mass.
 */
public final class VesselDynamics {
    public Vec3 velocity=Vec3.ZERO;
    public Vector3f spin=new Vector3f();
    public Quaternionf attitude=new Quaternionf();
    public double mass;
    public Vec3 center=Vec3.ZERO;
    private Inertia body;
    private Node tree;
    private Box[] parts;
    private Box shell;
    private double radius;

    public VesselDynamics() {}

    public void rebuild(Map<BlockPos,BlockState> cells) {rebuild(new VesselGeometry(cells));}

    VesselEquipment equipment;
    void rebuild(VesselGeometry geometry) {rebuild(geometry,Map.of());}
    void rebuild(VesselGeometry geometry, Map<BlockPos,Double> payload) {
        var points=new ArrayList<Part>(geometry.cells.size());
        geometry.cells.forEach((p,state)->points.add(new Part(p.getX(),p.getY(),p.getZ(),weight(state)+payload.getOrDefault(p,0d))));
        var next=inertia(points);
        if(body!=null && mass>0 && next.mass()>0 && spin.isFinite() && valid(attitude)){
            // Changing the reference point changes its linear velocity by omega cross r.
            var offset=new Vector3d(next.center()).sub(body.center());
            var correction=rotation(attitude).transform(new Vector3d(spin).cross(offset));
            velocity=velocity.add(vec(correction));
        }
        body=next;
        mass=body.mass();
        center=vec(body.center());
        shell=box(geometry.bounds);
        radius=shell.radius(body.center());
        parts=geometry.solid.stream().map(VesselDynamics::box).toArray(Box[]::new);
        tree=parts.length==0 ? null : new Node(parts,0,parts.length);
    }

    // Relative dry mass. Inventory NBT never crosses into the public geometry or physics loop.
    private static double weight(BlockState state) {
        String path=BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        if(path.contains("reactor") || path.contains("tungsten") || path.contains("engine"))return 4;
        if(path.contains("machine") || path.contains("controller") || path.contains("motor") || path.contains("thruster"))return 2.5;
        if(path.contains("glass") || path.contains("window") || path.contains("polymer"))return .5;
        if(path.startsWith("light") || path.contains("_light") || path.contains("wire") || path.contains("ladder") || path.contains("lamp"))return .25;
        if(path.contains("frame") || path.contains("truss") || path.contains("alumin"))return .7;
        if(path.contains("steel") || path.contains("iron") || path.contains("casing"))return 1.6;
        return 1;
    }
    private static Vector3d v(Vec3 p){return new Vector3d(p.x,p.y,p.z);}
    private static Vec3 vec(Vector3d v){return new Vec3(v.x,v.y,v.z);}
    private static Box box(AABB b){return Box.of(b.minX,b.minY,b.minZ,b.maxX,b.maxY,b.maxZ);}
    private static AABB aabb(Box b){
        return new AABB(b.x()-b.hx(),b.y()-b.hy(),b.z()-b.hz(),b.x()+b.hx(),b.y()+b.hy(),b.z()+b.hz());
    }
    private static boolean valid(Quaternionf q){return q.isFinite() && q.lengthSquared()>1e-12;}
    private static Quaterniond rotation(Quaternionf q){return new Quaterniond(q).normalize();}
    private static Vector3d bounded(Vector3d d,double max){
        if(!d.isFinite())return d.zero();
        if(d.lengthSquared()>max*max)d.normalize(max);
        return d;
    }
    private Vector3d com(Vec3 origin,Quaterniond q){return q.transform(v(center)).add(v(origin));}
    private Vec3 core(Vector3d com,Quaterniond q){return vec(new Vector3d(com).sub(q.transform(v(center))));}

    public AABB bounds(Vec3 origin,Quaternionf q) {
        if(shell==null || !valid(q))return new AABB(origin,origin).inflate(.5);
        return aabb(shell.transformed(rotation(q),v(origin)));
    }

    public boolean free(ServerLevel l,Entity view,Vec3 origin,Quaternionf q) {
        if(!valid(q)||tree==null||!Double.isFinite(origin.lengthSqr()))return false;
        var rot=rotation(q);
        var com=com(origin,rot);
        return sweep(l,view,rot,rot,com,com)==1;
    }

    /** Docking aligns the core itself along a straight line, unlike free rotation about the COM.
     * Split long arcs to keep the broad phase local. Each interval still uses continuous SAT. */
    public boolean clearPath(ServerLevel level,Entity view,Vec3 origin,Vec3 target,Quaternionf end) {
        return clearPath(level,view,origin,target,attitude,end,false);
    }

    boolean clearNavigationPath(ServerLevel level,Entity view,Vec3 origin,Vec3 target,Quaternionf start,Quaternionf end) {
        return clearPath(level,view,origin,target,start,end,true);
    }

    private boolean clearPath(ServerLevel level,Entity view,Vec3 origin,Vec3 target,Quaternionf start,Quaternionf end,
                              boolean navigation) {
        if(tree==null||!valid(start)||!valid(end)||!Double.isFinite(origin.lengthSqr()+target.lengthSqr()))return false;
        var a=rotation(start);
        var b=rotation(end);
        var first=v(origin);
        var last=v(target);
        var pivot=new Vector3d();
        double reach=shell.radius(pivot);
        double angle=2*Math.acos(Math.min(1,Math.abs(a.dot(b))));
        int steps=Math.max(1,(int)Math.ceil(Math.max(angle/.16,
                origin.distanceTo(target)/(navigation?128:4))));
        var q=a;
        var p=first;
        for(int i=1;i<=steps;i++){
            double t=(double)i/steps;
            var next=i==steps?b:new Quaterniond(a).slerp(b,t).normalize();
            var stop=i==steps?last:new Vector3d(first).lerp(last,t);
            if(sweep(level,view,q,next,p,stop,pivot,reach,navigation)<1)return false;
            q=next;p=stop;
        }
        return true;
    }

    public Vec3 step(ServerLevel level,Entity view,Vec3 origin,int grade,Vec3 thrust,Vec3 torque,boolean brake) {
        if(tree==null || mass<=0 || !valid(attitude) || !Double.isFinite(origin.lengthSqr())){
            stop();
            return origin;
        }
        var q0=rotation(attitude);
        var start=com(origin,q0);
        var vel=bounded(v(velocity),3.6);
        var angular=bounded(new Vector3d(spin),.1);
        var moment=new Vector3d();
        if(grade>0){
            int tier=Math.min(5,grade);
            double power=2+1.6*tier;
            if(equipment!=null){
                Vec3 demand=brake?vec(new Quaterniond(q0).conjugate().transform(new Vector3d(vel).negate())):thrust;
                power*=Math.max(.2,equipment.response(demand,0))*(1+.35*equipment.engines);
            }
            double top=Math.min(3.6,1.2+.6*tier);
            if(brake){
                // Active RCS braking only. A powerless hull keeps its momentum in vacuum.
                double linearDrop=Math.min(.2,2*power/mass);
                double spinDrop=Math.min(.016,4*power/Math.max(1,body.tensor().transform(new Vector3d(angular)).length())*angular.length());
                if(vel.length()<=linearDrop)vel.zero();else vel.normalize(vel.length()-linearDrop);
                if(angular.length()<=spinDrop)angular.zero();else angular.normalize(angular.length()-spinDrop);
            } else {
                var force=bounded(v(thrust),1).mul(Math.min(power,mass*.12));
                double oldSpeed=vel.length();
                vel.add(q0.transform(new Vector3d(force)).div(mass));
                bounded(vel,Math.max(top,oldSpeed));
                // Main thrust is applied at the core. An asymmetric build acquires real torque.
                if(equipment==null)moment.set(body.center()).negate().cross(force).add(bounded(v(torque),1).mul(power));
                else moment.set(bounded(v(torque),1)).mul((2+1.6*tier)*4*equipment.response(torque,6));
                var alpha=body.inverse().transform(new Vector3d(moment));
                bounded(alpha,.009);
                bounded(alpha.add(angular),.1).sub(angular);
                body.tensor().transform(alpha,moment);
            }
        }
        if(vel.lengthSquared()<1e-18 && angular.lengthSquared()<1e-18 && moment.lengthSquared()<1e-18) {
            stop();return origin;
        }
        var integrated=advance(body,q0,angular,moment);
        // Include the exact quantized orientation that will be stored, even at grazing contacts.
        var pose=integrated==q0?attitude:new Quaternionf(integrated).normalize();
        var q1=rotation(pose);
        var end=new Vector3d(start).add(vel);
        double fraction=sweep(level,view,q0,q1,start,end);
        if(fraction<1){
            // Inelastic contact. Do not push, damage, move blocks, or force-load the next chunk.
            stop();
            if(fraction<=1e-5)return origin;
            double t=fraction-1e-5;
            var stopped=new Quaterniond(q0).slerp(q1,t).normalize();
            var pos=core(new Vector3d(start).lerp(end,t),stopped);
            var contactPose=new Quaternionf(stopped).normalize();
            if(!free(level,view,pos,contactPose))return origin;
            attitude.set(contactPose);
            return pos;
        }
        velocity=vec(vel);
        spin.set(bounded(angular,.1));
        attitude.set(pose);
        return core(end,q1);
    }

    private void stop(){velocity=Vec3.ZERO;spin.zero();}

    private double sweep(ServerLevel level,Entity view,Quaterniond q0,Quaterniond q1,Vector3d from,Vector3d to) {
        return sweep(level,view,q0,q1,from,to,body.center(),radius,false);
    }

    private double sweep(ServerLevel level,Entity view,Quaterniond q0,Quaterniond q1,Vector3d from,Vector3d to,
                         Vector3d pivot,double radius,boolean navigation) {
        var first=shell.transformed(q0,q0.transform(new Vector3d(pivot)).negate().add(from));
        var last=shell.transformed(q1,q1.transform(new Vector3d(pivot)).negate().add(to));
        var area=aabb(first.union(last)).inflate(Sweep.deviation(q0,q1,radius));
        int status=sections(level,area,navigation);
        if(status<0 || ExternalHulls.blocked(level,area))return 0;

        // No SAT allocations over empty space. Ordinary obstacles share one set of cached axes.
        Sweep fixed=null;
        if(status>0){
            var test=new Sweep(q0,q1,from,to,pivot,radius);
            fixed=test;
            var terrain=navigation ? new AABB(area.minX,area.minY,area.minZ,area.maxX,
                    Math.min(area.maxY,level.getMaxBuildHeight()),area.maxZ) : area;
            for(var shape:level.getBlockCollisions(null,terrain)){
                shape.forAllBoxes((x0,y0,z0,x1,y1,z1)->test.visit(tree,Box.of(x0,y0,z0,x1,y1,z1)));
                if(test.safe<=0)return 0;
            }
            if(level.containsAnyLiquid(terrain))for(var block:BlockPos.betweenClosed(
                    BlockPos.containing(terrain.minX,terrain.minY,terrain.minZ),
                    BlockPos.containing(terrain.maxX,Math.nextDown(terrain.maxY),terrain.maxZ))){
                if(level.getFluidState(block).isEmpty())continue;
                test.visit(tree,new Box(block.getX()+.5,block.getY()+.5,block.getZ()+.5,.5,.5,.5));
                if(test.safe<=0)return 0;
            }
        }
        if(cn.minerealms.ImmersiveAstra.belt.asteroid.Asteroids.intersects(level,area)){
            if(fixed==null)fixed=new Sweep(q0,q1,from,to,pivot,radius);
            var test=fixed;
            cn.minerealms.ImmersiveAstra.belt.asteroid.Asteroids.visit(level,area,
                b->{test.visit(tree,box(b));return test.safe<=0;});
            if(test.safe<=0)return 0;
        }
        double safe=1;
        // Include remote origins of tilted 15^3 vessels even when their tips enter a different section.
        var obstacles=new ArrayList<>(level.getEntities(view,area.inflate(15),e->!e.isRemoved()&&!e.isSpectator()
                && (view==null || !view.hasPassenger(e))));
        // Players and projections can cross section boundaries in the same tick as a burn.
        // The chunk entity index can still be hidden while a ticket is being promoted.
        for(var player:level.players()){
            if(player!=view&&!player.isSpectator()&&!player.isRemoved()&&(view==null||!view.hasPassenger(player))
                    &&player.getBoundingBox().intersects(area)&&!obstacles.contains(player))obstacles.add(player);
        }
        VesselView.nearby(level,area,view,obstacles);
        for(var other:obstacles){
            var target=Vessels.body(other);
            if(target!=null && target!=this){
                if(target.tree==null || !valid(target.attitude))return 0;
                if(!target.bounds(other.position(),target.attitude).intersects(area))continue;
                // Express both endpoints in the other body's local basis, retaining all 15 SAT axes.
                var inv=rotation(target.attitude).conjugate();
                var otherPos=v(other.position());
                var moving=new Sweep(new Quaterniond(inv).mul(q0),new Quaterniond(inv).mul(q1),
                        inv.transform(new Vector3d(from).sub(otherPos)),inv.transform(new Vector3d(to).sub(otherPos)),
                        pivot,radius);
                for(var piece:target.parts){
                    moving.visit(tree,piece);
                    if(moving.safe<=0)return 0;
                }
                safe=Math.min(safe,moving.safe);
            } else if(other.getBoundingBox().intersects(area) && (other instanceof LivingEntity ||
                    other.isPickable() || other.canBeCollidedWith() || other.isVehicle())){
                if(fixed==null)fixed=new Sweep(q0,q1,from,to,pivot,radius);
                fixed.visit(tree,box(other.getBoundingBox()));
                if(fixed.safe<=0)return 0;
            }
        }
        return fixed==null?safe:Math.min(safe,fixed.safe);
    }

    // -1 = forbidden/unloaded, 0 = known air, 1 = run voxel checks.
    private static int sections(ServerLevel l,AABB a,boolean navigation){
        var border=l.getWorldBorder();
        if(a.minX<border.getMinX() || a.maxX>border.getMaxX() || a.minZ<border.getMinZ()
                || a.maxZ>border.getMaxZ() || a.minY<l.getMinBuildHeight()
                || !navigation&&a.maxY>l.getMaxBuildHeight())return -1;
        var chunks=l.getChunkSource();
        int x0=(int)Math.floor(a.minX-1)>>4,x1=(int)Math.floor(a.maxX+1)>>4;
        int z0=(int)Math.floor(a.minZ-1)>>4,z1=(int)Math.floor(a.maxZ+1)>>4;
        int y0=Math.max(0,l.getSectionIndex((int)Math.floor(a.minY-1)));
        int y1=l.getSectionIndex((int)Math.floor(Math.min(a.maxY+1,l.getMaxBuildHeight()-1)));
        int result=0;
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++){
            var chunk=chunks.getChunkNow(x,z);
            if(chunk==null)return -1;
            if(result==1)continue;
            var sections=chunk.getSections();
            for(int y=y0;y<=y1&&y<sections.length;y++)if(!sections[y].hasOnlyAir()){result=1;break;}
        }
        return result;
    }
}
