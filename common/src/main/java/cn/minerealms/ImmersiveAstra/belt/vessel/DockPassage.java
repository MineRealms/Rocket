package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.belt.salvage.SalvagePlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselLedger.Ship;

/** One physical aperture, in port or in free flight. Never carry samples across a handoff. */
final class DockPassage {
    static final double PLANE = -5.85;
    private record Sample(int tick, boolean inside, Vec3 local, Vec3 feet) {}
    private boolean docked;
    private ServerLevel exterior;
    private final Map<UUID, Sample> previous = new HashMap<>();

    void clear() { previous.clear(); exterior=null; }

    // A sprint can cross both the plane and the last cabin cell in a single tick.
    boolean leaving(ServerPlayer p, int tick){
        var last=previous.get(p.getUUID());
        return last!=null&&last.inside&&tick-last.tick==1;
    }

    // Exact cardinal transforms keep a player standing on a block face on that face.
    static Vec3 rotate(Vec3 v, Direction forward, boolean intoCabin) {
        int x = forward.getStepX() * (intoCabin ? -1 : 1);
        int z = forward.getStepZ();
        return new Vec3(v.x*z + v.z*x, v.y, v.z*z - v.x*x);
    }

    static boolean crossed(Vec3 from, Vec3 to, boolean inside) {
        if (from.distanceToSqr(to) > 9) return false;
        if (inside ? !(from.z > PLANE && to.z <= PLANE) : !(from.z < PLANE && to.z >= PLANE)) return false;
        var at = aperture(from,to);
        return Math.abs(at.x) <= 1.2 && at.y >= -1.501 && at.y < 1.5;
    }

    static Vec3 aperture(Vec3 from, Vec3 to) {
        return from.lerp(to, (PLANE - from.z) / (to.z - from.z));
    }

    void tick(ServerLevel inner, ServerLevel outside, Ship s, int tick) {
        if(exterior!=outside||docked!=VesselNavigation.locked(s))clear();
        docked=VesselNavigation.locked(s);
        exterior=outside;
        previous.values().removeIf(sample -> tick-sample.tick != 1);
        for (var p : List.copyOf(inner.players())) {
            if (p.distanceToSqr(Vec3.atCenterOf(s.plot)) < 121)
                sample(p, inner, outside, s, tick, true);
        }
        for (var p : List.copyOf(outside.players())) {
            if (p.distanceToSqr(s.origin) < 121)
                sample(p, inner, outside, s, tick, false);
        }
    }

    private void sample(ServerPlayer p, ServerLevel inner, ServerLevel outside, Ship s, int tick, boolean inside) {
        if (!p.isAlive() || p.isSpectator() || p.isPassenger() || !s.member(p.getUUID())) return;
        Vec3 center = Vec3.atCenterOf(s.plot);
        // The player stays upright in each dimension. Transform the body centre so a
        // rolled doorway keeps both head and feet inside it. Docked offsets stay exact.
        double half=p.getBbHeight()*.5;
        Vec3 local = inside ? p.position().subtract(center) : docked
                ? rotate(p.position().subtract(s.origin), s.forward, true)
                : s.view.localPoint(p.position().add(0,half,0)).subtract(0,half,0);
        if (Math.abs(local.z-PLANE)>3 || Math.abs(local.x)>3 || Math.abs(local.y)>3) return;
        var last = previous.put(p.getUUID(), new Sample(tick, inside, local, p.position()));
        if (last == null || last.tick != tick-1 || last.inside != inside || !crossed(last.local,local,inside)) return;
        ServerLevel dest = inside ? outside : inner;
        if(!inside&&!docked&&s.view.localVector(p.position().subtract(last.feet)).z<=1e-5)return;
        Vec3 feet = !inside ? center.add(local) : docked ? s.origin.add(rotate(local,s.forward,false))
                : s.origin.add(s.view.worldVector(local.add(0,half,0))).subtract(0,half,0);
        var stationPos = BlockPos.containing(inside ? feet : p.position());
        boolean allowed = Vessels.canUse(p,s)&&!s.checkSource&&!VesselNavigation.engaged(s)
                && (!docked||VesselDocks.verify(outside,s,p.getUUID(),false)==null)
                && SalvagePlatform.canExit(outside,s.source,stationPos,p)
                && (inside || s.contains(BlockPos.containing(feet)));
        if (allowed && Vessels.safe(dest,feet) != null) {
            // Use the actual crossing point for omega x r. The endpoint includes the
            // remainder of this tick's step and would introduce a spurious impulse.
            var crossing=aperture(last.local,local).add(0,half,0);
            if (docked ? transfer(p,dest,feet,s.forward,!inside) : fly(p,dest,feet,s,crossing,!inside)) {
                previous.put(p.getUUID(),new Sample(tick,!inside,local,feet));
                return;
            }
        }
        // Obstruction, revocation, or stale port. Keep the pilot on the original side.
        if (p.serverLevel() != (inside ? inner : outside)) return;
        Vec3 back = last.feet;
        p.connection.teleport(back.x,back.y,back.z,p.getYRot(),p.getXRot());
        p.setDeltaMovement(Vec3.ZERO);
        p.hurtMarked=true;
        previous.put(p.getUUID(),new Sample(tick,inside,last.local,back));
        Vessels.tell(p,allowed?"blocked":"denied");
    }

    static Vec3 relativeVelocity(Ship s, Vec3 local, Vec3 velocity, boolean in) {
        var spin=s.body.spin;
        var turn=new Vec3(spin.x,spin.y,spin.z).cross(local.subtract(s.body.center));
        var surface=s.body.velocity.add(s.view.worldVector(turn));
        return in?s.view.localVector(velocity.subtract(surface)):s.view.worldVector(velocity).add(surface);
    }

    private static boolean fly(ServerPlayer p, ServerLevel dest, Vec3 feet, Ship s, Vec3 local, boolean in) {
        var look=in?s.view.localVector(p.getLookAngle()):s.view.worldVector(p.getLookAngle());
        float yaw=look.horizontalDistanceSqr()<1e-12?p.getYRot():(float)Math.toDegrees(Math.atan2(-look.x,look.z));
        float pitch=(float)Math.toDegrees(Math.atan2(-look.y,look.horizontalDistance()));
        var speed=relativeVelocity(s,local,p.getDeltaMovement(),in);
        return Vessels.move(p,dest,feet,yaw,pitch,speed);
    }

    static boolean transfer(ServerPlayer p, ServerLevel to, Vec3 feet, Direction forward, boolean in) {
        float change=(float)Math.toDegrees(Math.atan2(forward.getStepX(),forward.getStepZ()))*(in?1:-1);
        return Vessels.move(p,to,feet,p.getYRot()+change,rotate(p.getDeltaMovement(),forward,in));
    }
}
