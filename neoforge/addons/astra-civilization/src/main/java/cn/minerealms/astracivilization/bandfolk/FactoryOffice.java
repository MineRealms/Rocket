package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine;
import com.gregtechceu.gtceu.config.ConfigHolder;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/** Ongoing targets are observations and spending authority, never physical inventory. */
final class FactoryOffice {
    private FactoryOffice() {}
    private static final String HELP="工厂 物品 下限 目标 [优先级1-9]，流体 下限 目标 [优先级] [罐号]，航线 [优先级]，保电 0-90，预算 绿宝石，撤销 编号，开，关，状态";
    private static boolean number(String s,int max) {
        return s.matches("[0-9]{1,7}") && Integer.parseInt(s)<=max;
    }

    static String configure(ServerPlayer player,Band band,String[] words) {
        var book=band.workOrder;
        var o=book.getCompound("Office");
        var rules=o.getList("Rules",10);
        if (words.length==1 || words[1].equals("状态")) return o.isEmpty()?HELP:report(o);
        String op=words[1];
        if (words.length==2 && (op.equals("开") || op.equals("关"))) {
            if (op.equals("开") && rules.isEmpty()) return HELP;
            o.putBoolean("Run",op.equals("开"));
        } else if (words.length==3 && op.equals("撤销") && number(words[2],rules.size()) && Integer.parseInt(words[2])>0) {
            int index=Integer.parseInt(words[2])-1;
            if (PlanetNetwork.bound(rules.getCompound(index))) return "请先 基地 联运 关，等待航次结清后撤销";
            var id=rules.getCompound(index).getUUID("Id");
            for (var j:FactoryFleet.jobs(book.getCompound("Job")))
                if (j.getBoolean("Active") && j.hasUUID("Rule") && j.getUUID("Rule").equals(id))
                    return "请先等待对应工线完成或用 取消 工线号 安全收回";
            var discarded=rules.getCompound(index);
            for (var raw:rules) {
                var dependent=(CompoundTag)raw;
                if (dependent.hasUUID("City") && dependent.getUUID("City").equals(id))
                    return "请先撤销关联城市计划";
                if (discarded.hasUUID("City") && (dependent.contains("CityLines") || dependent.contains("PerResident"))
                        && discarded.getCompound("Depot").equals(dependent.getCompound("Depot")))
                    return "请先撤销本地市产和市贸";
            }
            rules.remove(index);
            if (rules.isEmpty()) o.putBoolean("Run",false);
        } else if (words.length==3 && op.equals("预算") && number(words[2],999999)) {
            o.putInt("Funds",Integer.parseInt(words[2]));
            o.putUUID("Treasurer",player.getUUID());
        } else if (words.length==3 && op.equals("保电") && number(words[2],90)) {
            o.putInt("Floor",Integer.parseInt(words[2]));
        } else {
            boolean liquid=op.equals("流体"),ship=op.equals("航线");
            var sample=player.getMainHandItem().copyWithCount(1);
            if (!book.contains("机器") || !book.contains("仓库") || book.contains("输入箱") || book.contains("输出箱"))
                return "请先登记直连机器和仓库，解绑外接箱";
            if (!liquid && (!WorkshopRecipes.plain(sample) || !ship && !op.equals("物品"))) return HELP;
            int priority=ship?2:4;
            if (words.length<priority || words.length>priority+(liquid?2:1)
                    || words.length>priority && !words[priority].matches("[1-9]")) return HELP;
            var r=new CompoundTag();
            r.putUUID("Id",UUID.randomUUID());
            r.putUUID("Issuer",player.getUUID());
            r.putInt("Rank",words.length>priority?Integer.parseInt(words[priority]):5);
            r.put("Sample",sample.save(NeoCivilCompat.REGISTRIES));
            if (ship) {
                if (!(player.pick(6,1,false) instanceof BlockHitResult hit)) return "对准发货总线";
                var route=shipping(player.serverLevel(),hit.getBlockPos(),band.commander,sample,new CompoundTag());
                if (!route.hasUUID("Route")) return "请队长登记一条已启用、单一来源、精确物品过滤的跨维度货运线，并对准发货总线";
                r.put("Freight",route);
                r.putInt("Min",route.getInt("Low"));
                r.putInt("Target",route.getInt("Target"));
            } else {
                int max=liquid?9999999:4096;
                if (!number(words[2],max) || !number(words[3],max)) return HELP;
                int min=Integer.parseInt(words[2]),target=Integer.parseInt(words[3]);
                if (min<1 || min>target) return HELP;
                r.putInt("Min",min);
                r.putInt("Target",target);
                String site="交付箱";
                if (liquid) {
                    if (words.length==6 && !words[5].matches("[1-8]")) return HELP;
                    site=FactoryFleet.site("流体交付罐",words.length==6?Integer.parseInt(words[5]):1);
                    var kind=FluidUtil.getFluidContained(sample).orElse(FluidStack.EMPTY);
                    if (kind.isEmpty()) return "请手持装有目标流体的容器";
                    r.putString("Tank",site);
                    r.put("Fluid",kind.save(NeoCivilCompat.REGISTRIES));
                }
                if (!book.contains(site)) return "请先登记"+site;
                r.put("Destination",book.getCompound(site).copy());
            }
            int i=0;
            while (i<rules.size() && !sameTarget(r,rules.getCompound(i))) i++;
            if (i<rules.size() && rules.getCompound(i).contains("Depot")) return "该航线由基地管理";
            if (i<rules.size()) for (var j:FactoryFleet.jobs(book.getCompound("Job")))
                if (j.getBoolean("Active") && j.hasUUID("Rule") && j.getUUID("Rule").equals(rules.getCompound(i).getUUID("Id")))
                    return "请等待工线完成后再修改规则";
            if (i>=16) return "工厂和基地合计最多 16 条规则";
            if (i==rules.size()) rules.add(r); else rules.set(i,r);
            o.put("Rules",rules);
            if (!o.contains("Run")) o.putBoolean("Run",true);
        }
        book.put("Office",o);
        BandData.get(player.serverLevel()).setDirty();
        return report(o);
    }

    private static boolean sameTarget(CompoundTag a,CompoundTag b) {
        if (a.contains("Tank") || b.contains("Tank")) return a.getString("Tank").equals(b.getString("Tank"));
        if (a.contains("Freight") || b.contains("Freight"))
            return b.contains("Freight") && a.contains("Freight")
                    && a.getCompound("Freight").getUUID("Route").equals(b.getCompound("Freight").getUUID("Route"));
        return !b.contains("Depot") && CrewOrder.same(NeoCivilCompat.item(a.getCompound("Sample")),NeoCivilCompat.item(b.getCompound("Sample")));
    }

    static String report(CompoundTag o) {
        StringBuilder s=new StringBuilder("工厂"+(o.getBoolean("Run")?"运行":"停派")+"  采购余额 "+o.getInt("Funds")+"  已用 "+o.getLong("Paid")
                +"  保电 "+o.getInt("Floor")+"%  "+o.getString("Service"));
        ColonyCare.report(o,s);
        if (o.contains("Network")) s.append(o.getBoolean("Network")?" 联运开":" 联运关");
        int i=0;
        for (var entry:o.getList("Rules",10)) {
            var r=(CompoundTag)entry;
            if (r.contains("Depot")) {
                s.append("\n").append(++i).append(" ").append(r.getCompound("Depot").getString("World"))
                        .append(" ").append(r.getString("Mode")).append(" ").append(NeoCivilCompat.item(r.getCompound("Sample")).getHoverName().getString());
                if (r.contains("CityLines")) s.append(" 产线 ").append(r.getInt("Lines")).append("/").append(r.getInt("CityLines"));
                if (r.contains("PerResident")) s.append(" 市贸目标 ").append(r.getInt("MarketGoal"));
                if (r.contains("Planner")) s.append(" 参谋 ").append(r.getString("Planner"));
                if (r.contains("Development")) s.append(" [发展]");
                if (r.contains("Source")) s.append(" 来自 ").append(r.getString("Source")).append(" 改线 ").append(r.getInt("Changes"));
                if (r.contains("Blueprint")) s.append(" ").append(r.getString("Blueprint"));
                if (r.contains("Chosen")) s.append(" ").append(r.getString("Chosen"));
                if (r.getBoolean("Cycle")) {
                    s.append(" 库存 ").append(r.getInt("Local")).append("/").append(r.getInt("Target"));
                    if (r.contains("Seam")) s.append(" 矿点 ").append(r.getList("Seam",10).size());
                } else if (r.contains("Receipt")) s.append(" 签收 ").append(r.getLong("Signed")).append(" 入库 ").append(r.getLong("Stored"));
                else if (r.contains("Freight") || r.getString("Mode").equals("供给")) s.append(" 本地 ").append(r.getInt("Local")).append(" 保留 ").append(r.getInt("Keep"));
                else s.append(" ").append(r.getString("Design")).append(" ").append(r.getInt("Placed")).append("/").append(r.getInt("Target"));
                s.append(" ").append(r.getString("Note"));
                continue;
            }
            s.append("\n").append(++i).append(" ").append(NeoCivilCompat.item(r.getCompound("Sample")).getHoverName().getString())
                .append(r.contains("Tank")?" mB":r.contains("Freight")?" 发货":" 件").append(" 优先").append(r.getInt("Rank"))
                .append(" ").append(r.getInt("Min")).append("→").append(r.getInt("Target"))
                .append(" 上次").append(r.contains("Stock")?String.valueOf(r.getInt("Stock")):"未知")
                .append(" 预计缺").append(r.getInt("Forecast")).append(" ").append(r.getString("Note"));
        }
        return s.toString();
    }

    static CompoundTag rule(CompoundTag book,CompoundTag job) {
        if (job.hasUUID("Rule")) for (var raw:book.getCompound("Office").getList("Rules",10)) {
            var r=(CompoundTag)raw;
            if (job.getUUID("Rule").equals(r.getUUID("Id"))) return r;
        }
        return new CompoundTag();
    }

    static void observe(CompoundTag rule,int count,long now) {
        if (rule.isEmpty()) return;
        long elapsed=now-rule.getLong("Observed");
        if (elapsed>0 && rule.contains("Stock")) {
            double previous=rule.getDouble("Rate");
            double rate=Math.max(0,rule.getInt("Stock")-count)/(double)elapsed;
            rule.putDouble("Rate",previous*0.7+rate*0.3);
        }
        rule.putLong("Observed",now);
        rule.putInt("Stock",count);
        rule.putInt("Forecast",Math.max(0,rule.getInt("Target")-count));
    }

    // One analytic update per rule including a bounded catch-up after unload/restart.
    static int estimate(CompoundTag rule,long now) {
        int target=rule.getInt("Target");
        if (!rule.contains("Stock")) return target;
        long elapsed=Math.min(1728000,Math.max(0,now-rule.getLong("Observed")));
        int loss=(int)Math.ceil((elapsed+FactoryReview.horizon(rule))*rule.getDouble("Rate"));
        return Math.min(target,Math.max(0,target-rule.getInt("Stock")+loss));
    }

    static void tick(ServerLevel world,Band band) {
        var book=band.workOrder;
        var o=book.getCompound("Office");
        if (!o.getBoolean("Run") && !o.contains("Network")) return;
        long now=world.getGameTime();
        if (!OfficeClock.ready(world,band.commander,now)) return;
        if (!o.getBoolean("Run")) {
            // Reconcile cargo already in flight even if the owner paused production.
            PlanetNetwork.tick(world,band,o,now);
            return;
        }
        ColonyGrowth.tick(world,band,o,now);
        ColonyCharter.tick(world,band,o,now);
        PlanetNetwork.tick(world,band,o,now);
        var board=book.getCompound("Job");
        var jobs=FactoryFleet.jobs(board);
        OfficeRelief.check(world,band,jobs,now);
        if (board.getBoolean("Active") && (jobs.stream().anyMatch(j->j.getBoolean("Active") && !FactoryFleet.parallel(j))
                || jobs.stream().filter(j->j.getBoolean("Active")).count()>=FactoryFleet.LANES)) return;
        if (board.contains("Line") && !board.getBoolean("MunicipalInstalled") && !board.getBoolean("PowerDone") && "完成".equals(board.getString("Stage"))) return;
        boolean standard=!book.contains("输入箱") && !book.contains("输出箱") && book.contains("仓库") && book.contains("机器");
        var candidates=new ArrayList<CompoundTag>();
        for (var raw:o.getList("Rules",10)) {
            var r=(CompoundTag)raw;
            if (ColonyGrowth.paused(r) || r.hasUUID("City") && !r.contains("Cells")) continue;
            if (r.hasUUID("Port") && (!o.getBoolean("Network") || r.getBoolean("Hold") || !PlanetNetwork.bound(r) && r.getInt("DockBalance")<=0)) continue;
            if (!r.contains("Depot") && !standard || r.getBoolean("Done") || !band.canManage(r.getUUID("Issuer"))
                    || r.getLong("After")>now) continue;
            if (jobs.stream().anyMatch(j->j.getBoolean("Active") && PlanetSupply.overlaps(r,j))) continue;
            int shortage=estimate(r,now);
            r.putInt("Forecast",shortage);
            long wait=Math.min(1800,Math.max(0,now-r.getLong("After"))/2);
            r.putInt("Score",r.getInt("Rank")*100+ColonyGrowth.priority(r)+(int)(shortage*100L/Math.max(1,r.getInt("Target")))+(int)wait);
            if (r.getLong("AskedUntil")>now) r.putInt("Score",r.getInt("Score")+1000);
            if (r.hasUUID("Porter") && r.getLong("WalkEnd")>=now) r.putInt("Score",r.getInt("Score")+4000);
            candidates.add(r);
        }
        if (candidates.isEmpty()) return;
        var r=Collections.max(candidates,Comparator.comparingInt(n->n.getInt("Score")));
        r.putLong("After",now+200);
        BandData.get(world).setDirty();
        var dest=r.contains("Freight")?r.getCompound("Freight"):r.getCompound("Destination");
        if (!r.contains("Depot") && !r.contains("Freight") && !book.getCompound(r.contains("Tank")?r.getString("Tank"):"交付箱").equals(dest)) {
            r.putString("Note","交付点已变，请重新授权"); return;
        }
        var level=world.getServer().getLevel(net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.DIMENSION,net.minecraft.resources.ResourceLocation.parse(dest.getString("World"))));
        var at=BlockPos.of(dest.getLong("At"));
        if (level==null || !level.hasChunkAt(at)) { r.putString("Note","离线预测，等待加载后清点"); return; }
        if (r.contains("Depot") && !PlanetSupply.ready(level,band,r,now)) return;
        if (r.contains("Freight")) {
            var status=shipping(level,at,band.commander,NeoCivilCompat.item(r.getCompound("Sample")),dest);
            r.putString("Note",status.getString("Status"));
            if (!status.getBoolean("Ready")) return;
            observe(r,status.getInt("Stock"),now);
        }
        var worker=level.getEntitiesOfClass(HandEntity.class,new AABB(at).inflate(48),h->!OfficeRelief.invited(h,now) && CrewOrders.eligible(h,band)
                && (!r.contains("Depot") || h.lastDepotTick>=level.getGameTime()-5 && !h.isRemoved()
                    && level.isPositionEntityTicking(h.blockPosition()) && PlanetSupply.safe(level,h)) && !CrewOrder.assigned(level,h) && !h.isSleeping() && !h.isNoAi() && !h.recovery.hungry() && !h.combatReady()
                && !h.jobs.pursuingWork() && !h.jobs.storingSupplies() && h.getTarget()==null && h.jobs.gatherId==null
                && !HandTerrain.committed(band,h) && EventHooks.canEntityGrief(level,h)).stream()
                .min(Comparator.comparingDouble(h->CrewBrain.leader(h,at,false))).orElse(null);
        if (worker==null) {
            // Allow a returning worker to finish a partially placed charter before its receipt lease expires.
            if (r.getBoolean("Charter") && r.getInt("Placed")>0) r.putLong("After",now+80);
            r.putString("Note",r.contains("Depot")?"等工区恢复活动或空闲伙计":"等空闲伙计");
            return;
        }
        var job=CrewOrders.build(band,r.getUUID("Issuer"),worker,null,NeoCivilCompat.item(r.getCompound("Sample")),r.getInt("Target"));
        if (r.hasUUID("DeferredOrder")) {
            job.putUUID("Id",r.getUUID("DeferredOrder"));
            // Only carry evidence across a clean deferral with the same order.
            // The history may identify a prior ticket, but carries no live lot or freight.
            for (var field:List.of("FactoryTrace","PlantChecks","Stoppages","StalledLot")) {
                if (r.contains(field)) job.put(field,r.get(field).copy());
                r.remove(field);
            }
            r.remove("DeferredOrder");
        }
        job.putUUID("Rule",r.getUUID("Id"));
        job.putInt("Rank",r.getInt("Rank"));
        job.putBoolean("Process",true);
        job.putInt("Batches",256);
        for (String field:List.of("Cycles","Misses","Spent","MaxDepth","ProcessMade","DeliveredMB","LiquidIn","LiquidOut"))
            if (r.contains(field)) job.put(field,r.get(field).copy());
        for (String key:List.of("Tank","Fluid","Freight","Depot")) if (r.contains(key)) job.put(key,r.get(key).copy());
        if (r.getBoolean("Cycle")) {
            job.putBoolean("Cycle",true);
            job.put("Destination",r.getCompound("Destination").copy());
        }
        if (r.contains("Blueprint")) ColonyWorks.start(job,r);
        FactoryFleet.append(book,job);
        r.putString("Note",worker.getName().getString()+" 已接单");
    }

    static void defer(CrewOrder w) {
        var r=rule(w.book,w.job);
        if (r.isEmpty() || !w.bag.isEmpty() || w.job.contains("Inspecting")) return;
        // Only a clean survey can yield the seat. Never abandon a picked or submitted lot.
        for (String key:List.of("Cycles","Misses","Spent","MaxDepth","ProcessMade","DeliveredMB","LiquidIn","LiquidOut"))
            if (w.job.contains(key)) r.put(key,w.job.get(key).copy());
        int failures=Math.min(4,r.getInt("Retries")+1);
        if (w.job.hasUUID("Id")) {
            r.putUUID("DeferredOrder",w.job.getUUID("Id"));
            for (var field:List.of("FactoryTrace","PlantChecks","Stoppages","StalledLot")) {
                if (w.job.contains(field)) r.put(field,w.job.get(field).copy());
                else r.remove(field);
            }
        }
        r.putInt("Retries",failures);
        r.putLong("After",w.now+(100L<<failures));
        r.putString("Note","待复查 "+w.actor.getString("LastAlert"));
        w.job.putBoolean("Active",false);
        w.stage("待补给");
    }

    static boolean check(CrewOrder w,int count) {
        var r=rule(w.book,w.job);
        if (r.isEmpty()) return false;
        observe(r,count,w.now);
        if (w.job.getBoolean("Triggered")) return false;
        if (count>=r.getInt("Min") && estimate(r,w.now)<=r.getInt("Target")-r.getInt("Min")) {
            w.job.putInt("Need",0);
            w.job.putBoolean("Active",false);
            w.stage("库存充足");
            r.putString("Note","库存充足");
            r.putLong("After",w.now+600);
            return true;
        }
        w.job.putLong("LeadStart",w.now);
        w.job.putBoolean("Triggered",true);
        return false;
    }

    static void finish(CrewOrder w) {
        var r=rule(w.book,w.job);
        if (r.isEmpty()) return;
        if (r.contains("Blueprint")) { ColonyWorks.finish(w,r);return; }
        if (w.job.hasUUID("Id")) r.putUUID("LastCompletedOrder",w.job.getUUID("Id"));
        if (!w.job.contains("Freight")) {
            observe(r,w.job.getInt("Count"),w.now);
            if (w.job.contains("LeadStart") && w.job.getInt("Count")>=r.getInt("Target"))
                FactoryReview.delivered(r,w.now-w.job.getLong("LeadStart"));
        }
        for (String key:List.of("DeferredOrder","Retries","Cycles","Misses","Spent","MaxDepth","ProcessMade","DeliveredMB","LiquidIn","LiquidOut"))
            r.remove(key);
        r.putString("Note",w.job.contains("Freight")?"已交发货口，等待航线签收":"完成");
        r.putLong("After",w.now+200);
    }

    // The floor applies to new, discretionary starts only. A paid cycle must be allowed to finish.
    static long minimum(CrewOrder w,IndustryPort p,long eu) {
        if (!w.job.hasUUID("Rule") || w.job.getInt("Rank")==9) return eu;
        int floor=w.book.getCompound("Office").getInt("Floor");
        return Math.max(eu,(long)Math.ceil(p.capacity*(floor/100.0)));
    }

    static ProcessPlanner.Option purchase(CrewOrder w,ItemStack kind,int qty) {
        if (!w.job.hasUUID("Rule") || !w.book.contains(Workshop.BOX) || w.job.getLong("BuyAfter")>w.now) return null;
        var auth=Demand.allowance(w,false,kind);
        var o=w.book.getCompound("Office");
        if (auth==null || auth.getInt("Amount")<qty || !o.hasUUID("Treasurer")
                || !w.band.canManage(o.getUUID("Treasurer")) || !o.getBoolean("Run")) return null;
        int price=qty*auth.getInt("Min");
        if (price<1 || price>o.getInt("Funds")) return null;
        var lot=new CompoundTag();
        lot.put("Buy",kind.copyWithCount(1).save(NeoCivilCompat.REGISTRIES));
        lot.putInt("Quantity",qty);
        return new ProcessPlanner.Option(lot,price*200.0+80,"采购 "+kind.getHoverName().getString()+" ×"+qty+" 预计 "+price+" 绿宝石");
    }

    static void buy(CrewOrder w,CompoundTag lot) {
        var item=NeoCivilCompat.item(lot.getCompound("Buy"));
        var o=w.book.getCompound("Office");
        int quantity=lot.getInt("Quantity");
        if (!rule(w.book,w.job).isEmpty() && purchase(w,item,quantity)!=null) {
            var here=w.site(Workshop.BOX);
            var there=w.site(Demand.MARKET);
            if (here!=null && there!=null && here.getY()==there.getY() && here.distManhattan(there)==1
                    && w.level.hasChunkAt(here) && w.level.hasChunkAt(there)
                    && (!HandStorage.inReach(w.level,w.hand,here) || !HandStorage.inReach(w.level,w.hand,there))) {
                if (!lot.contains("Departed")) lot.putLong("Departed",w.now);
                if (w.now-lot.getLong("Departed")>400 || w.hand.brain.routeDeferred(here)
                        || !here.closerToCenterThan(w.hand.position(),48)) {
                    w.pause("采购需要同时够到协作箱和寄售箱，请检查通路 "+here.toShortString());
                    w.job.remove("Industrial");
                    defer(w);
                } else {
                    w.actor.putString("Message","前往寄售箱采购 "+item.getHoverName().getString());
                    w.hand.getNavigation().moveTo(there.getX(), there.getY(), there.getZ(), 1.15);
                }
                return;
            }
            var bench=w.box(Workshop.BOX);
            if (bench==null) return;
            int before=w.job.getInt("Spent");
            Demand.buy(w,bench,item,quantity);
            int paid=w.job.getInt("Spent")-before;
            o.putInt("Funds",o.getInt("Funds")-paid);
            o.putLong("Paid",o.getLong("Paid")+paid);
            if (paid==0) {
                w.job.putLong("BuyAfter",w.now+200);
                w.hand.jobs.dispatchAfter=w.now+40;
            }
        }
        w.job.remove("Industrial");
        w.stage("清点");
    }

    static void record(CrewOrder w,CompoundTag lot) {
        if (!w.job.hasUUID("Rule")) return;
        var o=w.book.getCompound("Office");
        var history=o.getCompound("Machines");
        var key=lot.getString("Key");
        var row=history.getCompound(key);
        long duration=Math.max(1,w.now-lot.getLong("Started"));
        double old=row.getDouble("Average");
        row.putDouble("Average",old==0?duration:old*0.75+duration*0.25);
        row.putInt("Cycles",row.getInt("Cycles")+1);
        row.putLong("At",lot.getLong("At"));
        history.put(key,row);
        o.put("Machines",history);
    }

    static double delay(CrewOrder w,IndustryPort port,int duration) {
        if (!w.job.hasUUID("Rule")) return 0;
        var history=w.book.getCompound("Office").getCompound("Machines").getCompound(port.key);
        return history.getLong("At")==port.at.asLong()?Math.min(1200,Math.max(0,history.getDouble("Average")-duration))*0.35:0;
    }

    static void service(CrewOrder w) {
        if (!w.job.hasUUID("Rule") || !ProductionChain.permitted(w,"维护仓")) return;
        var pos=w.site("维护仓");
        if (pos==null || !w.level.hasChunkAt(pos) || !FactoryGT.allowed(w.level,pos,w.band.commander)
                || !CrewSpace.mayUse(w.level,pos,w.band.commander)
                || !(MetaMachine.getMachine(w.level,pos) instanceof IMaintenanceMachine hatch)) return;
        var config=ConfigHolder.INSTANCE.machines;
        var o=w.book.getCompound("Office");
        if (hatch.isFullAuto() || !config.enableMaintenance) { o.remove("Service"); return; }
        int cycle=Math.max(1,(int)(config.maintenanceCheckRate/Math.max(0.01f,hatch.getTimeMultiplier())));
        int remaining=Math.max(0,cycle-hatch.getTimeActive());
        String status=hatch.hasMaintenanceProblems()?"已确认故障":remaining<=cycle/5?"临近维护检查，备好胶带":"维护正常";
        o.putString("Service",status+" 预计剩余 "+remaining+" 工作刻");
        o.putBoolean("Due",remaining<=cycle/5 || hatch.hasMaintenanceProblems());
        if (!hatch.hasMaintenanceProblems() && o.getBoolean("Due")) {
            for (String name:List.of("工具箱","备件箱")) {
                var at=w.site(name);
                if (at==null || !w.level.hasChunkAt(at) || !ProductionChain.permitted(w,name)
                        || !CrewSpace.mayUse(w.level,at,w.band.commander)) continue;
                var box=HandStorage.forOrder(w.level,w.band,at);
                if (box!=null && HandStorage.unlocks(w.level,at,w.hand) && HandJobs.availableTo(w.level,at,w.hand)
                        && CrewOrder.count(box,FactoryGT.tape())>w.reserve(name,FactoryGT.tape())) {
                    o.putString("Service","维护检查剩余 "+remaining+" 工作刻，胶带就绪 "+name); return;
                }
            }
            o.putString("Service","维护检查剩余 "+remaining+" 工作刻，缺胶带 "+pos.toShortString());
        }
    }

    static CompoundTag shipping(ServerLevel level,BlockPos at,UUID owner,ItemStack sample,CompoundTag binding) {
        return query("factoryRoute",level,at,owner,sample,binding);
    }

    private static final Map<String,java.lang.reflect.Method> endpoints=new HashMap<>();

    static CompoundTag query(String operation,ServerLevel level,BlockPos at,UUID owner,ItemStack sample,CompoundTag binding) {
        if (net.neoforged.fml.ModList.get().isLoaded("immersiveastra") && level.hasChunkAt(at) && CrewSpace.mayUse(level,at,owner)) {
            try {
                var method=endpoints.get(operation);
                if (method==null) {
                    method=Class.forName("cn.minerealms.ImmersiveAstra.freight.FreightData").getMethod(operation,
                            ServerLevel.class,BlockPos.class,UUID.class,ItemStack.class,CompoundTag.class);
                    endpoints.put(operation,method);
                }
                return (CompoundTag)method.invoke(null,level,at,owner,sample,binding);
            } catch (ReflectiveOperationException ignored) { /* older host, preserve all freight */ }
        }
        var result=new CompoundTag();
        result.putString("Status","等待货运接口或区块");
        return result;
    }

    static boolean freight(CrewOrder w) {
        boolean out=w.stage().equals("交货");
        if (!out && !w.stage().equals("清点")) return false;
        var r=rule(w.book,w.job);
        var mark=w.job.getCompound("Freight");
        var pos=BlockPos.of(mark.getLong("At"));
        if (!r.hasUUID("Port") && !w.reach("发货总线",pos)) return true;
        var status=shipping(w.level,pos,w.band.commander,w.product,mark);
        if (r.hasUUID("Port")) {
            if (!status.getBoolean("Valid") || !w.book.getCompound("Office").getBoolean("Network")) {
                if (out && CrewOrder.same(w.bag.getItem(0),w.product)) {
                    w.stage("余料");
                    r.putString("Note","运输中断，退回已领取货物");
                } else if (w.bag.isEmpty() && !w.job.contains("Inspecting") && w.job.getInt("Pending")==0) {
                    w.pause("发货口不可用，重新评估航线");
                    defer(w);
                } else w.pause("运输中断，保留生产批次");
                return true;
            }
            if (!w.reach("发货总线",pos)) return true;
        }
        if (!r.isEmpty()) r.putString("Note",status.getString("Status"));
        if (!status.getBoolean("Ready")) {
            if (!status.getBoolean("Valid")) { w.pause(status.getString("Status")); return true; }
            if (out) w.stage("余料"); else w.complete();
            return true;
        }
        int need=status.getInt("Need");
        if (!out) {
            w.job.putInt("Need",need);
            w.stage("现货");
            return true;
        }
        var held=w.bag.getItem(0);
        if (!CrewOrder.same(held,w.product)) { w.pause("请核对外运货物"); return true; }
        var handler=w.level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, pos, null);
        if (handler==null) { w.pause("发货总线未开放"); return true; }
        int amount=Math.min(held.getCount(),need);
        var left=net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked(handler,held.copyWithCount(amount),false);
        int sent=amount-left.getCount();
        if (sent<=0) { w.pause("发货口容量不足"); return true; }
        held.shrink(sent);
        w.job.putInt("Staged",w.job.getInt("Staged")+sent);
        w.job.putInt("Need",need-sent);
        if (!held.isEmpty()) w.stage("余料");
        else if (sent==need) w.complete();
        else w.stage("清点");
        return true;
    }
}
