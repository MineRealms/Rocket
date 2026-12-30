package cn.minerealms.astracivilization.bandfolk;

import java.util.Comparator;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static cn.minerealms.astracivilization.bandfolk.BandData.Band;
import static cn.minerealms.astracivilization.bandfolk.PlanetSupply.pos;

/**
 * Automatic freighters use manifests, not rideable entities. Keep each passenger
 * in the source world until the same cargo order is fully signed. Never store a
 * second copy of the entity or inventory, even while the route is offline.
 */
final class ColonyMigration {
    private ColonyMigration() {}
    private static final String PASS="BandfolkPassenger";
    private static final int SEATS=2;
    private static final TicketType<ChunkPos> ARRIVAL=TicketType.create("bandfolk_arrival",
            Comparator.comparingLong(ChunkPos::toLong),200);

    // Full terrain can be available before the entity section is visible. Warm
    // the arrival area once per manifest, before checking for a duplicate UUID.
    private static boolean ready(ServerLevel level,BlockPos depot,CompoundTag manifest) {
        var chunk=new ChunkPos(depot);
        if (!manifest.getBoolean("ArrivalTicket")) {
            level.getChunkSource().addRegionTicket(ARRIVAL,chunk,2,chunk,true);
            level.resetEmptyTime();
            manifest.putBoolean("ArrivalTicket",true);
        }
        return level.isPositionEntityTicking(depot) && level.areEntitiesLoaded(chunk.toLong());
    }

    static boolean waiting(HandEntity h) {
        var tag=h.getPersistentData();
        if (!tag.contains(PASS)) return false;
        if (tag.getCompound(PASS).getLong("Expires")>h.level().getGameTime()) return true;
        tag.remove(PASS);
        return false;
    }

    static boolean stayAtDock(HandEntity h,ServerLevel level) {
        if (!waiting(h)) return false;
        var band=BandData.get(level).forHand(h.getUUID());
        if (band==null || band.effectiveOrder(h.getUUID())!=BandData.Order.WORK
                || !band.workOrder.getCompound("Office").getBoolean("Run")
                || !band.workOrder.getCompound("Office").getBoolean("Network")
                || !PlanetSupply.base(band,level).contains("Stay")) {
            h.getPersistentData().remove(PASS);
            return false;
        }
        return h.getTarget()==null && !h.isOnFire() && !h.recovery.urgent() && !h.isPassenger() && !h.isLeashed() && !h.isTrading();
    }

    private static boolean available(HandEntity h,ServerLevel level,Band band,BlockPos dock) {
        return dock.closerToCenterThan(h.position(),8) && h.isAlive() && !h.isOnFire() && h.getHealth()>=h.getMaxHealth()*.7
                && h.getTarget()==null && !h.isSleeping() && FactoryLine.fit(h)
                && band.commander.equals(h.commander()) && band.hands.containsKey(h.getUUID())
                && band.effectiveOrder(h.getUUID())==BandData.Order.WORK && !h.isLeashed() && !h.recovery.urgent()
                && !h.getPersistentData().contains(CrewOrders.BAG) && !PlanetSupply.assigned(band,h)
                && CrewSpace.safe(level,h.blockPosition(),h);
    }

    private static int surplus(ServerLevel from,BlockPos home,Band band,int stay,UUID trip) {
        int free=0;
        for (var h:from.getEntitiesOfClass(HandEntity.class,new AABB(home).inflate(24))) {
            if (!home.closerToCenterThan(h.position(),24) || !h.isAlive() || !band.commander.equals(h.commander())
                    || !band.hands.containsKey(h.getUUID())) continue;
            if (!waiting(h) || ticket(h,trip)) free++;
        }
        return free-stay;
    }

    static boolean ticket(HandEntity h,UUID trip) {
        var pass=h.getPersistentData().getCompound(PASS);
        return pass.hasUUID("Flight") && trip.equals(pass.getUUID("Flight"));
    }

    static void cancel(ServerLevel from,CompoundTag town,String reason) {
        var manifest=town.getCompound("Passengers");
        if (from!=null && manifest.hasUUID("Flight"))
            for (var row:manifest.getList("Roster",10)) {
                var id=((CompoundTag)row).getUUID("Hand");
                if (from.getEntity(id) instanceof HandEntity h && ticket(h,manifest.getUUID("Flight")))
                    h.getPersistentData().remove(PASS);
            }
        town.remove("Passengers");
        town.putString("Transit",reason);
    }

    static void reconcile(ServerLevel to,Band band,CompoundTag office,CompoundTag request,CompoundTag offer,
                          CompoundTag status,long now) {
        var depot=request.getCompound("Depot");
        var town=PlanetSupply.town(office,depot);
        if (town==null) return;
        var manifest=town.getCompound("Passengers");
        if (!manifest.isEmpty() && !request.getUUID("Id").equals(manifest.getUUID("Demand"))) return;
        var source=offer.getCompound("Depot");
        var from=PlanetNetwork.world(to,source);
        var base=office.getCompound("Bases").getCompound(source.getString("World"));
        int stay=base.getInt("Stay");
        if (from==null || from==to || stay<1 || !office.getBoolean("Run") || !office.getBoolean("Network")
                || !band.commander.equals(town.getUUID("Issuer")) || !band.canManage(source.getUUID("Issuer"))
                || !band.canManage(depot.getUUID("Issuer")) || !band.canManage(offer.getUUID("Issuer"))
                || !band.canManage(request.getUUID("Issuer")) || !source.equals(base.getCompound("仓库"))) {
            if (!manifest.isEmpty()) cancel(from,town,"移民已停");
            return;
        }
        boolean booking=manifest.isEmpty();
        if (booking && (!status.getBoolean("Boarding") || !status.hasUUID("Flight")
                || town.hasUUID("Processed") && town.getUUID("Processed").equals(status.getUUID("Flight")))) return;
        UUID trip=booking?status.getUUID("Flight"):manifest.getUUID("Flight");
        boolean landed=status.hasUUID("Landed") && trip.equals(status.getUUID("Landed"));
        if (!booking && (manifest.getLong("End")<=now || !offer.getUUID("Port").equals(manifest.getUUID("Source"))
                || !landed && (!status.hasUUID("Flight") || !trip.equals(status.getUUID("Flight"))))) {
            cancel(from,town,"航次取消或超时，留在原站");
            return;
        }
        if (!status.getBoolean("Authorized")) {
            if (!booking) cancel(from,town,"货运授权已变，留在原站");
            return;
        }
        if (!booking && !landed) return;
        var dock=pos(offer.getCompound("Destination"));
        if (!from.hasChunkAt(dock) || !from.hasChunkAt(pos(source)) || !to.hasChunkAt(pos(depot))
                || PlanetSupply.store(from,band,pos(source))==null || PlanetSupply.store(to,band,pos(depot))==null
                // An already loading ship may reserve seats during a destination incident.
                // The crew stay safe at the origin until clearance, even after signing.
                || !booking && PlanetSupply.hold(to,band) || PlanetSupply.hold(from,band)) {
            town.putString("Transit","等待两地安全复核");
            return;
        }
        if (!booking && !ready(to,pos(depot),manifest)) {
            town.putString("Transit","等待收货区块加载实体");
            return;
        }
        int need=town.getInt("Population")-PlanetSupply.population(to,band,pos(depot));
        int places=Math.min(SEATS,Math.min(need,surplus(from,pos(source),band,stay,trip)));
        if (places<=0) {
            if (!booking) cancel(from,town,"留守或到岗人数变化，取消多余席位");
            else if (need>0) town.putString("Transit","出发地需留守");
            return;
        }
        var roster=manifest.getList("Roster",10);
        if (booking) {
            var nearby=from.getEntitiesOfClass(HandEntity.class,new AABB(dock).inflate(8),
                    h->!waiting(h) && pos(source).closerToCenterThan(h.position(),24) && available(h,from,band,dock));
            nearby.sort(Comparator.comparingDouble((HandEntity h)->dock.distSqr(h.blockPosition()))
                    .thenComparing(HandEntity::getUUID));
            for (var h:nearby) {
                if (!protectedAt(to,pos(depot),h)) continue;
                reserve(h,trip,now,roster);
                if (roster.size()>=places) break;
            }
            if (roster.isEmpty()) { town.putString("Transit","港口缺空闲且防护齐备的伙计");return; }
            manifest.putUUID("Demand",request.getUUID("Id"));
            manifest.putUUID("Source",offer.getUUID("Port"));
            manifest.putUUID("Flight",trip);
            manifest.putLong("End",now+6000);
            manifest.put("Roster",roster);
            town.put("Passengers",manifest);
            town.putUUID("Processed",trip);
            town.putString("Transit","随货待签收 "+roster.size()+" 人");
            return;
        }
        for (int i=roster.size()-1;i>=0 && places>0;i--) {
            var id=roster.getCompound(i).getUUID("Hand");
            if (to.getEntity(id)!=null) { roster.remove(i);continue; }
            if (!(from.getEntity(id) instanceof HandEntity hand) || !ticket(hand,trip)
                    || !available(hand,from,band,dock) || !pos(source).closerToCenterThan(hand.position(),24)
                    || !land(hand,to,band,pos(depot))) continue;
            roster.remove(i);
            if (!manifest.getBoolean("Handover")) {
                PlanetNetwork.handover(to,request,now);
                manifest.putBoolean("Handover",true);
            }
            places--;
            town.putUUID("LastMigrant",id);
            town.putInt("Moved",town.getInt("Moved")+1);
            town.putLong("After",now);
        }
        if (roster.isEmpty()) cancel(from,town,"随货签收完成");
        else town.putString("Transit","等待安全落点、乘员或防护");
    }

    static void reserve(HandEntity hand,UUID trip,long now,ListTag roster) {
        var row=new CompoundTag();
        row.putUUID("Hand",hand.getUUID());
        roster.add(row);
        var pass=new CompoundTag();
        pass.putUUID("Flight",trip);
        pass.putLong("Expires",now+6000);
        hand.getPersistentData().put(PASS,pass);
        hand.getNavigation().stop();
    }

    private static boolean protectedAt(ServerLevel level,BlockPos p,HandEntity h) {
        // Never infer conditions on the target planet from a breathable cabin at the origin.
        return CrewSpace.air(h)>=60 || CrewSpace.call("environment",level,p,null,h.commander()).getBoolean("Safe");
    }

    private static boolean land(HandEntity h,ServerLevel to,Band band,BlockPos depot) {
        for (var p:BlockPos.withinManhattan(depot,3,1,3)) {
            if (p.getY()!=depot.getY() || !to.isPositionEntityTicking(p)
                    || !to.areEntitiesLoaded(ChunkPos.asLong(p)) || !h.brain.follow.safeLanding(to,p)
                    || !CrewSpace.mayUse(to,p,band.commander) || !protectedAt(to,p,h)
                    || !CrewSpace.call("depot",to,p,null,band.commander).getBoolean("Gravity")) continue;
            var feet=Vec3.atBottomCenterOf(p);
            var box=h.getDimensions(Pose.STANDING).makeBoundingBox(feet);
            if (!to.getEntitiesOfClass(LivingEntity.class,box).isEmpty()) continue;
            h.brain.stopScavenging();
            h.getNavigation().stop();
            if (!(h.changeDimension(new net.minecraft.world.level.portal.DimensionTransition(to,feet,Vec3.ZERO,
                    h.getYRot(),h.getXRot(),net.minecraft.world.level.portal.DimensionTransition.PLACE_PORTAL_TICKET)) instanceof HandEntity moved)) return false;
            moved.getPersistentData().remove(PASS);
            moved.clearRestriction();
            moved.setDeltaMovement(Vec3.ZERO);
            moved.fallDistance=0;
            BandData.get(to).setDirty();
            return true;
        }
        return false;
    }
}
