package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyardTier;
import cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels;
import cn.minerealms.ImmersiveAstra.core.celestial.CelestialView;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.function.Predicate;

/** Two disjoint local flight paths. No interpolated coordinate ever crosses intervening regions. */
public final class FerryFlight {
    public static final int DURATION=1200, CROSS=DURATION/2;
    public static final int APEX_Y=6000;
    private FerryFlight() {}

    public static void light(CompoundTag tag,CelestialView view) {
        var light=view.light();
        var sun=light.starDirection();
        var parent=view.localBody().normalize();
        tag.putDouble("SolarX",sun.getX());tag.putDouble("SolarY",sun.getY());tag.putDouble("SolarZ",sun.getZ());
        tag.putDouble("SolarBrightness",(.34+.66*(1-Math.exp(-2*Math.pow(light.irradiance()/1361,.29))))*Math.sqrt(light.visibleFraction()));
        tag.putDouble("StarRadiusRad",light.starAngularRadius());
        tag.putDouble("StarVisible",light.visibleFraction());
        tag.putDouble("ParentRadiusRad",light.bodyAngularRadius());
        tag.putDouble("ParentDirX",parent.getX());tag.putDouble("ParentDirY",parent.getY());tag.putDouble("ParentDirZ",parent.getZ());
    }

    public static int duration(String origin,String destination) {
        return cn.minerealms.ImmersiveAstra.core.celestial.TransitPlan.duration(origin,destination,0);
    }
    private static double smooth(double x) {
        double u=Math.min(1,Math.max(0,x));
        return u*u*u*(10+u*(-15+6*u));
    }
    public static double progress(double tick,int duration) {
        int margin=Math.min(200,duration/5);
        return smooth((tick-margin)/(duration-2*margin));
    }
    // Two station-local coordinate frames, joined by a pure translation at the apex.
    public static Vec3 position(Vec3 port,double tick,int duration,boolean inbound) {
        double age=Math.max(0,Math.min(duration,tick));
        double t=Math.min(age,duration-age)*Math.max(1,900d/duration);
        double rise=58*smooth(t/154)+(APEX_Y-port.y-58)*smooth((t-104)/306);
        double coast=Math.max(0,(t-290)/(Math.max(450,duration*.5)-290));
        double forward=14*coast*coast;
        return port.add(0,rise,(inbound?-1:1)*forward);
    }
    public static double elevation(double tick) {
        return position(Vec3.ZERO,tick,DURATION,tick>CROSS).y;
    }
    public static double throttle(double tick,int duration) {
        double t=Math.min(tick,duration-tick)*Math.max(1,900d/duration);
        double burn=smooth((t-30)/120)*(1-smooth((t-265)/150));
        return .055+.73*burn+.11*(1-smooth(t/80));
    }
    public static float pitch(double tick,int duration) {
        double t=Math.min(tick,duration-tick)*Math.max(1,900d/duration);
        double pitch=27*smooth((t-34)/138)*(1-smooth((t-247)/165));
        return (float)(tick<duration*.5?-pitch:pitch);
    }

    static boolean served(ServerLevel level,OrbitalFreight.Endpoint from,OrbitalFreight.Endpoint to) {
        if(from.id().equals(to.id()) || from.lift() && to.lift())return false;
        if(from.lift() || to.lift())return from.orbitingEarth() && to.orbitingEarth();
        // A station-owned ferry operates both outbound and return services. The two P1 locks
        // serialize bookings in both directions, even if both ends own a shuttle.
        return OrbitalVessels.available(level,from.id(),OrbitalShipyardTier.Hull.SHUTTLE)!=null
                || OrbitalVessels.available(level,to.id(),OrbitalShipyardTier.Hull.SHUTTLE)!=null;
    }

    static Vec3 berth(ServerLevel level,BlockPos gate) {
        return berth(level,gate,port -> true);
    }

    static Vec3 berth(ServerLevel level,BlockPos gate,Predicate<Vec3> available) {
        // Keep the cabin entirely outside the enclosed waiting room.
        for(int rise:new int[]{4,10,17,26})for(int[] d:OFFSETS) {
            var at=gate.offset(d[0],rise,d[1]);
            var port=Vec3.atBottomCenterOf(at);
            if(laneClear(level,port) && available.test(port))return port;
        }
        return null;
    }
    private static final int[][] OFFSETS={{-13,0},{13,0},{0,-13},{0,13},{-9,9},{9,-9},{0,0}};

    static AABB hull(Vec3 feet) {
        return new AABB(feet.x-3,feet.y-.5,feet.z-4.25,feet.x+3,feet.y+2.8,feet.z+4.25);
    }

    static AABB lane(ServerLevel level,Vec3 port) {
        return hull(port).expandTowards(0,Math.max(0,level.getMaxBuildHeight()-port.y),0);
    }
    static boolean laneClear(ServerLevel level,Vec3 port) {
        return clear(level,lane(level,port));
    }
    static boolean clear(ServerLevel level,AABB volume) {
        var border=level.getWorldBorder();
        if (volume.minY<level.getMinBuildHeight() || volume.maxY>APEX_Y+4
                || volume.minX<border.getMinX() || volume.maxX>border.getMaxX()
                || volume.minZ<border.getMinZ() || volume.maxZ>border.getMaxZ()) return false;
        // Clip block checks to build height. Entity checks still cover the entire sweep.
        int ceiling=level.getMaxBuildHeight();
        var min=BlockPos.containing(volume.minX,Math.min(ceiling-1,volume.minY),volume.minZ);
        var max=BlockPos.containing(volume.maxX,Math.min(ceiling-1,volume.maxY),volume.maxZ);
        if (!level.hasChunksAt(min,max)) return false;
        if (volume.minY>=ceiling) return true;
        var clipped=new AABB(volume.minX,volume.minY,volume.minZ,volume.maxX,Math.min(ceiling,volume.maxY),volume.maxZ);
        return !level.getBlockCollisions(null,clipped).iterator().hasNext() && !level.containsAnyLiquid(clipped);
    }
}
