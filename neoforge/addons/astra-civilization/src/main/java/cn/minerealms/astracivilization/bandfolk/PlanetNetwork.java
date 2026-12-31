package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/** Round-robin one demand at a time. Only port identities and decisions cross worlds, never items. */
final class PlanetNetwork {
    private PlanetNetwork() {}
    // The flight's 80-tick lease can expire halfway through unloading or a
    // builder's 300-tick obstacle backoff. Only a NEW receipt can extend the
    // loaded depot's entity-ticking window. Polling and reload cannot renew it.
    private static final net.minecraft.server.level.TicketType<net.minecraft.world.level.ChunkPos> UNLOAD =
            net.minecraft.server.level.TicketType.create("bandfolk_unload",
                    Comparator.comparingLong(net.minecraft.world.level.ChunkPos::toLong),1200);

    // A newly arrived crew can outlive the ordinary unloading window while
    // a blocked cell is being refunded. Grant one finite handover per landing.
    private static final int HANDOVER_TICKS=2000;
    private static final net.minecraft.server.level.TicketType<net.minecraft.world.level.ChunkPos> HANDOVER =
            net.minecraft.server.level.TicketType.create("bandfolk_handover",
                    Comparator.comparingLong(net.minecraft.world.level.ChunkPos::toLong),HANDOVER_TICKS);

    static void handover(ServerLevel level,CompoundTag request,long now) {
        var chunk=new net.minecraft.world.level.ChunkPos(PlanetSupply.pos(request.getCompound("Depot")));
        level.getChunkSource().addRegionTicket(HANDOVER,chunk,2,chunk);
        request.putLong("UnloadUntil",now+HANDOVER_TICKS);
    }

    private record Offer(CompoundTag rule,int score,DispatchEstimate.Choice forecast) {}

    // Residents may advise and handle public deliveries, never withdraw from
    // private stores or place blocks. Their normal route and work memories apply.
    record Adviser(net.minecraft.world.entity.PathfinderMob mob,CrewBrain brain) {
        int cost(net.minecraft.core.BlockPos at,String task) {
            return (int)Math.round(Math.max(-40,Math.min(40,brain.cost(mob,at,task,null))));
        }
    }

    static Adviser adviser(ServerLevel level,Band band,CompoundTag request,net.minecraft.core.BlockPos at) {
        var board=band.workOrder.getCompound("Responders");
        if (board.isEmpty()) return null;
        var brain=new CrewBrain(request,level.getGameTime());
        Adviser selected=null;
        double best=Double.POSITIVE_INFINITY;
        for (var key:board.getAllKeys()) {
            if (!board.hasUUID(key) || !(level.getEntity(board.getUUID(key)) instanceof net.minecraft.world.entity.PathfinderMob mob)
                    || mob instanceof HandEntity || !at.closerToCenterThan(mob.position(),24) || Response.onDuty(mob)
                    || mob.getHealth()<mob.getMaxHealth()*.5f) continue;
            var kit=mob.getPersistentData().getCompound(Response.KEY);
            if (!kit.hasUUID("Team") || !band.commander.equals(kit.getUUID("Team")) || !kit.hasUUID("Issuer")
                    || !band.canManage(kit.getUUID("Issuer")) || !Response.willing(level,mob,band)
                    || !Response.safe(level,mob.blockPosition(),mob)) continue;
            double cost=brain.cost(mob,at,"调度",null);
            if (cost<best) { best=cost;selected=new Adviser(mob,brain); }
        }
        return selected;
    }

    private static void feedback(ServerLevel level,CompoundTag r,boolean ok) {
        if (!r.hasUUID("Adviser") || !(level.getEntity(r.getUUID("Adviser")) instanceof net.minecraft.world.entity.PathfinderMob m)) return;
        new CrewBrain(r,level.getGameTime()).feedback(m,PlanetSupply.pos(r.getCompound("Destination")),"调度/"+r.getString("SourceWorld"),ok);
    }

    static boolean bound(CompoundTag r) {
        return r.hasUUID("Port") && (r.contains("Freight") || r.getCompound("Receipt").hasUUID("Route"));
    }

    static ServerLevel world(ServerLevel context,CompoundTag point) {
        var key=ResourceLocation.tryParse(point.getString("World"));
        return key==null?null:context.getServer().getLevel(ResourceKey.create(Registries.DIMENSION,key));
    }

    static CompoundTag port(ServerLevel level,Band band,CompoundTag r,CompoundTag request) {
        if (level==null) return new CompoundTag();
        request.putUUID("Id",r.getUUID("Id"));
        if (r.hasUUID("Port")) request.putUUID("Port",r.getUUID("Port"));
        return FactoryOffice.query("factoryNetwork",level,PlanetSupply.pos(r.getCompound("Destination")),
                band.commander,NeoCivilCompat.item(r.getCompound("Sample")),request);
    }

    static void freeze(ServerLevel context,Band band,CompoundTag r) {
        var request=r.getCompound("Receipt").copy();
        if (!request.hasUUID("Sender")) return;
        r.putBoolean("Requote",true);
        request.putBoolean("StopNew",true);
        port(world(context,r.getCompound("Depot")),band,r,request);
        for (var raw:band.workOrder.getCompound("Office").getList("Rules",10)) {
            var s=(CompoundTag)raw;
            if (s.hasUUID("Port") && request.getUUID("Sender").equals(s.getUUID("Port"))) s.putBoolean("Hold",true);
        }
    }

    private static boolean busy(Band band,CompoundTag rule) {
        for (var job:FactoryFleet.jobs(band.workOrder.getCompound("Job")))
            if (job.getBoolean("Active") && job.hasUUID("Rule") && job.getUUID("Rule").equals(rule.getUUID("Id"))) return true;
        return false;
    }

    static void tick(ServerLevel context,Band band,CompoundTag office,long now) {
        if (!office.contains("Network")) return;
        var rows=office.getList("Rules",10);
        if (rows.isEmpty()) return;
        for (int i=0;i<rows.size();i++) {
            int index=Math.floorMod(office.getInt("Cursor")+i,rows.size());
            var r=rows.getCompound(index);
            if (!"需求".equals(r.getString("Mode")) || !office.getBoolean("Run") && !bound(r)) continue;
            office.putInt("Cursor",(index+1)%rows.size());
            var selected=DispatchEstimate.first(context,band,office,r,now);
            balance(context,band,office,selected,now);
            DispatchEstimate.tried(selected,now);
            BandData.get(context).setDirty();
            break;
        }
    }

    // A signed receipt is evidence of real movement. Quarantine only the
    // reverse edge for the same team, physical depots and exact product.
    static boolean reversed(CompoundTag office,CompoundTag from,CompoundTag to,ItemStack sample,long now) {
        for (var raw:office.getList("Rules",10)) {
            var other=(CompoundTag)raw;
            if (!"需求".equals(other.getString("Mode")) || !other.contains("ReceivedAt")) continue;
            long elapsed=now-other.getLong("ReceivedAt");
            if (elapsed>=0 && elapsed<1200 && sameDepot(other.getCompound("Depot"),from)
                    && sameDepot(other.getCompound("ReceivedFrom"),to)
                    && CrewOrder.same(sample,NeoCivilCompat.item(other.getCompound("Sample")))) return true;
        }
        return false;
    }

    private static boolean sameDepot(CompoundTag a,CompoundTag b) {
        return a.contains("At") && b.contains("At") && a.getLong("At")==b.getLong("At")
                && a.getString("World").equals(b.getString("World"));
    }

    private static void balance(ServerLevel context,Band band,CompoundTag office,CompoundTag r,long now) {
        var dest=r.getCompound("Depot");
        var level=world(context,dest);
        var receipt=r.getCompound("Receipt");
        var offers=office.getList("Rules",10);
        CompoundTag old=null;
        if (receipt.hasUUID("Sender")) for (var raw:offers) {
            var offer=(CompoundTag)raw;
            if (offer.hasUUID("Port") && receipt.getUUID("Sender").equals(offer.getUUID("Port"))) old=offer;
        }
        var bag=port(level,band,r,receipt.copy());
        if (!bag.hasUUID("Port") || bag.getBoolean("Occupied")) {
            r.putString("Note","等待收货口上线或人工核对航线"); return;
        }
        FreightTerms.settle(r,old,bag.getLong("Signed"),now);
        if (old!=null) ColonyMigration.reconcile(level,band,office,r,old,bag,now);
        if (bag.getLong("Signed")>r.getLong("Evaluated")) {
            if (old!=null) {
                feedback(level,r,true);
                r.putLong("ReceivedAt",now);
                r.put("ReceivedFrom",old.getCompound("Depot").copy());
                var depot=PlanetSupply.pos(dest);
                if (office.getBoolean("Network") && band.canManage(r.getUUID("Issuer"))
                        && band.canManage(dest.getUUID("Issuer")) && level.hasChunkAt(depot)
                        && PlanetSupply.store(level,band,depot)!=null) {
                    var chunk=new net.minecraft.world.level.ChunkPos(depot);
                    level.getChunkSource().addRegionTicket(UNLOAD,chunk,2,chunk);
                    r.putLong("UnloadUntil",Math.max(r.getLong("UnloadUntil"),now+1200));
                }
            }
            r.putLong("Evaluated",bag.getLong("Signed"));
        }
        if (office.getBoolean("Network") && now<r.getLong("UnloadUntil")
                && level.hasChunkAt(PlanetSupply.pos(dest))) level.resetEmptyTime();
        r.putLong("Signed",bag.getLong("Signed"));
        if (bag.getBoolean("Busy") || busy(band,r) || old!=null && busy(band,old)) return;
        if (!office.getBoolean("Network") || !office.getBoolean("Run")) {
            if (old!=null) release(level,band,r,old);
            r.putString("Note","自动联运或工厂停派"); return;
        }
        boolean bounded=r.contains("Terms") || r.contains("Pact");
        boolean stop=FreightTerms.frozen(band,r,now) || !FreightTerms.allowed(band,r)
                || !FreightTerms.allowed(band,dest);
        if (old!=null && bounded && bag.getInt("Available")>0 && !stop && !r.getBoolean("Requote")) {
            old.putBoolean("Hold",true);
            r.putString("Note","已到货 "+bag.getInt("Available")+"，等待授权入库");
            return;
        }
        if (old!=null && (stop || r.getBoolean("Requote") || !FreightTerms.allowed(band,old)
                || !FreightTerms.allowed(band,old.getCompound("Depot"))
                || r.contains("Terms") && (r.getCompound("Terms").getInt("Pending")==0
                || !FreightTerms.allowed(band,old.getCompound("Quote"))))) {
            release(level,band,r,old);
            return;
        }
        if (stop) { r.putString("Note","合同暂停、到期、预算用完或授权已变，已停派"); return; }
        var town=ColonyCharter.town(office,dest);
        if (town!=null && (town.getCompound("Passengers").hasUUID("Demand")
                && r.getUUID("Id").equals(town.getCompound("Passengers").getUUID("Demand")) || ColonyCare.hold(level,band))) return;
        if (ColonyGrowth.paused(r) || !band.canManage(r.getUUID("Issuer")) || !band.canManage(dest.getUUID("Issuer"))) return;
        var local=PlanetSupply.store(level,band,PlanetSupply.pos(dest));
        if (local==null) { r.putString("Note","收货仓库未就绪"); return; }
        var item=NeoCivilCompat.item(r.getCompound("Sample"));
        int stockHere=CrewOrder.count(local,item);
        int need=PlanetSupply.missing(band,r,item,stockHere);
        int waiting=bag.getInt("Available");
        if (old!=null) old.putBoolean("Hold",need<=waiting || HandJobs.capacity(local,item)<1);
        if (need<=waiting || HandJobs.capacity(local,item)<1) {
            if (old!=null && need==0 && now>=r.getLong("Review")) release(level,band,r,old);
            if (old==null) r.putString("Note",need==0?"储备充足":"等待入库或腾出空间");
            return;
        }
        // Settled stock may be in the builder's bag. Never order a replacement for it.
        for (var job:FactoryFleet.jobs(band.workOrder.getCompound("Job")))
            if (job.getBoolean("Active") && dest.equals(job.getCompound("Depot"))
                    && !job.contains("Freight")) return;
        var candidates=new ArrayList<Offer>();
        CompoundTag upstream=null;
        String reverse=null;
        int bestRank=-1;
        var dock=PlanetSupply.pos(r.getCompound("Destination"));
        var adviser=adviser(level,band,r,dock);
        int requested=(int)Math.min(128L,(long)need-waiting+(bounded?bag.getInt("BufferGap"):0));
        boolean failed=Set.of("carrier_offline","carrier_busy","freighter_power","me_offline","source_offline")
                .contains(bag.getString("Status"));
        for (var raw:offers) {
            var s=(CompoundTag)raw;
            var mark=s.getCompound("Depot");
            if (!"供给".equals(s.getString("Mode")) || ColonyGrowth.paused(s) || s!=old && s.contains("Freight")
                    || mark.getString("World").equals(dest.getString("World")) || busy(band,s)
                    || !band.canManage(s.getUUID("Issuer")) || !band.canManage(mark.getUUID("Issuer"))
                    || !CrewOrder.same(item,NeoCivilCompat.item(s.getCompound("Sample")))) continue;
            if (r.contains("Pact") && !s.getUUID("Id").equals(r.getCompound("Pact").getUUID("Supply"))) continue;
            if (r.contains("Terms") && (!FreightTerms.allowed(band,s.getCompound("Quote"))
                    || FreightTerms.size(r,s,requested)==0)) continue;
            if (s!=old && reversed(office,mark,dest,item,now)) {
                reverse="刚签收同种物资，暂缓反向运输 "+mark.getString("World")+" "+PlanetSupply.pos(mark).toShortString()
                        +" → "+dest.getString("World")+" "+PlanetSupply.pos(dest).toShortString()+"，请核对两地保留量";
                continue;
            }
            var from=world(context,mark);
            if (from==null) continue;
            var stock=PlanetSupply.store(from,band,PlanetSupply.pos(mark));
            if (stock==null) continue;
            var probe=new CompoundTag();
            probe.putUUID("Port",s.getUUID("Port"));
            probe.putUUID("Id",r.getUUID("Id"));
            var state=FactoryOffice.query("factoryNetwork",from,PlanetSupply.pos(s.getCompound("Destination")),band.commander,item,probe);
            if (!state.getBoolean("Sending") || state.getBoolean("Occupied")) continue;
            int usable=Math.max(0,CrewOrder.count(stock,item)-Math.max(PlanetSupply.keep(band.workOrder,s,item),
                    CrewOrder.reserve(band.workOrder,"仓库",item)));
            int staged=state.getInt("Available");
            boolean factory=PlanetSupply.view(band.workOrder,s).contains("机器");
            if (usable+staged==0 && !factory) {
                if (old==null && s.getInt("Rank")>bestRank) {
                    var candidate=ColonyGrowth.upstream(band,s,item);
                    if (candidate!=null) { upstream=candidate;bestRank=s.getInt("Rank"); }
                }
                continue;
            }
            int score=500*Math.min(requested,staged)/requested+400*Math.min(requested,usable+staged)/requested
                    +s.getInt("Rank")*10+(factory?20:0)-Math.min(4,s.getInt("Retries"))*80;
            if (adviser!=null) score-=adviser.cost(dock,"调度/"+mark.getString("World"));
            if (s==old) score+=failed?-500:now<r.getLong("Review")?1000:30;
            score+=FreightTerms.adjust(r,s,stockHere+waiting);
            var estimate=DispatchEstimate.compare(r,s,requested,staged,usable,score);
            candidates.add(new Offer(s,bounded?estimate.score():score,estimate));
        }
        if (candidates.isEmpty() && upstream!=null) {
            ColonyGrowth.request(upstream,requested,now);
            r.putString("Note","等待授权货源提前备料 "+requested);
            return;
        }
        candidates.sort(Comparator.comparingInt(Offer::score).reversed());
        for (var candidate:candidates) {
            var s=candidate.rule;
            if (s==old && !failed) return;
            var request=receipt.copy();
            request.putUUID("Pick",s.getUUID("Port"));
            int batch=bounded?FreightTerms.size(r,s,requested):Math.min(128,need);
            request.putInt("Amount",batch);
            if (bounded) {
                request.putBoolean("BoundLot",true);
                long end=r.contains("Terms")?r.getCompound("Terms").getLong("Expires"):Long.MAX_VALUE;
                if (r.contains("Pact")) end=Math.min(end,r.getCompound("Pact").getLong("Expires"));
                request.putLong("DispatchUntil",end);
            }
            if (s==old) request.putUUID("Avoid",receipt.getUUID("Ship"));
            var picked=port(level,band,r,request);
            if (!picked.hasUUID("Route")) continue;
            if (old!=null) {
                feedback(level,r,false);
                detach(old);
                r.putInt("Changes",r.getInt("Changes")+1);
            }
            r.remove("DockBalance");
            FreightTerms.start(r,s,picked,batch,now);
            if (bounded) r.putString("DispatchPlan",DispatchEstimate.describe(candidate.forecast())
                    +"，可用方案 "+candidates.size()+" 个，签收以实物为准");
            var point=s.getCompound("Destination");
            var freight=picked.copy();
            freight.putString("World",point.getString("World"));
            freight.putLong("At",point.getLong("At"));
            s.put("Freight",freight);
            s.putInt("Target",picked.getInt("Target"));
            s.putInt("Min",1);
            s.putLong("After",now+40);
            s.putString("Note","供给 "+dest.getString("World"));
            r.put("Receipt",picked);
            r.putString("SourceWorld",point.getString("World"));
            if (adviser!=null) {
                r.putUUID("Adviser",adviser.mob.getUUID());
                r.putString("Planner",adviser.mob.getName().getString());
            } else { r.remove("Planner");r.remove("Adviser"); }
            r.putString("Source",point.getString("World")+" "+PlanetSupply.pos(point).toShortString());
            r.putLong("Review",now+240);
            r.putLong("After",now+40);
            r.putString("Note","已配货船，等待装运");
            return;
        }
        r.putString("Note",reverse!=null && candidates.isEmpty()?reverse:r.contains("Terms") && candidates.isEmpty()
                ?"请核对货源报价、预算、授权和库存":"等待可用货源、已服役货船和港口，缺 "+requested);
    }

    private static void detach(CompoundTag offer) {
        offer.remove("Freight");
        offer.remove("Retries");
        offer.remove("Hold");
        offer.putString("Note","可调度");
    }

    private static void release(ServerLevel level,Band band,CompoundTag r,CompoundTag old) {
        var request=r.getCompound("Receipt").copy();
        request.putBoolean("Release",true);
        var settled=port(level,band,r,request);
        if (!settled.getBoolean("Released")) return;
        // Disconnect the carrier, not custody of cargo already signed into the public receiver.
        if (r.contains("Pact") || r.contains("Terms")) FreightTerms.detachReceipt(r,settled);
        detach(old);
        FreightTerms.finish(r);
        r.put("Receipt",new CompoundTag());
        r.putString("Note","航次已结清");
    }
}
