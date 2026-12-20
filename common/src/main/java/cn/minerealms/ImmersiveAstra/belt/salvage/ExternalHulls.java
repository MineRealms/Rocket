package cn.minerealms.ImmersiveAstra.belt.salvage;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.AABB;

import java.lang.invoke.MethodHandles;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.List;

import static java.lang.invoke.MethodType.methodType;

/**
 * Read-only conservative overlap guard. Call on the server thread ONCE per operation
 * or swept body (not per block). The input is an absolute world AABB, not plot space.
 * No class from an optional mod is linked when that mod is absent.
 */
public final class ExternalHulls {
    private ExternalHulls() {}
    @FunctionalInterface private interface Probe { boolean test(ServerLevel l,AABB box) throws Throwable; }
    private static final Probe PROBE=bind();
    private static boolean warned;
    private static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName(name,false,ExternalHulls.class.getClassLoader());
    }
    private static boolean unavailable(Throwable err) {
        if(err instanceof VirtualMachineError fatal)throw fatal;
        if(err instanceof Error error&&!(err instanceof LinkageError)&&!(err instanceof AssertionError))throw error;
        if(!warned) {
            warned=true;
            com.mojang.logging.LogUtils.getLogger().warn(
                    "External vessel collision API unavailable. Rejecting affected hull operations to protect other players.",err);
        }
        return true;
    }
    private static Probe bind() {
        try {
            Probe vs=SalvagePlatform.loaded("valkyrienskies") ? vs() : null;
            Probe sable=SalvagePlatform.loaded("sable") ? sable() : null;
            Probe create=SalvagePlatform.loaded("create") ? create() : null;
            if(vs==null && sable==null && create==null)return null;
            return (l,b)->vs!=null && vs.test(l,b) || sable!=null && sable.test(l,b)
                    || create!=null && create.test(l,b);
        } catch(Throwable err) {
            unavailable(err);
            return (l,b)->true;
        }
    }
    public static boolean blocked(ServerLevel l,AABB box) {
        if(PROBE==null)return false;
        // Contact at a shared face is legal. The motion solver pads its sweep by 1e-5.
        // Keep that numerical padding out of foreign physics queries, so a craft can reverse.
        try {return PROBE.test(l,box.deflate(2e-5));}
        catch(Throwable err){return unavailable(err);}
    }

    // In both APIs the two ints mean CHUNKS, not blocks. Cover the half-open sweep,
    // including negative coordinates and internal chunks on a multi-chunk sweep.
    private static boolean reserved(Object owner,java.lang.invoke.MethodHandle check,AABB box) throws Throwable {
        if(!(box.minX>=-30000000 && box.maxX<=30000000 && box.minX<box.maxX
                && box.minZ>=-30000000 && box.maxZ<=30000000 && box.minZ<box.maxZ))return true;
        int x0=(int)Math.floor(box.minX)>>4,x1=(int)Math.floor(Math.nextDown(box.maxX))>>4;
        int z0=(int)Math.floor(box.minZ)>>4,z1=(int)Math.floor(Math.nextDown(box.maxZ))>>4;
        if((long)(x1-x0+1)*(z1-z0+1)>4096)return true;
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++)
            if((boolean)check.invoke(owner,x,z))return true;
        return false;
    }
    private static Probe vs() throws ReflectiveOperationException {
        var lookup=MethodHandles.publicLookup();
        var api=type("org.valkyrienskies.mod.common.VSGameUtilsKt");
        var storage=lookup.findStatic(api,"isChunkInShipyard",methodType(boolean.class,Level.class,int.class,int.class));
        var nearby=lookup.findStatic(api,"getShipsIntersecting",methodType(Iterable.class,Level.class,AABB.class));
        return (l,box)->reserved(l,storage,box) || ((Iterable<?>)nearby.invoke(l,box)).iterator().hasNext();
    }
    private static Probe sable() throws ReflectiveOperationException {
        var lookup=MethodHandles.publicLookup();
        var api=type("dev.ryanhcode.sable.api.sublevel.SubLevelContainer");
        var read=type("dev.ryanhcode.sable.companion.math.BoundingBox3dc");
        var boxType=type("dev.ryanhcode.sable.companion.math.BoundingBox3d");
        var container=lookup.findStatic(api,"getContainer",methodType(api,Level.class));
        var storage=lookup.findVirtual(api,"inBounds",methodType(boolean.class,int.class,int.class));
        var convert=lookup.findConstructor(boxType,methodType(void.class,AABB.class));
        var nearby=lookup.findVirtual(api,"queryIntersecting",methodType(Iterable.class,read));
        var all=lookup.findVirtual(api,"getAllSubLevels",methodType(List.class));
        return (l,box)->{
            Object plots=container.invoke(l);
            if(plots==null)throw new IllegalStateException("Sable container not ready in "+l.dimension());
            if(reserved(plots,storage,box))return true;
            var levels=(List<?>)all.invoke(plots);
            if(levels.isEmpty())return false;
            if(((Iterable<?>)nearby.invoke(plots,convert.invoke(box))).iterator().hasNext())return true;
            return SablePose.overlaps(levels,box);
        };
    }
    // The assembly API can return before the first physics step updates the global AABB.
    // Transform a private box from the plot's inclusive block bounds. Never tick or edit Sable.
    private static final class SablePose {
        private static final java.lang.invoke.MethodHandle plot,local,asBox,pose,convert,transform,hit;
        static {
            try{
                var lookup=MethodHandles.publicLookup();
                var body=type("dev.ryanhcode.sable.sublevel.SubLevel");
                var volume=type("dev.ryanhcode.sable.sublevel.plot.LevelPlot");
                String math="dev.ryanhcode.sable.companion.math.";
                var grid=type(math+"BoundingBox3ic");
                var bound=type(math+"BoundingBox3d");
                plot=lookup.findVirtual(body,"getPlot",methodType(volume));
                local=lookup.findVirtual(volume,"getBoundingBox",methodType(grid));
                asBox=lookup.findVirtual(grid,"toAABB",methodType(AABB.class));
                pose=lookup.findVirtual(body,"logicalPose",methodType(type(math+"Pose3d")));
                convert=lookup.findConstructor(bound,methodType(void.class,AABB.class));
                transform=lookup.findVirtual(bound,"transform",methodType(bound,type(math+"Pose3dc")));
                hit=lookup.findVirtual(type(math+"BoundingBox3dc"),"intersects",methodType(boolean.class,AABB.class));
            }catch(ReflectiveOperationException e){throw new ExceptionInInitializerError(e);}
        }
        static boolean overlaps(List<?> levels,AABB box) throws Throwable{
            for(var body:levels){
                var extent=local.invoke(plot.invoke(body));
                if(extent==null)continue;
                var projected=transform.invoke(convert.invoke(asBox.invoke(extent)),pose.invoke(body));
                if((boolean)hit.invoke(projected,box))return true;
            }
            return false;
        }
    }
    private static Probe create() throws ReflectiveOperationException {
        var lookup=MethodHandles.publicLookup();
        var api=type("com.simibubi.create.content.contraptions.ContraptionHandler");
        var kind=type("com.simibubi.create.content.contraptions.AbstractContraptionEntity").asSubclass(Entity.class);
        var attached=type("net.createmod.catnip.data.WorldAttached");
        var tracked=lookup.findStaticGetter(api,"loadedContraptions",attached);
        var byWorld=lookup.findVirtual(attached,"get",methodType(Object.class,LevelAccessor.class));
        return (l,box)->{
            // Local section query alone misses large trains whose origin is in another section.
            var map=(Map<?,?>)byWorld.invoke(tracked.invoke(),l);
            for(Object value:map.values()){
                var entity=kind.cast(((WeakReference<?>)value).get());
                if(entity!=null && !entity.isRemoved() && entity.level()==l
                        && entity.getBoundingBox().intersects(box))return true;
            }
            // An entity can spawn before Create installs its weak reference in the next handler tick.
            return !l.getEntities((Entity)null,box,kind::isInstance).isEmpty();
        };
    }
}
