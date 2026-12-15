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

/** One physical plane in both frames. History belongs to a single uninterrupted dock lock. */
final class DockPassage {
    static final double PLANE = -5.85;
    private record Sample(int tick, boolean inside, Vec3 local) {}
    private final Map<UUID, Sample> previous = new HashMap<>();

    void clear() { previous.clear(); }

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
        var at = from.lerp(to, (PLANE - from.z) / (to.z - from.z));
        return Math.abs(at.x) <= 1.2 && at.y >= -1.501 && at.y < 1.5;
    }

    void tick(ServerLevel inner, ServerLevel outside, Ship s, int tick) {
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
        Vec3 local = inside ? p.position().subtract(center) : rotate(p.position().subtract(s.origin), s.forward, true);
        if (Math.abs(local.z-PLANE)>3 || Math.abs(local.x)>3 || Math.abs(local.y)>3) return;
        var last = previous.put(p.getUUID(), new Sample(tick, inside, local));
        if (last == null || last.tick != tick-1 || last.inside != inside || !crossed(last.local,local,inside)) return;
        ServerLevel dest = inside ? outside : inner;
        Vec3 feet = inside ? s.origin.add(rotate(local,s.forward,false)) : center.add(local);
        var stationPos = BlockPos.containing(inside ? feet : p.position());
        boolean allowed = VesselDocks.verify(outside,s,p.getUUID(),false)==null
                && SalvagePlatform.canExit(outside,s.source,stationPos,p)
                && (inside || s.contains(BlockPos.containing(feet)));
        if (allowed && Vessels.safe(dest,feet) != null) {
            if (transfer(p,dest,feet,s.forward,!inside)) {
                previous.put(p.getUUID(),new Sample(tick,!inside,local));
                return;
            }
        }
        // Obstruction, revocation, or stale port. Keep the pilot on the original side.
        if (p.serverLevel() != (inside ? inner : outside)) return;
        Vec3 back = inside ? center.add(last.local) : s.origin.add(rotate(last.local,s.forward,false));
        p.connection.teleport(back.x,back.y,back.z,p.getYRot(),p.getXRot());
        p.setDeltaMovement(Vec3.ZERO);
        p.hurtMarked=true;
        previous.put(p.getUUID(),new Sample(tick,inside,last.local));
        Vessels.tell(p,allowed?"blocked":"denied");
    }

    static boolean transfer(ServerPlayer p, ServerLevel to, Vec3 feet, Direction forward, boolean in) {
        float change=(float)Math.toDegrees(Math.atan2(forward.getStepX(),forward.getStepZ()))*(in?1:-1);
        return Vessels.move(p,to,feet,p.getYRot()+change,rotate(p.getDeltaMovement(),forward,in));
    }
}
