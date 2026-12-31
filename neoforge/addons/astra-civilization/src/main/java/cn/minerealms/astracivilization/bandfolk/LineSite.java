package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

/** Keep plan and progress independently. Each signed byte is the worker number,
 * negated on commit. Old A/B saves remain valid. Materials only exist in actual
 * inventory slots, never in a reservation or construction progress record. */
final class LineSite {
    private static final String ZONES = "SiteZones";
    private static final String INDEX = "SiteIndex";
    static final int MAX = 24;
    private static final List<String> SLOTS;
    static {
        var slots=new ArrayList<>(List.of("A","B"));
        for (int i=3;i<=MAX;i++) slots.add("S"+i);
        SLOTS=List.copyOf(slots);
    }
    private LineSite() {}

    static List<String> slots(CompoundTag job) {
        return SLOTS.subList(0,Math.max(2,Math.min(MAX,job.getInt("SiteSize"))));
    }

    static List<String> allActors(CompoundTag job) {
        if (!job.contains(INDEX)) return Workshop.ACTORS;
        var result=new ArrayList<>(slots(job));
        result.addAll(Workshop.HELPERS);
        return result;
    }

    static boolean assistant(String role) { return role.equals("B") || role.startsWith("S"); }

    // Called by routine NPC scheduling. Never scan all workers for a single assignment.
    static String extraRole(CompoundTag job,UUID id) {
        if (!job.contains(INDEX)) return null;
        String key=job.getCompound(INDEX).getString(id.toString());
        return key.startsWith("S") && CrewOrder.matches(job,key,id) ? key : null;
    }

    static void start(BandData.Band band, HandEntity lead, LinePlan plan, int limit) {
        var job=band.workOrder.getCompound("Job");
        var cells=plan.cells();
        if (!(lead.level() instanceof ServerLevel level) || !job.getBoolean("Active") || cells.size()<2
                || cells.size()>LinePlan.LIMIT || job.contains("Depot") || job.contains("B")
                || !CrewOrder.matches(job,"A",lead.getUUID())) return;
        var book=band.workOrder;
        UUID pin=book.hasUUID("Second") ? book.getUUID("Second") : null;
        // A named companion alone preserves the two-person commission unless the
        // player explicitly requests more. Small jobs stay serial by default.
        if (limit==0) limit=cells.size()<24 ? 1 : pin!=null ? 2 : Math.max(2,cells.size()/5);
        if (limit<2) return;
        var depot=LineOrders.boxPos(level,book);
        if (depot==null || !level.hasChunkAt(depot)) return;

        var columns=new HashMap<BlockPos,List<Integer>>();
        var unique=new HashSet<BlockPos>();
        var x=new IntSummaryStatistics();
        var z=new IntSummaryStatistics();
        for (int i=0;i<cells.size();i++) {
            var pos=cells.get(i).pos();
            if (!unique.add(pos)) return;
            columns.computeIfAbsent(pos.atY(0),key->new ArrayList<>()).add(i);
            x.accept(pos.getX());
            z.accept(pos.getZ());
        }
        limit=Math.min(MAX,Math.min(limit,columns.size()));
        if (limit<2) return;
        record Offer(HandEntity hand,double cost) {}
        var pool=new ArrayList<Offer>();
        var bounds=new AABB(depot).inflate(32);
        Collection<UUID> roster=pin!=null && limit==2 ? List.of(pin) : band.hands.keySet();
        int inspected=0;
        for (UUID id:roster) {
            if (++inspected>BandConfig.MAX_HANDS) break;
            if (id.equals(lead.getUUID()) || !(CrewOrders.resolve(level,band,id) instanceof HandEntity h)
                    || !bounds.intersects(h.getBoundingBox()) || !level.hasChunkAt(h.blockPosition())
                    || !CrewOrders.eligible(h,band) || CrewOrder.assigned(level,h) || h.jobs.gatherId!=null
                    || HandTerrain.committed(band,h) || h.isSleeping() || h.brain.routeDeferred(depot)) continue;
            pool.add(new Offer(h,CrewBrain.leader(h,depot,false)));
        }
        pool.sort(Comparator.comparing((Offer o)->!o.hand().getUUID().equals(pin))
                .thenComparingDouble(Offer::cost).thenComparing(o->o.hand().getUUID()));
        if (pool.isEmpty() || pin!=null && !pool.get(0).hand().getUUID().equals(pin)) return;
        int size=Math.min(limit,pool.size()+1);
        var index=new CompoundTag();
        for (int i=1;i<size;i++) {
            var h=pool.get(i-1).hand();
            var actor=new CompoundTag();
            actor.putUUID("Worker",h.getUUID());
            actor.putString("Name",h.getName().getString());
            String slot=SLOTS.get(i);
            job.put(slot,actor);
            if (i>=2) index.putString(h.getUUID().toString(),slot);
            h.getNavigation().stop();
            h.jobs.routeTicks=0;
            h.jobs.dispatchAfter=0;
        }
        // Keep each vertical stack together. Split along the long axis and
        // process far sections first so the gate stays available for arrivals.
        boolean alongX=x.getMax()-x.getMin()>z.getMax()-z.getMin();
        var axis=alongX ? x : z;
        boolean reverse=(alongX ? depot.getX() : depot.getZ())<axis.getAverage();
        var order=new ArrayList<>(columns.keySet());
        order.sort(Comparator.comparingInt((BlockPos p)->(alongX ? p.getX() : p.getZ())*(reverse ? -1 : 1))
                .thenComparingInt(p->alongX ? p.getZ() : p.getX()));
        byte[] zones=new byte[cells.size()];
        for (int c=0;c<order.size();c++) {
            int owner=1+c*size/order.size();
            for (int i:columns.get(order.get(c))) zones[i]=(byte)owner;
        }
        job.putByteArray(ZONES,zones);
        job.putInt("SiteSize",size);
        if (size>2) job.put(INDEX,index);
    }

    static String summary(CompoundTag job) {
        if (!job.contains(ZONES)) return "";
        var out=new StringBuilder("  主办施工 ").append(job.getCompound("A").getInt("Built")).append(" 格");
        if (job.getInt("SiteSize")>2) out.append("，工班 ").append(job.getInt("SiteSize")).append(" 人");
        for (var slot:slots(job)) {
            if (slot.equals("A")) continue;
            var a=job.getCompound(slot);
            if (!a.contains("Name")) continue;
            out.append("\n").append(slot.equals("B")?"协办":slot).append(" ").append(a.getString("Name"))
                    .append(" 施工 ").append(a.getInt("Built")).append(" 格  ")
                    .append(a.getString("Location")).append(" ").append(a.getString("Load")).append(" ")
                    .append(a.getString("Message")).append(a.getString("Meal"));
        }
        return out.toString();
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

    static ItemStack shortage(CrewOrder w) {
        if (!w.job.getBoolean("SiteShort")) return ItemStack.EMPTY;
        for (String role:slots(w.job)) {
            var a=w.job.getCompound(role);
            if (!a.contains("Short")) continue;
            var missing=NeoCivilCompat.item(a.getCompound("Short"));
            a.remove("Short");
            if (!missing.isEmpty() && a.hasUUID("Worker") && w.band.hands.containsKey(a.getUUID("Worker")))
                return missing;
        }
        w.job.remove("SiteShort");
        return ItemStack.EMPTY;
    }

    // A chunk unload or a temporary change in personal orders never transfers a
    // zone. Only an actual dismissal lets the lead take over the unbuilt part.
    static LinePlan pending(CrewOrder w,LinePlan plan) {
        byte[] zones=w.job.getByteArray(ZONES);
        var keys=slots(w.job);
        int owner=1+keys.indexOf(w.role),done=0;
        boolean valid=owner>0 && zones.length==plan.cells().size() && w.job.getInt("SiteSize")<=MAX;
        for (byte state:zones) {
            if (state<0) done++;
            if (state==0 || Math.abs(state)>keys.size()) valid=false;
        }
        if (!valid || done!=w.job.getInt("Placed")) {
            w.pause("工区记录与施工进度不符，请核对订单");
            return null;
        }
        boolean lead=owner==1;
        if (lead && w.bag.isEmpty()) {
            for (int k=1;k<keys.size();k++) {
                var mate=w.job.getCompound(keys.get(k));
                if (!mate.hasUUID("Worker") || w.band.hands.containsKey(mate.getUUID("Worker"))) continue;
                for (int i=0;i<zones.length;i++) if (zones[i]==k+1) zones[i]=1;
                w.job.putByteArray(ZONES,zones);
                w.job.getCompound(INDEX).remove(mate.getUUID("Worker").toString());
                mate.remove("Worker");
                mate.remove("Short");
                mate.putString("Load","");
                mate.putString("Message","已离队，主办接管剩余工位");
            }
        }
        if (!lead && (!w.job.getBoolean("SiteReady") || w.job.contains("Workshop") || w.job.contains("Restock"))) {
            waitFor(w,"等主办备料");
            return null;
        }
        // Let at most three new arrivals head for the same container per 10 ticks.
        // Gating starts on the first successful survey, so shortages don't create a rush.
        if (!lead && owner>3 && w.now-w.job.getLong("SiteOpened")<10L*((owner-1)/3)) {
            waitFor(w,"按工区分批取料");
            return null;
        }
        var pending=new ArrayList<LinePlan.Cell>();
        for (int i=0;i<zones.length;i++) if (zones[i]==owner) pending.add(plan.cells().get(i));
        if (pending.isEmpty() && (!lead || done<zones.length)) {
            if (!w.bag.isEmpty()) w.pause("工区余料待核对");
            else if (plan.cells().stream().anyMatch(c->new AABB(c.pos()).intersects(w.hand.getBoundingBox())))
                w.reach(LineOrders.BOX);
            else waitFor(w,lead ? "等工班完成其余工区" : "工区完工，等主办复检");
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
        if (!shared(w.job)) return true;
        // Verify every bag before releasing any actor. In particular a temporarily
        // unloaded carpenter can never be re-hired into a different live order.
        var hands=new ArrayList<HandEntity>();
        for (var role:slots(w.job)) {
            if (role.equals("A")) continue;
            var a=w.job.getCompound(role);
            if (!a.hasUUID("Worker") || !w.band.hands.containsKey(a.getUUID("Worker"))) continue;
            if (!(CrewOrders.resolve(w.level,w.band,a.getUUID("Worker")) instanceof HandEntity h) || !h.jobs.freight.isEmpty()) {
                w.pause("等待 "+a.getString("Name")+" 到场清点余料"); return false;
            }
            hands.add(h);
        }
        for (var h:hands) if (w.job.getUUID("Id").equals(h.jobs.buildId)) {
            h.jobs.buildId=null;
            h.jobs.layout=null;
        }
        for (var role:slots(w.job)) {
            if (role.equals("A")) continue;
            var a=w.job.getCompound(role);
            if (!a.hasUUID("Worker")) continue;
            a.remove("Worker");
            a.putString("Message","工区已交接");
        }
        w.job.remove(INDEX);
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
