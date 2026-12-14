package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.belt.salvage.Salvage;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** Reuse the station shuttle's physical checks and propellant bill, never a parallel supply counter. */
public final class BeltPort {
    private BeltPort() {}
    public static boolean ready(ServerLevel level, UUID station, BlockPos gate) {
        var endpoint=OrbitalFreight.byId(level.getServer(),station);
        return endpoint!=null && !endpoint.lift() && endpoint.anchor().equals(gate) && endpoint.orbitingEarth()
                && LiftPassengerShuttle.powered(level,endpoint);
    }
    public static boolean breathable(ServerLevel level, UUID station, BlockPos feet) {
        var endpoint=OrbitalFreight.byId(level.getServer(),station);
        return endpoint!=null && !endpoint.lift() && LiftPassengerShuttle.breathable(level,endpoint,feet);
    }
    public static boolean debit(ServerLevel level, UUID station) {
        var endpoint=OrbitalFreight.byId(level.getServer(),station);
        return endpoint!=null && !endpoint.lift() && endpoint.orbitingEarth()
                && OrbitalFreight.payDeparture(level.getServer(),level,endpoint,false);
    }
    public static Vec3 stationLane(ServerLevel level,BlockPos gate,UUID captain) {
        return FerryFlight.berth(level,gate,point->vacant(level,null,FerryFlight.lane(level,point),captain));
    }
    public static boolean open(ServerLevel level, OrbitalFerry ferry, Vec3 from, Vec3 to, UUID captain) {
        AABB swept=FerryFlight.hull(from).minmax(FerryFlight.hull(to));
        return FerryFlight.clear(level,swept) && vacant(level,ferry,swept,captain);
    }
    private static boolean vacant(ServerLevel level,OrbitalFerry ferry,AABB box,UUID captain) {
        if(cn.minerealms.ImmersiveAstra.belt.salvage.ExternalHulls.blocked(level,box))return false;
        return level.getEntities(ferry,box,entity -> !entity.isSpectator()
                && (ferry==null||!ferry.hasPassenger(entity))
                && (entity instanceof LivingEntity || entity instanceof OrbitalFerry || entity.canBeCollidedWith() || entity.isPickable())
                && !Salvage.isTowOf(entity,captain)).isEmpty();
    }
}
