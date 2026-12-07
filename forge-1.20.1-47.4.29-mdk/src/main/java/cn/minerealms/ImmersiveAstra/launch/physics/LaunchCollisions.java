package cn.minerealms.ImmersiveAstra.launch.physics;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.launch.LaunchMeshes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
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
    private record Body(Entity entity,Pose pose,List<SweptBox.Box> boxes,AABB bounds) {}
    private record Support(Key key,Vec3 local,Vec3 world) {}
    private static final Map<Level,Map<Key,Body>> WORLDS=Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Entity,Support> SUPPORT=Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<UUID> IGNORED=new ThreadLocal<>();
    private LaunchCollisions() {}

    private static Map<Key,Body> world(Level level) {
        synchronized(WORLDS) { return WORLDS.computeIfAbsent(level,k->new ConcurrentHashMap<>()); }
    }
    public static void update(Entity entity,String part,Vec3 origin,Quaternionf orientation,Vec3 scale) {
        Key key=new Key(entity.getUUID(),part);
        Pose pose=new Pose(origin,new Quaternionf(orientation),scale);
        Map<Key,Body> index=world(entity.level());
        Body prior=index.get(key);
        if(prior!=null&&prior.pose.equals(pose)) return;
        List<LaunchMeshes.LocalBox> fit=LaunchMeshes.boxes(entity.level(),part);
        if(fit.isEmpty()) { index.remove(key); return; }
        SweptBox.V x=axis(orientation,1,0,0),y=axis(orientation,0,1,0),z=axis(orientation,0,0,1);
        List<SweptBox.Box> boxes=new ArrayList<>(fit.size());
        double minX=Double.POSITIVE_INFINITY,minY=minX,minZ=minX,maxX=-minX,maxY=-minX,maxZ=-minX;
        for(var local:fit) {
            Vec3 c=pose.world(vec(local.center()));
            var half=local.half();
            var box=new SweptBox.Box(v(c),new SweptBox.V(half.x()*scale.x,half.y()*scale.y,half.z()*scale.z),x,y,z,key);
            boxes.add(box);
            double rx=box.radius(new SweptBox.V(1,0,0)),ry=box.radius(new SweptBox.V(0,1,0)),rz=box.radius(new SweptBox.V(0,0,1));
            minX=Math.min(minX,c.x-rx);minY=Math.min(minY,c.y-ry);minZ=Math.min(minZ,c.z-rz);
            maxX=Math.max(maxX,c.x+rx);maxY=Math.max(maxY,c.y+ry);maxZ=Math.max(maxZ,c.z+rz);
        }
        index.put(key,new Body(entity,pose,List.copyOf(boxes),new AABB(minX,minY,minZ,maxX,maxY,maxZ)));
    }
    public static void retain(Entity entity,Set<String> active) {
        world(entity.level()).keySet().removeIf(k->k.entity.equals(entity.getUUID())&&!active.contains(k.part));
    }
    public static void remove(Entity entity) {
        world(entity.level()).keySet().removeIf(k->k.entity.equals(entity.getUUID()));
    }
    public static Vec3 constrain(Entity entity,Vec3 desired,AABB bounds,Level level) {
        if(entity==null||entity.isPassenger()||!finite(desired)) return desired;
        var result=motion(entity,desired,bounds,level);
        return result==null?desired:vec(result.delta());
    }
    private static SweptBox.Motion motion(Entity entity,Vec3 desired,AABB bounds,Level level) {
        AABB swept=bounds.expandTowards(desired).inflate(.001);
        List<SweptBox.Box> candidates=new ArrayList<>();
        for(var entry:world(level).entrySet()) {
            Body body=entry.getValue();
            if(body.entity==entity||body.entity.isRemoved()||entry.getKey().entity.equals(IGNORED.get())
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
    public static void trackSupport(Entity entity) {
        SUPPORT.remove(entity);
        if(!(entity instanceof LivingEntity)||entity.isPassenger()||!entity.onGround())return;
        var result=motion(entity,new Vec3(0,-.04,0),entity.getBoundingBox(),entity.level());
        if(result!=null&&result.support()!=null) {
            Key key=(Key)result.support().owner();
            Body body=world(entity.level()).get(key);
            if(body!=null) {
                Vec3 foot=entity.position();
                SUPPORT.put(entity,new Support(key,body.pose.local(foot),foot));
            }
        }
    }
    public static void without(UUID owner,Runnable operation) {
        UUID prior=IGNORED.get();IGNORED.set(owner);
        try { operation.run(); } finally { if(prior==null)IGNORED.remove();else IGNORED.set(prior); }
    }
    @SubscribeEvent public static void carry(LivingEvent.LivingTickEvent event) {
        LivingEntity entity=event.getEntity();
        Support support=SUPPORT.remove(entity);
        if(support==null||entity.isPassenger()||entity.getDeltaMovement().y>.12) return;
        Body body=world(entity.level()).get(support.key);
        if(body==null||body.entity.isRemoved()||entity.position().distanceToSqr(support.world)>.16) return;
        Vec3 next=body.pose.world(support.local),delta=next.subtract(support.world);
        if(!finite(delta)||delta.lengthSqr()>16) return;
        if(delta.lengthSqr()>1e-12) without(body.entity.getUUID(),()->entity.move(MoverType.SELF,delta));
        entity.fallDistance=0;
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event) { remove(event.getEntity()); SUPPORT.remove(event.getEntity()); }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) { synchronized(WORLDS) { WORLDS.remove(event.getLevel()); } }
    private static boolean finite(Vec3 v) { return Double.isFinite(v.x)&&Double.isFinite(v.y)&&Double.isFinite(v.z); }
    private static SweptBox.V axis(Quaternionf q,float x,float y,float z) { var v=q.transform(new Vector3f(x,y,z));return new SweptBox.V(v.x,v.y,v.z); }
    private static SweptBox.V v(Vec3 v) { return new SweptBox.V(v.x,v.y,v.z); }
    private static Vec3 vec(SweptBox.V v) { return new Vec3(v.x(),v.y(),v.z()); }
}
