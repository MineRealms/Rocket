package cn.minerealms.ImmersiveAstra.launch.physics;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorMeshSolids;
import cn.minerealms.ImmersiveAstra.launch.LaunchMeshes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Per-component broad phase. Enclosing bounds select candidates; SAT resolves fitted solids. */
@Mod.EventBusSubscriber(modid=ExampleMod.MODID)
public final class LaunchCollisions {
    public record Key(UUID entity,String part) {}
    private record Pose(Vec3 position,Quaternionf rotation,Vec3 scale) {
        Vec3 world(Vec3 local) {
            Vector3f v=rotation.transform(new Vector3f((float)(local.x*scale.x),(float)(local.y*scale.y),(float)(local.z*scale.z)));
            return position.add(v.x,v.y,v.z);
        }
        Vec3 local(Vec3 world) {
            Vec3 d=world.subtract(position);
            Vector3f v=new Quaternionf(rotation).conjugate().transform(new Vector3f((float)d.x,(float)d.y,(float)d.z));
            return new Vec3(v.x/scale.x,v.y/scale.y,v.z/scale.z);
        }
    }
    private record Body(Entity entity,Pose pose,List<SweptBox.Box> boxes,AABB bounds,
                        List<AABB> cutouts,boolean clipped) {}
    private static final Map<Level,Map<Key,Body>> WORLDS=Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<Key> IGNORED_BODY=new ThreadLocal<>();
    private LaunchCollisions() {}

    private static Map<Key,Body> world(Level level) {
        synchronized(WORLDS) { return WORLDS.computeIfAbsent(level,k->new ConcurrentHashMap<>()); }
    }
    public static void update(Entity entity,String part,Vec3 origin,Quaternionf orientation,Vec3 scale) {
        update(entity, part, origin, orientation, scale, List.of());
    }

    public static void update(Entity entity,String part,Vec3 origin,Quaternionf orientation,Vec3 scale,List<AABB> cutouts) {
        Key key=new Key(entity.getUUID(),part);
        Pose pose=new Pose(origin,new Quaternionf(orientation),scale);
        Map<Key,Body> index=world(entity.level());
        Body prior=index.get(key);
        if(prior!=null&&prior.pose.equals(pose)&&prior.cutouts.equals(cutouts)) return;
        List<LaunchMeshes.LocalBox> fit=LaunchMeshes.boxes(entity.level(),part);
        if(fit.isEmpty()) { index.remove(key); return; }
        SweptBox.V x=axis(orientation,1,0,0),y=axis(orientation,0,1,0),z=axis(orientation,0,0,1);
        List<SweptBox.Box> boxes=new ArrayList<>(fit.size());
        var localCuts = HatchClearance.local(cutouts, origin, orientation, scale);
        boolean clipped = false;
        for (var local : fit) {
            if (!localCuts.isEmpty()) {
                Vec3 center = vec(local.center()), half = vec(local.half());
                var bounds = new AABB(center.subtract(half), center.add(half));
                var remainder = HatchClearance.subtract(bounds, localCuts);
                if (remainder.size() != 1 || !remainder.get(0).equals(bounds)) {
                    clipped = true;
                    for (var piece : remainder) {
                        Vec3 size = new Vec3(piece.getXsize(), piece.getYsize(), piece.getZsize());
                        boxes.add(solid(pose, piece.getCenter(), v(size.scale(.5)), x, y, z, key));
                    }
                    continue;
                }
            }
            boxes.add(solid(pose, vec(local.center()), local.half(), x, y, z, key));
        }
        if (boxes.isEmpty()) { index.remove(key); return; }
        double minX=Double.POSITIVE_INFINITY,minY=minX,minZ=minX,maxX=-minX,maxY=-minX,maxZ=-minX;
        for (var box : boxes) {
            var c = box.center();
            double rx=box.radius(new SweptBox.V(1,0,0)),ry=box.radius(new SweptBox.V(0,1,0)),rz=box.radius(new SweptBox.V(0,0,1));
            minX=Math.min(minX,c.x()-rx);minY=Math.min(minY,c.y()-ry);minZ=Math.min(minZ,c.z()-rz);
            maxX=Math.max(maxX,c.x()+rx);maxY=Math.max(maxY,c.y()+ry);maxZ=Math.max(maxZ,c.z()+rz);
        }
        Body next = new Body(entity, pose, List.copyOf(boxes), new AABB(minX,minY,minZ,maxX,maxY,maxZ), cutouts, clipped);
        index.put(key,next);
        // Clipping can change the number and ordering of boxes. Only sweep corresponding solids.
        if(prior!=null&&entity.tickCount>1&&!prior.clipped&&!next.clipped)moveContacts(key,prior,next);
    }
    private static SweptBox.Box solid(Pose pose, Vec3 center, SweptBox.V half, SweptBox.V x,
                                      SweptBox.V y, SweptBox.V z, Key key) {
        return new SweptBox.Box(v(pose.world(center)),
                new SweptBox.V(half.x()*pose.scale.x, half.y()*pose.scale.y, half.z()*pose.scale.z), x, y, z, key);
    }

    public static void retain(Entity entity,Set<String> active) {
        world(entity.level()).keySet().removeIf(k->k.entity.equals(entity.getUUID())&&!active.contains(k.part));
    }
    public static void remove(Entity entity) {
        world(entity.level()).keySet().removeIf(k->k.entity.equals(entity.getUUID()));
    }
    public static Vec3 constrain(Entity entity,Vec3 desired,AABB bounds,Level level) {
        if(entity==null||entity.isPassenger()||!finite(desired)) return desired;
        // Vanilla tests a step by lifting first, then moving over the tread.
        // A diagonal sweep into the riser would discard that horizontal motion.
        if(desired.y>0&&(desired.x!=0||desired.z!=0)) {
            Vec3 upward=new Vec3(0,desired.y,0);
            var rise=motion(entity,upward,bounds,level);
            if(rise!=null)upward=vec(rise.delta());
            Vec3 horizontal=new Vec3(desired.x,0,desired.z);
            var across=motion(entity,horizontal,bounds.move(upward),level);
            return upward.add(across==null?horizontal:vec(across.delta()));
        }
        var result=motion(entity,desired,bounds,level);
        return result==null?desired:vec(result.delta());
    }
    public static boolean clearSpace(Level level,Entity entity,AABB bounds) {
        var half=new SweptBox.V(bounds.getXsize()/2,bounds.getYsize()/2,bounds.getZsize()/2);
        var stationSolids = new ArrayList<SweptBox.Obstacle>();
        ElevatorMeshSolids.collect(level, bounds, stationSolids);
        for (var shape : stationSolids) if (shape.penetration(v(bounds.getCenter()), half) != null) return false;
        for(Body body:world(level).values()) {
            if(body.entity==entity||body.entity.isRemoved()||!body.bounds.intersects(bounds))continue;
            for(var box:body.boxes)if(SweptBox.penetration(v(bounds.getCenter()),half,box)!=null)return false;
        }
        return true;
    }
    public static boolean supported(Level level,Entity entity,Vec3 feet,double drop) {
        AABB area=new AABB(feet,feet.add(0,-drop,0)).inflate(.01);
        var stationSolids = new ArrayList<SweptBox.Obstacle>();
        ElevatorMeshSolids.collect(level, area, stationSolids);
        for (var shape : stationSolids) {
            var hit = shape.sweep(v(feet.add(0,.001,0)), new SweptBox.V(.001,.001,.001), new SweptBox.V(0,-drop-.001,0));
            if (hit != null && hit.normal().y() > .55) return true;
        }
        for(Body body:world(level).values()) {
            if(body.entity==entity||body.entity.isRemoved()||!body.bounds.intersects(area))continue;
            for(var box:body.boxes) {
                var hit=SweptBox.sweep(v(feet.add(0,.001,0)),new SweptBox.V(.001,.001,.001),new SweptBox.V(0,-drop-.001,0),box);
                if(hit!=null&&hit.normal().y()>.55)return true;
            }
        }
        return false;
    }
    private static SweptBox.Motion motion(Entity entity,Vec3 desired,AABB bounds,Level level) {
        AABB swept=bounds.expandTowards(desired).inflate(.001);
        List<SweptBox.Obstacle> candidates=new ArrayList<>();
        ElevatorMeshSolids.collect(level, swept, candidates);
        for(var entry:world(level).entrySet()) {
            Body body=entry.getValue();
            if(body.entity==entity||body.entity.isRemoved()||entry.getKey().equals(IGNORED_BODY.get())
                    ||!body.bounds.intersects(swept)) continue;
            for(var box:body.boxes) {
                double rx=box.radius(new SweptBox.V(1,0,0)),ry=box.radius(new SweptBox.V(0,1,0)),rz=box.radius(new SweptBox.V(0,0,1));
                var c=box.center();
                if(c.x()+rx>=swept.minX&&c.x()-rx<=swept.maxX&&c.y()+ry>=swept.minY&&c.y()-ry<=swept.maxY&&c.z()+rz>=swept.minZ&&c.z()-rz<=swept.maxZ)
                    candidates.add(box);
            }
        }
        if(candidates.isEmpty()) return null;
        return SweptBox.clip(v(bounds.getCenter()),new SweptBox.V(bounds.getXsize()/2,bounds.getYsize()/2,bounds.getZsize()/2),v(desired),candidates);
    }
    private static void moveContacts(Key key,Body previous,Body next) {
        AABB area=previous.bounds.minmax(next.bounds).inflate(.4);
        if(previous.pose.position.distanceToSqr(next.pose.position)>64*64)return;
        double angle=2*Math.acos(Math.min(1,Math.abs(previous.pose.rotation.dot(next.pose.rotation))));
        int steps=Math.max(1,Math.min(32,(int)Math.ceil(angle*previous.bounds.getSize()/.2)));
        for(LivingEntity rider:next.entity.level().getEntitiesOfClass(LivingEntity.class,area,e->!e.isPassenger()&&!e.isSpectator())) {
            AABB bounds=rider.getBoundingBox();
            var half=new SweptBox.V(bounds.getXsize()/2,bounds.getYsize()/2,bounds.getZsize()/2);
            boolean standing=false;
            if(rider.getDeltaMovement().y<=.12)for(var box:previous.boxes) {
                var hit=SweptBox.sweep(v(bounds.getCenter()),half,new SweptBox.V(0,-.12,0),box);
                if(hit!=null&&hit.normal().y()>.55){standing=true;break;}
            }
            if(standing) {
                Vec3 target=next.pose.world(previous.pose.local(rider.position()));
                Vec3 delta=target.subtract(rider.position());
                if(delta.lengthSqr()<=64*64) {
                    moveContact(key,rider,delta);rider.fallDistance=0;rider.setOnGround(true);
                    if(delta.y>0)rider.setDeltaMovement(rider.getDeltaMovement().multiply(1,0,1));
                }
                continue;
            }
            // Only resolve penetration introduced by this component's motion. Teleported
            // players already inside an existing hull can still move toward an exit.
            boolean alreadyInside=false;
            for(var old:previous.boxes)if(SweptBox.penetration(v(bounds.getCenter()),half,old)!=null){alreadyInside=true;break;}
            if(alreadyInside)continue;
            // Relative sweeps catch a thin component crossing a stationary player
            // completely within a tick. Substeps bound the angular approximation.
            for(int step=0;step<steps;step++) {
                float from=(float)step/steps,to=(float)(step+1)/steps;
                Quaternionf before=new Quaternionf(previous.pose.rotation).slerp(next.pose.rotation,from);
                Quaternionf after=new Quaternionf(previous.pose.rotation).slerp(next.pose.rotation,to);
                for(int i=0;i<previous.boxes.size();i++) {
                    SweptBox.Box a=between(previous.boxes.get(i),next.boxes.get(i),from,before,key);
                    SweptBox.Box b=between(previous.boxes.get(i),next.boxes.get(i),to,after,key);
                    SweptBox.V travel=b.center().sub(a.center());
                    var hit=SweptBox.sweep(v(rider.getBoundingBox().getCenter()),half,travel.mul(-1),a);
                    if(hit!=null) {
                        double amount=travel.dot(hit.normal())*(1-hit.time());
                        if(amount>0)moveContact(key,rider,vec(hit.normal().mul(amount+1e-5)));
                    }
                    var overlap=SweptBox.penetration(v(rider.getBoundingBox().getCenter()),half,b);
                    if(overlap!=null&&overlap.lengthSquared()<16)moveContact(key,rider,vec(overlap));
                }
            }
            for(int iteration=0;iteration<3;iteration++) {
                Vec3 push=null;bounds=rider.getBoundingBox();
                for(var box:next.boxes) {
                    var correction=SweptBox.penetration(v(bounds.getCenter()),half,box);
                    if(correction!=null){push=vec(correction);break;}
                }
                if(push==null||push.lengthSqr()>16)break;
                moveContact(key,rider,push);
            }
        }
    }
    private static SweptBox.Box between(SweptBox.Box a,SweptBox.Box b,float t,Quaternionf q,Key owner) {
        return new SweptBox.Box(a.center().mul(1-t).add(b.center().mul(t)),a.half().mul(1-t).add(b.half().mul(t)),axis(q,1,0,0),axis(q,0,1,0),axis(q,0,0,1),owner);
    }
    private static void moveContact(Key key,LivingEntity rider,Vec3 delta) {
        Key old=IGNORED_BODY.get();IGNORED_BODY.set(key);
        try { rider.move(MoverType.SELF,delta); } finally { if(old==null)IGNORED_BODY.remove();else IGNORED_BODY.set(old); }
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event) { remove(event.getEntity()); }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) { synchronized(WORLDS) { WORLDS.remove(event.getLevel()); } }
    private static boolean finite(Vec3 v) { return Double.isFinite(v.x)&&Double.isFinite(v.y)&&Double.isFinite(v.z); }
    private static SweptBox.V axis(Quaternionf q,float x,float y,float z) { var v=q.transform(new Vector3f(x,y,z));return new SweptBox.V(v.x,v.y,v.z); }
    private static SweptBox.V v(Vec3 v) { return new SweptBox.V(v.x,v.y,v.z); }
    private static Vec3 vec(SweptBox.V v) { return new Vec3(v.x(),v.y(),v.z()); }
}
