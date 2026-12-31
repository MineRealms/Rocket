package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcStoragePath;
import java.util.List;
import java.util.StringJoiner;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;

/** One decision only. Plans are not saved cargo. After an interruption the kit's
 * actual contents determine whether to fetch, fill, deliver or hand off. */
final class DrumRoute {
    static final String TAKE="领取空桶", FILL="储液桶分装";
    record Trip(PathfinderMob actor,String name,EmergencyDrum.Reading source,BlockPos depot,double cost) {
        BlockPos next() { return depot==null?source.pos():depot; }
        String action() { return depot==null?FILL:TAKE; }
    }
    record Plan(Trip trip,String reason) {}
    private final ServerLevel world;
    private final BandData.Band team;
    private final CrewBrain brain;

    DrumRoute(ServerLevel world,BandData.Band team,CrewBrain brain) {
        this.world=world;
        this.team=team;
        this.brain=brain;
    }

    private static CompoundTag kit(PathfinderMob worker) {
        return worker.getPersistentData().getCompound(Response.KEY);
    }

    private BlockPos depot() {
        var tag=ColonyCycle.local(team.workOrder,world).getCompound("应急箱");
        return tag.hasUUID("Issuer") && team.commander.equals(tag.getUUID("Issuer"))
                && tag.contains("At") && tag.getString("World").equals(world.dimension().location().toString())
                ? PlanetSupply.pos(tag):null;
    }

    private static int emptySlot(Container store) {
        if (store!=null) for (int i=0;i<store.getContainerSize();i++) if (EmergencyDrum.empty(store.getItem(i))) return i;
        return -1;
    }

    Plan choose(List<PathfinderMob> pool,BlockPos goal,String task,Predicate<ItemStack> accepts) {
        var base=ColonyCycle.local(team.workOrder,world);
        var reasons=new StringJoiner("，");
        Trip best=null;
        var depot=depot();
        boolean available=depot!=null && emptySlot(PlanetSupply.store(world,team,depot))>=0;
        for (String name:EmergencyDrum.NAMES) {
            if (!base.contains(name)) continue;
            var source=EmergencyDrum.inspect(world,team,name,accepts);
            if (!source.usable()) { reasons.add(source.why()); continue; }
            var at=source.pos();
            boolean container=false, offered=false;
            for (var actor:pool) {
                var kit=kit(actor);
                var held=NeoCivilCompat.item(kit.getCompound("Supply"));
                boolean fetch=held.isEmpty();
                if (fetch ? !available : !EmergencyDrum.empty(held) || held.getCount()!=1) continue;
                container=true;
                if (!at.closerToCenterThan(actor.position(),32) || !goal.closerToCenterThan(actor.position(),32)
                        || !Watch.canServe(actor,goal) || !Watch.canServe(actor,at)
                        || actor instanceof HandEntity hand && CrewOrder.assigned(world,hand)
                        || WorkFault.waiting(kit,world,FILL,at) || WorkFault.waiting(kit,world,task,goal)
                        || fetch && (!depot.closerToCenterThan(actor.position(),32) || !Watch.canServe(actor,depot)
                            || WorkFault.waiting(kit,world,TAKE,depot))) continue;
                var start=actor.blockPosition();
                var first=fetch?depot:at;
                double distance=length(start,first)+length(first,at)+length(at,goal)+length(goal,start);
                if (!air(actor,start,first,at,goal,distance)) continue;
                // Protect the last usable bucket if another drum can do the job.
                // Choose one worker and one route within the team's usual path budget.
                double cost=brain.cost(actor,first,fetch?TAKE:FILL,null)+length(first,at)+length(at,goal)
                        +brain.opportunity(actor,pool,"Supply")+(fetch?8:3)+(source.remaining()<1000?6:0);
                if (!Double.isFinite(cost)) continue;
                offered=true;
                cost=Math.max(cost,5+length(start,first)+length(first,at)+length(at,goal));
                if (best==null || cost<best.cost || cost==best.cost && actor.getUUID().compareTo(best.actor.getUUID())<0)
                    best=new Trip(actor,name,source,fetch?depot:null,cost);
            }
            if (!container) reasons.add(source.why()+" 有匹配液体，缺可用空桶，请放入应急箱");
            else if (!offered) reasons.add(source.why()+" 需复查路线、驻地和往返氧气");
        }
        if (best!=null) reasons.add((best.depot==null?"随身空桶":"应急箱领空桶")+" → "+best.source.why()+" 分装 → "+goal.toShortString());
        return new Plan(best,reasons.toString());
    }

    private static double length(BlockPos a,BlockPos b) { return Math.sqrt(a.distSqr(b)); }

    private boolean leg(PathfinderMob a,BlockPos from,BlockPos to) {
        if (from.equals(to)) return true;
        var mid=BlockPos.containing(net.minecraft.world.phys.Vec3.atCenterOf(from)
                .lerp(net.minecraft.world.phys.Vec3.atCenterOf(to),.5)).above();
        return Response.safe(world,to.above(),a) && Response.safe(world,mid,a);
    }

    private boolean air(PathfinderMob actor,BlockPos start,BlockPos first,BlockPos at,BlockPos goal,double distance) {
        if (leg(actor,start,first) && leg(actor,first,at) && leg(actor,at,goal) && leg(actor,goal,start)) return true;
        int seconds=CrewSpace.call("suit",world,start,actor,team.commander).getInt("Seconds");
        return seconds>=StationWatch.airFor(distance*.5,false)+8;
    }

    boolean visit(Trip trip,Predicate<ItemStack> accepts,CompoundTag log) {
        var actor=trip.actor;
        if (!ReliefRoute.allowed(world,team,actor) || !trip.next().closerToCenterThan(actor.position(),2.75)
                || !NpcStoragePath.canReachFrom(world,actor,trip.next(),actor.getEyePosition())) return false;
        var kit=kit(actor);
        if (trip.depot==null) {
            if (!EmergencyDrum.draw(world,team,trip.name,trip.source,kit,accepts)) return false;
            log.putLong("DrumMB",log.getLong("DrumMB")+1000);
        } else {
            if (!trip.depot.equals(depot()) || kit.contains("Supply")) return false;
            var box=PlanetSupply.store(world,team,trip.depot);
            int slot=emptySlot(box);
            if (slot<0) return false;
            var bucket=box.removeItem(slot,1);
            if (bucket.isEmpty()) return false;
            box.setChanged();
            kit.put("Supply",bucket.save(NeoCivilCompat.REGISTRIES));
            log.putInt("Buckets",log.getInt("Buckets")+1);
        }
        BandData.get(world).setDirty();
        return true;
    }
}
