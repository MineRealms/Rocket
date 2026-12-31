package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import static cn.minerealms.astracivilization.bandfolk.PlanetSupply.pos;

/** Local resource jobs use the ordinary saved freight bag. A rule records intent, never a second inventory. */
final class ColonyCycle {
    private ColonyCycle() {}
    static final Set<String> MODES=Set.of("采收","采集","生产");
    static final Set<String> FACILITIES=Set.of("值守站","避难点","应急箱");

    static CompoundTag local(CompoundTag root,ServerLevel level) {
        return root.getCompound("Office").getCompound("Bases").getCompound(level.dimension().location().toString());
    }

    static String authorize(ServerPlayer player,BandData.Band band,CompoundTag base,CompoundTag r,BlockPos at) {
        var level=player.serverLevel();
        var depot=pos(r.getCompound("Depot"));
        String mode=r.getString("Mode");
        if (mode.equals("生产")) {
            if (!depot.equals(at)) return "请对准本地仓库登记生产目标";
        } else if (mode.equals("采收")) {
            if (depot.equals(at) || PlanetSupply.store(level,band,at)==null || PlanetSupply.claimed(band,level,at))
                return "请对准独立的采矿机输出木桶";
            for (var other:BandData.get(level).bands()) if (other!=band && PlanetSupply.claimed(other,level,at))
                return "该木桶已被其他基地登记";
        } else {
            // The two endpoints seal a finite set, never resurvey after construction or restart.
            var corner=base.getCompound("Survey");
            if (!corner.isEmpty() && !player.getUUID().equals(corner.getUUID("Issuer"))) return "请先重新登记采区起点";
            var first=corner.isEmpty()?at:pos(corner);
            if (Math.abs(first.getX()-at.getX())>7 || Math.abs(first.getY()-at.getY())>7
                    || Math.abs(first.getZ()-at.getZ())>7) return "采区长宽高各不超过 8 格";
            var state=level.getBlockState(at);
            if (GatherPlan.grade(state)==null) return "请对准目标矿石，手持掉落物样品";
            var list=new ListTag();
            for (var p:BlockPos.betweenClosed(first,at)) {
                if (!level.hasChunkAt(p) || !p.closerThan(depot,32)) return "采区须已加载且在仓库 32 格内";
                if (!level.getBlockState(p).is(state.getBlock())) continue;
                if (!GatherPlan.allowed(level,player,p) || !CrewSpace.mayUse(level,p,band.commander))
                    return "无权开采 "+p.toShortString();
                if (list.size()>=64) return "每条规则最多授权 64 块同种矿石";
                var point=new CompoundTag();
                point.putLong("At",p.asLong());
                list.add(point);
            }
            r.put("Seam",list);
            r.putString("Ore",BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
        }
        r.putBoolean("Cycle",true);
        return null;
    }

    // An unfulfilled recipe can wake one compatible upstream rule. Never spend past its authorized ceiling.
    static void request(CrewOrder w,List<Ingredient> missing) {
        if (missing.isEmpty() || !w.job.contains("Depot")) return;
        for (var raw:w.book.getCompound("Office").getList("Rules",10)) {
            var r=(CompoundTag)raw;
            if (!r.getBoolean("Cycle") || !r.hasUUID("Id") || r.getBoolean("Hold") || r.getBoolean("Done")
                    || !r.hasUUID("Issuer") || !w.band.canManage(r.getUUID("Issuer"))
                    || r.getLong("ReconsiderAfter")>w.now || ColonyGrowth.paused(r) || !r.getCompound("Depot").equals(w.job.getCompound("Depot"))
                    || r.getUUID("Id").equals(w.job.getUUID("Rule")) || r.getLong("AskedUntil")>w.now) continue;
            var item=NeoCivilCompat.item(r.getCompound("Sample"));
            if (missing.stream().noneMatch(i->i.test(item.copyWithCount(64)))) continue;
            r.putLong("AskedUntil",w.now+400);
            r.putLong("ReconsiderAfter",w.now+800);
            r.putLong("After",w.now);
            r.putString("Note","收到产线补料请求");
            return;
        }
    }

    static boolean ready(CompoundTag rule,int count,Container box,ItemStack sample,long now) {
        int target=rule.getInt("Target");
        if (count>=target) rule.remove("Refilling");
        if (count<ColonyGrowth.trigger(rule,rule.getInt("Min")) || count<target && rule.getLong("AskedUntil")>now)
            rule.putBoolean("Refilling",true);
        if (!rule.getBoolean("Refilling")) { rule.putString("Note","本地储备充足");return false; }
        if (HandJobs.capacity(box,sample)==0) { rule.putString("Note","仓库已满");return false; }
        if (rule.contains("Seam") && rule.getList("Seam",10).isEmpty()) {
            rule.putString("Note","已授权矿点耗尽，请登记新矿区");return false;
        }
        return true;
    }

    static boolean step(CrewOrder w,CompoundTag rule) {
        var mode=rule.getString("Mode");
        if (mode.equals("生产")) {
            // Warehouse and destination coincide. Do not shuttle the existing stock back to itself.
            if (!w.stage().equals("清点")) return false;
            var box=w.box("仓库");
            if (box==null) return true;
            int count=CrewOrder.count(box,w.product);
            int need=Math.max(0,rule.getInt("Target")-count);
            w.job.putInt("Need",need);
            rule.putInt("Local",count);
            if (need==0) w.complete(); else w.stage("巡检");
            return true;
        }
        if (w.stage().equals("采集归库")) {
            var box=w.box("仓库");
            if (box==null) return true;
            for (int i=0;i<w.bag.getContainerSize();i++) {
                if (w.bag.getItem(i).isEmpty()) continue;
                w.put(box,i,64);
                if (!w.bag.getItem(i).isEmpty()) { w.pause("仓库已满，原货留在身上");return true; }
            }
            int after=CrewOrder.count(box,w.product);
            rule.putInt("Local",after);
            String result=w.job.getString("Reason");
            PlanetSupply.finish(w,rule,result.isEmpty()?"已归库 "+after:result);
            if (!result.isEmpty()) rule.putLong("After",w.now+240);
            return true;
        }
        if (mode.equals("采收")) transfer(w,rule);
        else mine(w,rule);
        return true;
    }

    private static void back(CrewOrder w,String reason) {
        w.job.putString("Reason",reason);
        w.stage("采集归库");
    }

    private static void transfer(CrewOrder w,CompoundTag r) {
        if (!w.bag.isEmpty()) { back(w,"");return; }
        var dest=PlanetSupply.store(w.level,w.band,pos(r.getCompound("Depot")));
        int missing=r.getInt("Target")-CrewOrder.count(dest,w.product);
        if (missing<=0) { PlanetSupply.finish(w,r,"采收目标已满足");return; }
        var at=pos(r.getCompound("Destination"));
        if (PlanetSupply.store(w.level,w.band,at)==null) { PlanetSupply.finish(w,r,"采收口不可用");return; }
        var source=w.box("采收口");
        if (source==null) return;
        int quantity=Math.min(missing,HandJobs.capacity(dest,w.product));
        int moved=w.take("采收口",source,w.product,quantity,0);
        if (moved==0) { PlanetSupply.finish(w,r,"等待采矿机输出");r.putLong("After",w.now+200);return; }
        back(w,"");
    }

    private static void mine(CrewOrder w,CompoundTag r) {
        var seam=r.getList("Seam",10);
        if (seam.isEmpty()) { back(w,"矿点耗尽");return; }
        var block=BuiltInRegistries.BLOCK.get(ResourceLocation.parse(r.getString("Ore")));
        if (!w.job.contains("Dig")) {
            var store=w.box("仓库");
            if (store==null) return;
            if (CrewOrder.count(store,w.product)>=r.getInt("Target")) {
                PlanetSupply.finish(w,r,"采集目标已满足");return;
            }
            var nearest=seam.stream().map(t->(CompoundTag)t).filter(t->w.level.hasChunkAt(pos(t)) && t.getLong("Retry")<=w.now)
                    .min(Comparator.comparingDouble(t->w.hand.distanceToSqr(pos(t).getCenter()))).orElse(null);
            if (nearest==null) { PlanetSupply.finish(w,r,"等待矿区加载或通路恢复");return; }
            var target=new GatherPlan.Target(pos(nearest),block,1);
            for (int i=0;i<store.getContainerSize();i++) {
                var pick=store.getItem(i);
                if (target.accepts(pick,true) && w.take("仓库",store,pick,1,0)==1) {
                    w.job.putLong("Dig",nearest.getLong("At"));
                    w.stage("采矿");
                    return;
                }
            }
            PlanetSupply.finish(w,r,"本地仓库缺少足够等级的镐");
            r.putLong("After",w.now+200);
            return;
        }
        var at=BlockPos.of(w.job.getLong("Dig"));
        var point=seam.stream().map(t->(CompoundTag)t).filter(t->at.equals(pos(t))).findFirst().orElse(null);
        var pick=w.bag.getItem(0);
        var target=new GatherPlan.Target(at,block,1);
        if (point==null || !target.accepts(pick,true)) { back(w,"核对矿点和工具");return; }
        if (!w.level.hasChunkAt(at)) { back(w,"矿区离线");return; }
        var state=w.level.getBlockState(at);
        if (!state.is(block) || GatherPlan.grade(state)==null || state.hasBlockEntity()) {
            seam.remove(point);back(w,"矿点已变化");return;
        }
        if (!HandTerrain.canTouch(w.level,w.hand,at) || !at.closerToCenterThan(w.hand.getEyePosition(),4.5)
                || w.hand.blockPosition().below().equals(at)) {
            if (!w.reach("矿点",at)) {
                if (w.blockedRoute) {
                    point.putLong("Retry",w.now+600);
                    back(w,"矿点受阻，改查其他矿点");
                }
                return;
            }
            if (w.hand.blockPosition().below().equals(at) || !HandTerrain.canTouch(w.level,w.hand,at)) {
                point.putLong("Retry",w.now+600);
                back(w,"不挖脚下或受保护矿点");return;
            }
        }
        w.hand.getNavigation().stop();
        w.hand.displayTool(pick);
        w.hand.swing(InteractionHand.MAIN_HAND);
        var skill=HandMind.Skill.MINE;
        int work=w.job.getInt("Work")+5;
        w.job.putInt("Work",work);
        if (work<w.hand.mind.duration(skill,target.duration(w.level,pick,true))) return;
        if (!HandGather.extract(w,target,pick)) {
            point.putLong("Retry",w.now+1200);
            back(w,"矿区受保护或有人站在上面");return;
        }
        seam.remove(point);
        w.hand.mind.success(skill,at);
        back(w,CrewOrder.count(w.bag,w.product)>0?"":"掉落不符，请核对采集样品");
    }
}
