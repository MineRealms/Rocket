package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselLedger.*;

/** Bounded, explicit unattended work order. No wall-clock catch-up or virtual output. */
final class VesselShift {
    private VesselShift() {}
    static final int MAX_TICKS=15*1200;

    private static boolean permit(ServerLevel outside, Ship ship) {
        if(!ship.paired() || ship.phase!=Phase.LIVE || ship.weather.disabled()
                || !outside.dimension().equals(Expeditions.BELT) || !ship.brake
                || ship.body.velocity.lengthSqr()>=1e-8 || ship.body.spin.lengthSquared()>=1e-8
                || VesselNavigation.status(ship).stage()!=VesselNavigation.Stage.FREE) return false;
        var home=VesselNavigation.home(outside.getServer(),ship);
        // Station ACL is persistent. Never load a remote dock just to query it.
        return home!=null && (ship.sandbox || ship.stationId.equals(
                VesselHooks.station(home,ship.portPos,ship.owner,false,true)))
                && (!home.hasChunkAt(ship.portPos) || Vessels.navigationPort(home,ship,ship.owner,false)==null);
    }

    static int command(ServerPlayer owner, int minutes) {
        var book=Vessels.log(owner.server);
        var ship=Vessels.aboard(owner);
        if(ship==null) {
            for(var candidate:book.ships.values()) {
                if(candidate.paired() && candidate.owner.equals(owner.getUUID())
                        && candidate.phase==Phase.LIVE && owner.level().dimension().location().toString().equals(candidate.homeWorld)
                        && candidate.portPos.closerThan(owner.blockPosition(),8)
                        && Vessels.navigationPort(owner.serverLevel(),candidate,owner.getUUID(),false)==null) {
                    if(ship!=null)return denied(owner);
                    ship=candidate;
                }
            }
        }
        if(ship==null || !ship.owner.equals(owner.getUUID()) || !ship.paired() || book.offline
                || !owner.isAlive() || owner.isSpectator() || minutes>15 || minutes< -1)return denied(owner);
        long tick=owner.level().getGameTime();
        if(minutes>0) {
            var outside=Vessels.exterior(owner.server,ship);
            if(outside==null || !permit(outside,ship) || !ship.connected || ship.checkSource
                    || Vessels.aboard(owner)!=ship || !ship.systems.helmNear(ship,owner) || ship.systems.drills.isEmpty()
                    || ship.energy-VesselNavigation.reserve(ship)<508192L) return denied(owner);
            int total=0;
            for(var other:book.ships.values()) if(other!=ship && other.shiftUntil>tick && other.phase==Phase.LIVE) {
                if(other.owner.equals(ship.owner) || ++total>=4)return denied(owner);
            }
        }
        if(minutes>=0) {
            ship.shiftUntil=minutes==0?0:tick+minutes*1200L;
            if(!book.write(ship))return denied(owner);
        }
        owner.sendSystemMessage(Component.translatable("ia.vessel.shift",Math.max(0,ship.shiftUntil-tick+19)/20));
        return 1;
    }

    private static int denied(ServerPlayer owner) {
        owner.sendSystemMessage(Component.translatable("ia.vessel.shift_denied"));
        return 0;
    }

    static boolean awake(ServerLevel inner,ServerLevel outside,Ship ship) {
        if(ship.shiftUntil==0)return false;
        long left=ship.shiftUntil-outside.getGameTime();
        // Allow the next staggered service interval to dispatch the return leg.
        // Expired or malformed records never start a fresh shift after restart.
        if(left<=-20 || left>MAX_TICKS || !ship.paired() || !ship.brake
                || ship.weather.disabled() || !outside.dimension().equals(Expeditions.BELT)
                || VesselNavigation.engaged(ship)) {
            ship.shiftUntil=0;
            Vessels.log(inner.getServer()).write(ship);
            return false;
        }
        return true;
    }

    static boolean authorized(ServerLevel inner,ServerLevel outside,Ship ship) {
        return ship.shiftUntil!=0 && !Vessels.log(inner.getServer()).offline
                && ship.connected && !ship.checkSource && !CabinCargo.occupied(ship) && permit(outside,ship)
                && inner.players().stream().noneMatch(p->ship.contains(p.blockPosition()));
    }

    static void service(ServerLevel inner,ServerLevel outside,Ship ship) {
        if(authorized(inner,outside,ship)) {
            if(ship.shiftUntil>outside.getGameTime()) {
                if(!ship.systems.drills.isEmpty() && ship.energy-VesselNavigation.reserve(ship)>=508192L) {
                    var operator=VesselHooks.shiftOperator(outside,ship.id);
                    operator.setPos(ship.origin);
                    VesselWork.drill(inner,outside,ship,operator,true);
                    return;
                }
            }
            if(VesselNavigation.returnFromShift(inner,outside,ship))return;
        }
        // Revocation, occupancy or blocked return: park rather than bypass flight checks.
        ship.shiftUntil=0;
        Vessels.log(inner.getServer()).write(ship);
    }
}
