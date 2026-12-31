package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.EventHooks;
import cn.minerealms.astracivilization.storage.NpcStorageLids;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/** Telling three colleagues the same thing does not make three witnesses.
 * The dispatch board stores bounded facts, not ownership, leases or stock. */
final class StockInquiry {
    private static final String OPEN="StockInquiry", RECORDS="StockReports";
    private static final Set<String> SITES=Set.of("仓库","仓库2","仓库3","原料箱","交付箱","协作箱","建材箱");
    private StockInquiry() {}

    static boolean report(CompoundTag file,UUID origin,long seen,int amount,boolean direct,String label) {
        if (amount<0 || file.hasUUID("Witness") && (file.getLong("Seen")>seen
                || file.getLong("Seen")==seen && (file.getUUID("Witness").equals(origin) || !direct))) return false;
        if (!direct) {
            if (file.hasUUID("Heard") && file.getLong("Told")>=seen) return false;
            file.putUUID("Heard",origin);
            file.putLong("Told",seen);
            file.putInt("Claim",amount);
            return true;
        }
        if (file.hasUUID("Witness") && amount!=file.getInt("Count")) {
            file.putInt("Before",file.getInt("Count"));
            file.putLong("BeforeAt",file.getLong("Seen"));
            file.putString("BeforeWho",file.getString("Name"));
        }
        if (file.hasUUID("Heard") && file.getLong("Told")<=seen) {
            file.putBoolean("Corrected",file.getInt("Claim")!=amount);
            file.remove("Heard");
        }
        file.putUUID("Witness",origin);
        file.putLong("Seen",seen);
        file.putString("Name",label.substring(0,Math.min(48,label.length())));
        file.putInt("Count",amount);
        return true;
    }

    private static CompoundTag entry(Band team,String site,CompoundTag mark,ItemStack sample) {
        var book=team.workOrder;
        var records=book.getCompound(RECORDS);
        var file=records.getCompound(site);
        if (!file.getCompound("Mark").equals(mark) || !CrewOrder.same(sample,NeoCivilCompat.item(file.getCompound("Item")))) {
            file=new CompoundTag();
            file.put("Item",sample.copyWithCount(1).save(NeoCivilCompat.REGISTRIES));
            file.put("Mark",mark.copy());
            records.put(site,file);
            book.put(RECORDS,records);
        }
        return file;
    }

    static void observe(CrewOrder w,String site,int stock) {
        if (!SITES.contains(site) || w.job.contains("Depot") || !WorkshopRecipes.plain(w.product)) return;
        var mark=w.book.getCompound(site);
        if (!mark.contains("At") || !mark.getString("World").equals(w.level.dimension().location().toString())) return;
        var file=entry(w.band,site,mark,w.product);
        report(file,w.hand.getUUID(),w.now,stock,true,w.hand.getName().getString());
        var q=w.book.getCompound(OPEN);
        if (q.getBoolean("Active") && q.getCompound("Mark").equals(mark) && CrewOrder.same(w.product,NeoCivilCompat.item(q.getCompound("Item")))
                && w.band.canManage(q.getUUID("Issuer"))) finish(w.level,q,file);
    }

    static String request(ServerPlayer player,Band team,String[] args) {
        String key=args.length==1?"仓库":args[1];
        var sample=player.getMainHandItem();
        var book=team.workOrder;
        var mark=book.getCompound(key);
        if (args.length>2 || !SITES.contains(key) || !WorkshopRecipes.plain(sample) || !mark.contains("At")
                || !team.canManage(player.getUUID()) || player.isSpectator() || !player.isAlive())
            return "请手持普通样品，指定已登记的仓库、交付箱、原料箱、建材箱或协作箱";
        if (mark.hasUUID("Issuer") && !team.canManage(mark.getUUID("Issuer"))) return "登记已失效，不读取库存";
        var level=PlanetNetwork.world(player.serverLevel(),mark);
        if (level==null || level!=player.serverLevel()) return "请到仓库所在维度核实，不跨维度查探";
        long now=level.getGameTime();
        var previous=book.getCompound(OPEN);
        if (previous.getBoolean("Active") && previous.getLong("Expires")>now
                && previous.hasUUID("Issuer") && team.canManage(previous.getUUID("Issuer")))
            return "正在核实 "+previous.getString("Site")+"，不重复派人。"+summary(team,now);
        var q=new CompoundTag();
        q.put("Mark",mark.copy());
        q.put("Item",sample.copyWithCount(1).save(NeoCivilCompat.REGISTRIES));
        q.putUUID("Issuer",player.getUUID());
        q.putString("Site",key);
        q.putLong("Expires",now+1200);
        q.putBoolean("Active",true);
        var file=entry(team,key,mark,sample);
        for (var job:FactoryFleet.jobs(book.getCompound("Job"))) {
            if (job.contains("Depot") || !FreightTerms.allowed(team,job)
                    || !CrewOrder.same(sample,NeoCivilCompat.item(job.getCompound("Product")))) continue;
            var note=job.getCompound("Evidence").getCompound(key);
            if (note.hasUUID("Who") && note.getLong("At")==mark.getLong("At")
                    && note.getString("World").equals(mark.getString("World")) && note.getLong("Seen")<=now)
                report(file,note.getUUID("Who"),note.getLong("Seen"),note.getInt("Stock"),false,"");
        }
        book.put(OPEN,q);
        select(level,team,q);
        BandData.get(level).setDirty();
        return summary(team,now);
    }

    private static boolean available(ServerLevel level,Band team,HandEntity hand) {
        return CrewOrders.eligible(hand,team) && !hand.jobs.pursuingWork() && hand.jobs.gatherId==null
                && !CrewOrder.assigned(level,hand) && hand.getTarget()==null && hand.hunger()<80
                && !hand.isSleeping() && !hand.isNoAi() && hand.getHealth()>=hand.getMaxHealth()*.5f
                && (Response.safe(level,hand.blockPosition(),hand) || CrewSpace.air(hand)>60);
    }

    private static void select(ServerLevel level,Band team,CompoundTag q) {
        var at=PlanetSupply.pos(q.getCompound("Mark"));
        long now=level.getGameTime();
        q.putLong("Recheck",now+60);
        q.remove("Worker");
        if (!level.hasChunkAt(at)) { q.putString("State","区块未加载，不视为空仓"); return; }
        if (HandStorage.forOrder(level,team,at)==null || !CrewSpace.mayUse(level,at,team.commander)) {
            q.putString("State","仓口不可用或权限不足，未清点"); return;
        }
        var candidates=level.getEntitiesOfClass(HandEntity.class,new AABB(at).inflate(32),
                h->team.hands.containsKey(h.getUUID()) && available(level,team,h));
        var costs=new HashMap<UUID,Double>();
        candidates.removeIf(h->{
            double cost=DockRoute.inspection(level,h,at,h.blockPosition());
            costs.put(h.getUUID(),cost);
            return !Double.isFinite(cost);
        });
        candidates.sort(Comparator.comparingDouble(h->costs.get(h.getUUID())));
        for (int i=0;i<Math.min(3,candidates.size());i++) {
            var h=candidates.get(i);
            if (!HandStorage.unlocks(level,at,h) || h.brain.routeDeferred(at)) continue;
            if (!HandStorage.inReach(level,h,at)) {
                var path=HandStorage.approach(level,h,at);
                if (path==null || !path.canReach()) continue;
            }
            q.putUUID("Worker",h.getUUID());
            q.putString("State",h.getName().getString()+" 去现场查证");
            q.putLong("Recheck",now+120);
            return;
        }
        q.putString("State",candidates.isEmpty()?"等附近空闲的受雇伙计":"暂时无安全通路或缺钥匙，不视为空仓");
    }

    private static void finish(ServerLevel level,CompoundTag q,CompoundTag file) {
        q.putString("State",file.getInt("Count")==0?"已确认箱内没有这种物品":"已复点实物");
        q.putBoolean("Active",false);
        q.remove("Worker");
        q.put("Proof",file.copy());
        BandData.get(level).setDirty();
    }

    static void review(ServerLevel level,Band team) {
        var book=team.workOrder;
        if (!book.contains(OPEN)) return;
        var q=book.getCompound(OPEN);
        if (!q.getBoolean("Active")) return;
        long now=level.getGameTime();
        var mark=q.getCompound("Mark");
        if (!valid(team,q) || now>=q.getLong("Expires")) {
            q.putBoolean("Active",false);
            String last=q.getString("State");
            q.putString("State",valid(team,q)?"未能核实，已停止。超时前"+last:"登记或指挥权限已变，停止核实");
            q.remove("Worker");
            BandData.get(level).setDirty();
            return;
        }
        if (now<q.getLong("Recheck")) return;
        var where=PlanetNetwork.world(level,mark);
        if (where==null) return;
        select(where,team,q);
        BandData.get(level).setDirty();
    }

    private static boolean valid(Band team,CompoundTag q) {
        var mark=q.getCompound("Mark");
        return FreightTerms.allowed(team,q) && (!mark.hasUUID("Issuer") || FreightTerms.allowed(team,mark))
                && mark.equals(team.workOrder.getCompound(q.getString("Site")));
    }

    static boolean visit(ServerLevel level,Band team,HandEntity h) {
        if (!team.workOrder.contains(OPEN)) return false;
        var q=team.workOrder.getCompound(OPEN);
        if (!q.getBoolean("Active") || !q.hasUUID("Worker") || !h.getUUID().equals(q.getUUID("Worker"))
                || !valid(team,q) || level.getGameTime()>=q.getLong("Expires") || !available(level,team,h)
                || PlanetNetwork.world(level,q.getCompound("Mark"))!=level || !EventHooks.canEntityGrief(level,h)) return false;
        var at=PlanetSupply.pos(q.getCompound("Mark"));
        if (!Double.isFinite(DockRoute.inspection(level,h,at,h.blockPosition()))) return false;
        if (!HandStorage.inReach(level,h,at)) {
            h.brain.walkToStorage(at,1);
            return true;
        }
        var box=HandStorage.forOrder(level,team,at);
        if (box==null || !HandStorage.unlocks(level,at,h) || !CrewSpace.mayUse(level,at,team.commander)) {
            q.putString("State","现场无权开箱，库存未知");q.remove("Worker");return false;
        }
        if (!HandJobs.turn(level,at,h)) return true;
        var sample=NeoCivilCompat.item(q.getCompound("Item"));
        var file=entry(team,q.getString("Site"),q.getCompound("Mark"),sample);
        h.getNavigation().stop();
        NpcStorageLids.open(level,at,h);
        ZombieChestOwnership.recordUse(level,at);
        report(file,h.getUUID(),level.getGameTime(),CrewOrder.count(box,sample),true,h.getName().getString());
        finish(level,q,file);
        return true;
    }

    static String summary(Band team,long now) {
        var book=team.workOrder;
        var q=book.getCompound(OPEN);
        if (q.isEmpty()) return "";
        if (!valid(team,q)) return "上次查证的权限或地点已变，不显示库存";
        String site=q.getString("Site");
        var proof=q.getCompound("Proof");
        var note=q.getCompound("Item");
        String result=site+" · "+NeoCivilCompat.item(note).getHoverName().getString()+" · "+q.getString("State");
        if (q.getBoolean("Active")) {
            var file=book.getCompound(RECORDS).getCompound(site);
            if (file.hasUUID("Heard")) result+="，口信待证，不计现货";
        }
        if (proof.hasUUID("Witness")) {
            long age=Math.max(0,now-proof.getLong("Seen"));
            result+="，"+proof.getString("Name")+" "+age/20+" 秒前亲见 "+proof.getInt("Count")+" 件"
                    +(proof.contains("Before")?"，前次 "+proof.getInt("Before")+" 件":"")
                    +(proof.getBoolean("Corrected")?"，已纠正旧口信":"")+(age>1200?"，信息过期":"");
        }
        return result;
    }
}
