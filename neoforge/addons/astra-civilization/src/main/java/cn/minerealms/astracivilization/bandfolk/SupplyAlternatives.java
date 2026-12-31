package cn.minerealms.astracivilization.bandfolk;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/** Compare the next feasible replenishment with an in-process recipe or a purchase.
 * A quote is read-only. Only the winning branch may request an existing rule.
 * Never invent a trade, a flight, a mine grant, or remote inventory. */
final class SupplyAlternatives {
    private final CrewOrder work;
    private final List<Candidate> sources = new ArrayList<>();
    private record Candidate(CompoundTag rule, ItemStack sample, int free, double cost) {}

    SupplyAlternatives(CrewOrder w) {
        work=w;
        if (!w.job.hasUUID("Rule") || !w.job.contains("Depot")) return;
        var office=w.book.getCompound("Office");
        var depot=w.job.getCompound("Depot");
        var local=PlanetSupply.store(w.level,w.band,PlanetSupply.pos(depot));
        if (local==null || !office.getBoolean("Run")) return;
        for (var tag:office.getList("Rules",10)) {
            var r=(CompoundTag)tag;
            if (!r.hasUUID("Id") || r.getUUID("Id").equals(w.job.getUUID("Rule")) || !depot.equals(r.getCompound("Depot"))
                    || !r.hasUUID("Issuer") || !w.band.canManage(r.getUUID("Issuer")) || ColonyGrowth.paused(r)
                    || r.getBoolean("Hold") || r.getBoolean("Done") || r.getLong("ReconsiderAfter")>w.now
                    || !r.getBoolean("Cycle") && !r.contains("Receipt")) continue;
            var item=NeoCivilCompat.item(r.getCompound("Sample"));
            if (item.isEmpty() || CrewOrder.same(item,w.product)) continue;
            int ceiling=r.getInt("Target");
            int count=CrewOrder.count(local,item);
            int free=ceiling-Math.max(count,w.reserve("仓库",item));
            if (free<=0 || HandJobs.capacity(local,item)<=0) continue;
            var at=PlanetSupply.pos(r.getCompound("Destination"));
            double cost=0;
            switch(r.getString("Mode")) {
                case "采收" -> {
                    var box=PlanetSupply.store(w.level,w.band,at);
                    if (box==null) continue;
                    free=Math.min(free,CrewOrder.count(box,item)-w.reserve("采收口",item));
                    cost=40;
                }
                case "采集" -> {
                    var seam=r.getList("Seam",10);
                    double best=Double.POSITIVE_INFINITY;
                    boolean tool=false;
                    for (var point:seam) {
                        var rock=(CompoundTag)point;
                        var tile=PlanetSupply.pos(rock);
                        if (!w.level.hasChunkAt(tile) || rock.getLong("Retry")>w.now) continue;
                        var state=w.level.getBlockState(tile);
                        if (!net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals(r.getString("Ore"))) continue;
                        if (!tool) {
                            var target=new GatherPlan.Target(tile,state.getBlock(),1);
                            for (int i=0;i<local.getContainerSize();i++) {
                                var pick=local.getItem(i);
                                if (target.accepts(pick,true) && CrewOrder.count(local,pick)>w.reserve("仓库",pick)) { tool=true;break; }
                            }
                        }
                        if (!tool) break;
                        double distance=tile.distSqr(PlanetSupply.pos(depot));
                        if (distance<best) {best=distance; at=tile;}
                    }
                    if (!Double.isFinite(best)) continue;
                    cost=160;
                }
                case "生产" -> { if (!w.book.contains("机器")) continue; cost=180; }
                case "入库","需求" -> {
                    // A receipt may wake a previously authorized route, never enlarge its target.
                    if (!r.contains("Receipt") || !r.getCompound("Receipt").hasUUID("Route")
                            || r.hasUUID("Port") && !office.getBoolean("Network")) continue;
                    cost=900;
                }
                default -> { continue; }
            }
            if (free<=0) continue;
            double distance=Math.sqrt(at.distSqr(PlanetSupply.pos(depot)));
            double history=r.getDouble("DeliveryTime");
            double predicted=estimate(cost,distance,history,r.getInt("Retries"),r.getInt("Rank"));
            sources.add(new Candidate(r,item,free,predicted));
        }
    }

    static double estimate(double base,double distance,double history,int failures,int priority) {
        double trip=base+distance*10;
        if (history>0) trip=.35*trip+.65*Math.min(24000,history);
        return trip+Math.min(4,Math.max(0,failures))*120+Math.max(0,9-priority)*4;
    }

    ProcessPlanner.Option quote(ItemStack item,int qty,ProcessPlanner.Option alternative) {
        Candidate best=null;
        for (var c:sources) {
            if (c.free<qty || !CrewOrder.same(item,c.sample)) continue;
            if (best==null || c.cost<best.cost) best=c;
        }
        // Several individually short collection barrels can cover one batch.
        // Only quote independent physical sources. Wake one at a time and
        // re-count on the next survey, since an NPC may arrive after a rival.
        var mixed=split(item,qty);
        if (mixed!=null && (best==null || mixed.cost()<best.cost)
                && (alternative==null || mixed.cost()<alternative.cost())) return mixed;
        if (best==null || alternative!=null && alternative.cost()<=best.cost) return alternative;
        var lot=new CompoundTag();
        lot.putUUID("RestockRule",best.rule.getUUID("Id"));
        String mode=best.rule.getString("Mode");
        return new ProcessPlanner.Option(lot,best.cost,mode+" "+item.getHoverName().getString()
                +" ×"+qty+" 预估成本 "+Math.round(best.cost)
                +(alternative==null?"":"，备选 "+alternative.steps()+" "+Math.round(alternative.cost())));
    }

    private ProcessPlanner.Option split(ItemStack item,int qty) {
        if (qty<2 || sources.size()<2) return null;
        var parts=new ArrayList<Candidate>();
        for (var c:sources) {
            if (c.free>=qty || !"采收".equals(c.rule.getString("Mode")) || !CrewOrder.same(item,c.sample)) continue;
            var site=c.rule.getCompound("Destination");
            if (!site.contains("At") || !work.level.dimension().location().toString().equals(site.getString("World"))) continue;
            if (parts.stream().noneMatch(v->CrewOrder.sameSite(site,v.rule.getCompound("Destination")))) parts.add(c);
        }
        if (parts.size()<2) return null;
        // Smaller collection ceilings must be visited first. Their targets are
        // absolute local counts, not permission to import that many each time.
        parts.sort(java.util.Comparator.<Candidate>comparingInt(c->c.rule.getInt("Target"))
                .thenComparingDouble(c->c.cost/c.free));
        var depot=PlanetSupply.store(work.level,work.band,PlanetSupply.pos(work.job.getCompound("Depot")));
        if (depot==null || HandJobs.capacity(depot,item)<qty) return null;
        int base=CrewOrder.count(depot,item);
        if (base<work.reserve("仓库",item)) return null; // fill the protected floor before making promises
        int pending=qty,visits=0;
        double total=0;
        for (var c:parts) {
            int amount=Math.min(c.free,c.rule.getInt("Target")-base-(qty-pending));
            if (amount<=0) continue;
            pending-=amount;
            visits++;
            total+=c.cost;
            if (pending<=0) {
                var lot=new CompoundTag();
                lot.putUUID("RestockRule",parts.get(0).rule.getUUID("Id"));
                return new ProcessPlanner.Option(lot,total,"分 "+visits+" 个采收口补 "+item.getHoverName().getString()
                        +" ×"+qty+"，每次实收入库后重算");
            }
        }
        return null;
    }

    static void activate(CrewOrder w,ProcessPlanner.Option winner) {
        var requester=FactoryOffice.rule(w.book,w.job);
        var id=winner.lot().getUUID("RestockRule");
        if (requester.isEmpty()) return;
        for (var tag:w.book.getCompound("Office").getList("Rules",10)) {
            var r=(CompoundTag)tag;
            if (!r.hasUUID("Id") || !id.equals(r.getUUID("Id")) || !r.hasUUID("Issuer") || !w.band.canManage(r.getUUID("Issuer"))
                    || !r.getCompound("Depot").equals(w.job.getCompound("Depot"))) continue;
            if (r.getLong("AskedUntil")<=w.now) {
                r.putLong("After",w.now);
                r.putLong("AskedUntil",w.now+400);
                r.putLong("ReconsiderAfter",w.now+800);
                r.putString("Note","收到产线补料请求");
                if (r.contains("Receipt")) r.putBoolean("Restocking",true);
            }
            requester.putString("SourceChoice",winner.steps());
            w.job.putString("SupplyChain",winner.steps());
            w.actor.putString("LastAlert",winner.steps());
            return;
        }
    }
}
