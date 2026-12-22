package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;

/** The plan stays in its original order for hookup and audit. A signed byte per
 * cell records its sector (1 or 2) and whether placement was committed (<0).
 * The only actual stock is in the two workers' saved freight containers. */
final class LineSite {
    private static final String ZONES = "SiteZones";
    private LineSite() {}

    static void start(BandData.Band band, HandEntity lead, LinePlan plan) {
        var job = band.workOrder.getCompound("Job");
        var cells = plan.cells();
        if (!(lead.level() instanceof ServerLevel level) || !job.getBoolean("Active") || cells.size()<24 || cells.size()>LinePlan.LIMIT
                || job.contains("Depot") || job.contains("B") || !CrewOrder.matches(job,"A",lead.getUUID())) return;
        // Keep multi-storey captures on the original support-first serial path.
        int y=cells.get(0).pos().getY();
        var positions=new HashSet<BlockPos>();
        var x=new IntSummaryStatistics();
        var z=new IntSummaryStatistics();
        for (var cell:cells) {
            var p=cell.pos();
            if (p.getY()!=y || !positions.add(p)) return;
            x.accept(p.getX());
            z.accept(p.getZ());
        }
        var depot=LineOrders.boxPos(level,band.workOrder);
        if (depot==null || !level.hasChunkAt(depot)) return;
        // One roster pass on dispatch, no world population scan or path per
        // candidate. A pinned assistant costs a single UUID lookup.
        Collection<UUID> roster=band.workOrder.hasUUID("Second")
                ? List.of(band.workOrder.getUUID("Second")) : band.hands.keySet();
        var bounds=new AABB(depot).inflate(32);
        HandEntity helper=null;
        double best=Double.POSITIVE_INFINITY;
        int inspected=0;
        for (UUID id:roster) {
            if (++inspected>BandConfig.MAX_HANDS) break;
            if (id.equals(lead.getUUID()) || !(CrewOrders.resolve(level,band,id) instanceof HandEntity h)
                    || !bounds.intersects(h.getBoundingBox()) || !level.hasChunkAt(h.blockPosition())
                    || !CrewOrders.eligible(h,band) || CrewOrder.assigned(level,h) || h.jobs.gatherId!=null
                    || HandTerrain.committed(band,h) || h.isSleeping() || h.brain.routeDeferred(depot)) continue;
            double score=CrewBrain.leader(h,depot,false);
            if (score<best) { best=score; helper=h; }
        }
        if (helper==null) return;
        boolean alongX=x.getMax()-x.getMin()>z.getMax()-z.getMin();
        var axis=alongX ? x : z;
        int mid=Math.floorDiv(axis.getMin()+axis.getMax(),2);
        byte[] zones=new byte[cells.size()];
        for (int i=0;i<zones.length;i++) {
            var p=cells.get(i).pos();
            zones[i]=(byte)((alongX ? p.getX() : p.getZ())<=mid ? 1 : 2);
        }
        job.putByteArray(ZONES,zones);
        var actor=new CompoundTag();
        actor.putUUID("Worker",helper.getUUID());
        actor.putString("Name",helper.getName().getString());
        job.put("B",actor);
        helper.getNavigation().stop();
        helper.jobs.routeTicks=0;
        helper.jobs.dispatchAfter=0;
    }

    static String summary(CompoundTag job) {
        if (!job.contains(ZONES)) return "";
        var b=job.getCompound("B");
        return "  主办施工 "+job.getCompound("A").getInt("Built")+" 格"
                +(b.contains("Name") ? "\n协办 "+b.getString("Name")+" 施工 "+b.getInt("Built")+" 格  "
                +b.getString("Location")+" "+b.getString("Load")+" "+b.getString("Message")+" "+b.getString("Meal")
                : "  已接管协办余单");
    }

    static Map<Block,Integer> remaining(CompoundTag job,LinePlan plan) {
        var zones=job.getByteArray(ZONES);
        var bill=new LinkedHashMap<Block,Integer>();
        for (int i=0;i<plan.cells().size();i++) {
            if (zones.length==plan.cells().size() ? zones[i]>0 : i>=job.getInt("Placed"))
                bill.merge(plan.cells().get(i).block(),1,Integer::sum);
        }
        return bill;
    }

    static boolean shared(CompoundTag job) { return job.contains(ZONES); }

    // Never turn a chunk unload into a dismissal. Only after actual departure
    // may A inherit unbuilt cells. Previously issued cargo is never recreated.
    static LinePlan pending(CrewOrder w,LinePlan plan) {
        byte[] zones=w.job.getByteArray(ZONES);
        int done=0;
        boolean valid=zones.length==plan.cells().size();
        for (byte state:zones) {
            if (state<0) done++;
            if (Math.abs(state)!=1 && Math.abs(state)!=2) valid=false;
        }
        if (!valid || done!=w.job.getInt("Placed")) {
            w.pause("工区记录与施工进度不符，请核对订单");
            return null;
        }
        boolean lead=w.role.equals("A");
        var mate=w.job.getCompound("B");
        if (lead && mate.hasUUID("Worker") && !w.band.hands.containsKey(mate.getUUID("Worker")) && w.bag.isEmpty()) {
            for (int i=0;i<zones.length;i++) if (zones[i]==2) zones[i]=1;
            w.job.putByteArray(ZONES,zones);
            w.job.remove("B");
        }
        if (!lead && (!w.job.getBoolean("SiteReady") || w.job.contains("Workshop") || w.job.contains("Restock"))) {
            waitFor(w,"等主办备料");
            return null;
        }
        var pending=new ArrayList<LinePlan.Cell>();
        for (int i=0;i<zones.length;i++) if (zones[i]==(lead ? 1 : 2)) pending.add(plan.cells().get(i));
        if (pending.isEmpty() && (!lead || done<zones.length)) {
            if (!w.bag.isEmpty()) w.pause("工区余料待核对");
            else if (plan.cells().stream().anyMatch(c->new AABB(c.pos()).intersects(w.hand.getBoundingBox())))
                w.reach(LineOrders.BOX);
            else waitFor(w,lead ? "等协办完成另一工区" : "工区完工，等主办复检");
            return null;
        }
        return new LinePlan(plan.name(),pending);
    }

    static void waitFor(CrewOrder w,String reason) {
        w.actor.putString("Message",reason);
        w.hand.getNavigation().stop();
        w.hand.jobs.dispatchAfter=w.now+10;
    }

    // Do not re-enlist the assistant when a player installs an energy source
    // after completion. A later cancellation must not touch unrelated freight.
    static boolean release(CrewOrder w) {
        var b=w.job.getCompound("B");
        if (!shared(w.job) || !b.hasUUID("Worker")) return true;
        var id=b.getUUID("Worker");
        if (w.band.hands.containsKey(id)) {
            if (!(CrewOrders.resolve(w.level,w.band,id) instanceof HandEntity h) || !h.jobs.freight.isEmpty()) {
                w.pause("等待协办到场清点余料"); return false;
            }
            if (w.job.getUUID("Id").equals(h.jobs.buildId)) {
                h.jobs.buildId=null;
                h.jobs.layout=null;
            }
        }
        b.remove("Worker");
        b.putString("Message","工区已交接");
        return true;
    }

    static void commit(CrewOrder w,LinePlan plan,LinePlan.Cell cell) {
        var zones=w.job.getByteArray(ZONES);
        int i=plan.cells().indexOf(cell);
        zones[i]=(byte)-zones[i];
        w.job.putByteArray(ZONES,zones);
        w.actor.putInt("Built",w.actor.getInt("Built")+1);
    }
}
