package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcLifeMap;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.EventHooks;
import static cn.minerealms.astracivilization.bandfolk.CrewOrders.*;

/** A physical consignment has a single owner. The team ledger holds the expected
 * rows and a receipt, never an inventory that can regenerate those goods. */
final class FactoryLine {
    final ServerLevel l;
    final BandData.Band team;
    final HandEntity actor;
    final CompoundTag job;
    final ItemStack goal;

    FactoryLine(ServerLevel l,HandEntity actor,BandData.Band team,CompoundTag job) {
        this.l=l;
        this.actor=actor;
        this.team=team;
        this.job=job;
        goal=stack(l,job,"Product");
    }

    static boolean fit(HandEntity h) {
        return h.isAlive() && !h.isNoAi() && !h.isPassenger() && !h.isSleeping() && !h.jobs.isCarrying()
                && h.getHealth()>.4F*h.getMaxHealth() && h.hunger()<80 && !h.isTrading() && h.getTarget()==null;
    }

    static boolean tick(ServerLevel l,HandEntity h,BandData.Band team) {
        var book=team.workOrder;
        var job=book.getCompound("Job");
        long now=l.getGameTime();
        if (!job.getBoolean("Active")) {
            if (!book.contains("Supply") || !fit(h) || !book.hasUUID("First")
                    || !book.getUUID("First").equals(h.getUUID()) || book.getLong("NextSurvey")>now) return false;
            var spec=book.getCompound("Supply");
            if (!spec.hasUUID("Issuer") || !team.canManage(spec.getUUID("Issuer"))
                    || !spec.getString("World").equals(l.dimension().location().toString())) return false;
            var sink=site(l,team,"交付箱");
            if (sink==null || !sink.closerToCenterThan(h.position(),48)) return false;
            if (!HandStorage.inReach(l,h,sink)) {h.walkTo(sink,1.05);return true;}
            book.putLong("NextSurvey",now+100);
            var actual=store(l,team,sink);
            var target=stack(l,spec,"Product");
            if (actual==null || target.isEmpty() || count(actual,target)>=spec.getInt("Threshold")) return false;
            begin(team,spec,h.getUUID());
            job=book.getCompound("Job");
            BandData.get(l).setDirty();
        }
        return run(l,h,team,job);
    }

    static boolean run(ServerLevel l,HandEntity h,BandData.Band team,CompoundTag job) {
        long now=l.getGameTime();
        if (!job.hasUUID("Issuer") || !team.canManage(job.getUUID("Issuer")) || !job.hasUUID("Id")
                || !job.hasUUID("Team") || !team.commander.equals(job.getUUID("Team"))
                || !job.getString("World").equals(l.dimension().location().toString()) || !fit(h)) return false;
        var role=job.getCompound("A");
        if (!role.hasUUID("Worker")) return false;
        if (!role.getUUID("Worker").equals(h.getUUID())) {
            // HandBrain already rate limits this callback. Modulo gating here would
            // permanently exclude hands whose brain interval is a multiple of 5.
            if (!job.getBoolean("Relief") && !job.getBoolean("Lost")
                    && !(l.getEntity(role.getUUID("Worker")) instanceof HandEntity old
                    && old.getHealth()<=.4F*old.getMaxHealth())) return false;
            return relief(l,team,h,job,role);
        }
        if (job.hasUUID("BaseRule") && !PlanetSupply.authorizedJob(l,team,job)) return true;
        if (job.getBoolean("Relief")) job.remove("Relief");
        if (job.getLong("NextAction")>now) return true;
        job.putLong("NextAction",now+5);
        if (!EventHooks.canEntityGrief(l,h)) {
            job.putString("Reason","当前权限禁止操作容器和机器");
            return true;
        }
        var work=new FactoryLine(l,h,team,job);
        work.step();
        BandData.get(l).setDirty();
        return true;
    }

    static boolean relief(ServerLevel l,BandData.Band team,HandEntity h,CompoundTag j,CompoundTag role) {
        var book=team.workOrder;
        if (!fit(h) || !team.commander.equals(h.commander()) || !team.hands.containsKey(h.getUUID())
                || team.effectiveOrder(h.getUUID())!=BandData.Order.WORK || !j.hasUUID("Issuer") || !team.canManage(j.getUUID("Issuer"))
                || h.getPersistentData().contains(BAG) || h.getHealth()<.75F*h.getMaxHealth() || team.project!=null) return false;
        if (book.hasUUID("Second")) {
            if (!book.getUUID("Second").equals(h.getUUID()) && !(book.hasUUID("First") && book.getUUID("First").equals(h.getUUID()))) return false;
        } else if (j.getInt("Threshold")<=0) return false;
        var previous=role.getUUID("Worker");
        if (!EventHooks.canEntityGrief(l,h)) return false;
        if (j.hasUUID("Ticket")) {
            var lot=j.getCompound("Lot");
            var at=site(l,team,station(team,lot.getString("Key"),j));
            if (!gt() || at==null || at.asLong()!=lot.getLong("At")
                    || (lot.getBoolean("Multi")?!FactoryMulti.valid(l,at,team.commander,lot):
                        FactoryGT.machine(l,at,team.commander)==null)) return false;
            var receipt=FactoryGT.receipt(l,at);
            if (!receipt.hasUUID("Ticket") || !receipt.getUUID("Ticket").equals(j.getUUID("Ticket"))
                    || !receipt.hasUUID("Id") || !receipt.getUUID("Id").equals(j.getUUID("Id"))
                    || !receipt.getString("Recipe").equals(lot.getString("Recipe")) || receipt.getBoolean("Mismatch")
                    || lot.getBoolean("BalanceConflict") || !FactoryReconcile.paid(lot,receipt)
                    || !receipt.getCompound("Reagent").equals(lot.getCompound("Reagent"))
                    || !receipt.getCompound("Output").equals(lot.getCompound("Output"))) return false;
        }
        if (j.getBoolean("Lost")) {
            if (!j.hasUUID("Ticket")) {
                j.remove("Lot");
                j.remove("Seen");
                j.putString("Stage","清点");
            }
            j.remove("Lost");
        } else {
            if (!(l.getEntity(previous) instanceof HandEntity old) || !old.isAlive() || old.getHealth()>.4F*old.getMaxHealth()
                    || old.isPassenger() || !team.commander.equals(old.commander()) || !team.hands.containsKey(previous)
                    || team.effectiveOrder(previous)!=BandData.Order.WORK || !EventHooks.canEntityGrief(l,old)
                    || old.distanceToSqr(h)>32*32) return false;
            if (j.hasUUID("Next") && j.getLong("MeetUntil")>l.getGameTime() && !j.getUUID("Next").equals(h.getUUID())) return false;
            if (old.distanceToSqr(h)>6.25 || !old.hasLineOfSight(h) || !h.hasLineOfSight(old)) {
                j.putBoolean("Relief",true);
                j.putUUID("Next",h.getUUID());
                j.putLong("MeetUntil",l.getGameTime()+80);
                h.walkTo(old.blockPosition(),1.12);
                return true;
            }
            var from=new FactoryLine(l,old,team,j);
            if (!from.consistent()) return false;
            if (old.getPersistentData().contains(BAG)) {
                var bag=old.getPersistentData().getCompound(BAG);
                old.getPersistentData().remove(BAG);
                h.getPersistentData().put(BAG,bag);
            }
        }
        role.putUUID("Worker",h.getUUID());
        j.remove("Relief");
        j.remove("Next");
        j.putInt("Shifts",j.getInt("Shifts")+1);
        if (j.contains("Lot")) j.getCompound("Lot").putBoolean("Relieved",true);
        j.putString("Reason","原单当面交接，继续核对余料与机内凭据");
        BandData.get(l).setDirty();
        return true;
    }

    CompoundTag mark(String key) { return station(team,key,job); }

    BlockPos at(String key) { return site(l,team,mark(key)); }

    net.minecraft.core.Direction side(String key) {
        return net.minecraft.core.Direction.from3DDataValue(mark(key).getInt("Face"));
    }

    int reserve(String key,ItemStack item) {
        return job.hasUUID("BaseRule")?PlanetSupply.keep(l,team,item):keep(l,team,key,item);
    }

    static boolean same(ItemStack a,ItemStack b) {
        return !a.isEmpty() && !b.isEmpty() && ItemStack.isSameItemSameComponents(a,b);
    }

    static int count(Container box,ItemStack kind) {
        int count=0;
        for (int i=0;i<box.getContainerSize();i++) if (same(kind,box.getItem(i))) count+=box.getItem(i).getCount();
        return count;
    }

    ListTag cargo() { return actor.getPersistentData().getCompound(BAG).getList("Cargo",10); }

    void pack(ListTag rows) {
        if (rows.isEmpty()) {
            actor.getPersistentData().remove(BAG);
            job.remove("Loaded");
            job.remove("Manifest");
            return;
        }
        var bag=new CompoundTag();
        bag.putUUID("Id",job.getUUID("Id"));
        bag.put("Cargo",rows);
        actor.getPersistentData().put(BAG,bag);
        job.putInt("Loaded",rows.size());
        // Read-only comparison. A missing physical bag can never be reconstructed from this ledger.
        job.put("Manifest",rows.copy());
    }

    boolean consistent() {
        var bag=actor.getPersistentData().getCompound(BAG);
        if (bag.isEmpty()) return job.getInt("Loaded")==0;
        var rows=cargo();
        if (!bag.hasUUID("Id") || !job.getUUID("Id").equals(bag.getUUID("Id")) || rows.size()!=job.getInt("Loaded")
                || rows.isEmpty() || rows.size()>7 || !rows.equals(job.getList("Manifest",10))) return false;
        boolean inputs=job.getString("Stage").equals("备料") || job.getString("Stage").equals("投料");
        var planned=job.getCompound("Lot").getList("Rows",10);
        for (int i=0;i<rows.size();i++) {
            var row=rows.getCompound(i);
            var held=stack(l,row,"Item");
            var from=row.getString("From");
            if (held.isEmpty() || held.getCount()>held.getMaxStackSize() || !SOURCES.contains(from)) return false;
            if ("交货".equals(job.getString("Stage")) && !same(held,goal) && !row.getBoolean("Shell") && !row.getBoolean("Byproduct")) return false;
            if (!"退库".equals(job.getString("Stage")) && store(l,team,at(from))==null) return false;
            if (inputs && (i>=planned.size() || !from.equals(planned.getCompound(i).getString("From"))
                    || !same(held,stack(l,planned.getCompound(i),"Item"))
                    || held.getCount()!=planned.getCompound(i).getInt("Qty"))) return false;
        }
        return true;
    }

    void why(String reason) {
        job.putString("Reason",reason.substring(0,Math.min(420,reason.length())));
    }

    void stage(String name) {
        job.putString("Stage",name);
        job.remove("Reason");
    }

    boolean blockedRoute;

    BlockPos approach(String key) {
        blockedRoute=false;
        var p=at(key);
        if (p==null) {why(key+" 未登记、异地、区块未加载或授权已失效");return null;}
        if (job.hasUUID("BaseRule") && (!CrewSpace.mayUse(l,p,team.commander) || !CrewSpace.safe(l,p,actor))) {
            why("基地设备缺少授权、重力或防护");
            return null;
        }
        if (!HandStorage.inReach(l,actor,p)) {
            if (!actor.walkTo(p,1.1)) {
                blockedRoute=true;
                why(key+" "+p.toShortString()+" 等待安全通路，不拆障碍");
            }
            else why("前往 "+key+" "+p.toShortString());
            return null;
        }
        actor.getNavigation().stop();
        return p;
    }

    private Container box(String key) {
        var p=approach(key);
        if (p==null) return null;
        var box=store(l,team,p);
        if (box==null) why(key+" 已锁定或不可用 "+p.toShortString());
        else cn.minerealms.astracivilization.storage.NpcStorageLids.open(l,p,actor);
        return box;
    }

    static CompoundTag row(ServerLevel l,String source,ItemStack stack) {
        var row=new CompoundTag();
        row.putString("From",source);
        row.put("Item",stack.save(l.registryAccess()));
        return row;
    }

    private boolean take(Container box,String key,ItemStack expected,int amount) {
        if (amount<=0 || amount>expected.getMaxStackSize() || count(box,expected)-reserve(key,expected)<amount) return false;
        var bag=cargo();
        var held=ItemStack.EMPTY;
        for (int i=0;i<box.getContainerSize() && held.getCount()<amount;i++) {
            if (!same(expected,box.getItem(i))) continue;
            var one=box.removeItem(i,amount-held.getCount());
            if (one.isEmpty()) continue;
            if (held.isEmpty()) held=one; else held.grow(one.getCount());
        }
        if (held.isEmpty()) return false;
        var shipment=row(l,key,held);
        shipment.putLong("Taken",l.getGameTime());
        bag.add(shipment);
        pack(bag);
        box.setChanged();
        return held.getCount()==amount;
    }

    private void step() {
        if (goal.isEmpty() || !consistent()) {why("实物清单、仓库授权或加载状态不符，保留货物待核对");return;}
        if (job.getLong("Retry")>l.getGameTime() && job.getString("Stage").equals("清点")
                && !job.getBoolean("Cancel")) return;
        if (job.getBoolean("Cancel") && !job.hasUUID("Ticket")) {
            if (cargo().isEmpty()) {finish(true);return;}
            stage("退库");
        }
        switch (job.getString("Stage")) {
            case "清点" -> {
                var sink=box("交付箱");
                if (sink==null) return;
                int n=count(sink,goal);
                job.putInt("Count",n);
                if (n>=job.getInt("Target")) {finish(false);return;}
                job.put("Seen",new ListTag());
                job.putInt("Cursor",0);
                stage("查仓");
            }
            case "查仓" -> survey();
            case "备料" -> load();
            case "投料","验收" -> {
                if (!gt()) {why("缺少 GTCEu，保留原单和在途物料");return;}
                FactoryPlan.process(this);
            }
            case "交货","退库","归库" -> unload();
            default -> why("未知工序，保留实物等待核查");
        }
    }

    private void survey() {
        if (job.getLong("Retry")>l.getGameTime()) return;
        var seen=job.getList("Seen",10);
        for (int i=job.getInt("Cursor");i<SOURCES.size();i++) {
            var key=SOURCES.get(i);
            if (mark(key).isEmpty()) continue;
            var source=box(key);
            if (source==null) return;
            int want=Math.min(goal.getMaxStackSize(),job.getInt("Target")-job.getInt("Count"));
            int stock=Math.min(want,count(source,goal)-reserve(key,goal));
            if (!job.hasUUID("BaseRule") && stock>0 && take(source,key,goal,stock)) {stage("交货");return;}
            // Aggregate this box by exact components. Avoid repeatedly decoding
            // the entire multi-warehouse NBT snapshot for every slot.
            var rows=new ArrayList<CompoundTag>();
            var kinds=new ArrayList<ItemStack>();
            for (int slot=0;slot<source.getContainerSize();slot++) {
                var kind=source.getItem(slot);
                if (kind.isEmpty()) continue;
                CompoundTag previous=null;
                for (int k=0;k<kinds.size();k++) if (same(kinds.get(k),kind)) {previous=rows.get(k);break;}
                if (previous==null) {
                    previous=row(l,key,kind.copyWithCount(1));
                    previous.putInt("Free",-reserve(key,kind));
                    seen.add(previous);
                    rows.add(previous);
                    kinds.add(kind);
                }
                previous.putInt("Free",previous.getInt("Free")+kind.getCount());
            }
            job.putInt("Cursor",i+1);
            return;
        }
        if (!gt() || job.getInt("Cycles")>=job.getInt("Limit")) {
            stage("清点");
            why(!gt()?"现货不足，未安装 GTCEu":"已达批次上限，待补足现货或撤单");
            job.putLong("Retry",l.getGameTime()+100);
            return;
        }
        FactoryPlan.choose(this,seen);
    }

    private void load() {
        var rows=job.getCompound("Lot").getList("Rows",10);
        int i=cargo().size();
        if (i>=rows.size()) {stage("投料");return;}
        var row=rows.getCompound(i);
        var key=row.getString("From");
        var source=box(key);
        if (source==null) return;
        var raw=stack(l,row,"Item");
        if (!take(source,key,raw,raw.getCount())) {
            stage("退库");
            why("库存或保留量改变，先退还实物再规划");
        }
    }

    private void unload() {
        var rows=cargo();
        if (rows.isEmpty()) {
            job.remove("Lot");
            stage("清点");
            return;
        }
        var row=rows.getCompound(rows.size()-1);
        var held=stack(l,row,"Item");
        boolean delivering="交货".equals(job.getString("Stage")) && !row.getBoolean("Shell") && !row.getBoolean("Byproduct");
        String key=delivering?"交付箱":row.getString("From");
        if (!delivering && !row.getBoolean("Shell") && same(goal,held) && !mark("成品仓").isEmpty() && !job.getBoolean("Cancel")) key="成品仓";
        var dst=box(key);
        if (dst==null) return;
        int before=held.getCount();
        var delivered=held.copyWithCount(1);
        int amount=delivering?Math.min(before,job.getInt("Target")-count(dst,goal)):before;
        for (int i=0;i<dst.getContainerSize() && amount>0;i++) {
            var old=dst.getItem(i);
            if (!dst.canPlaceItem(i,held) || !old.isEmpty() && !same(old,held)) continue;
            int n=Math.min(amount,Math.min(dst.getMaxStackSize(),held.getMaxStackSize())-old.getCount());
            if (n<=0) continue;
            dst.setItem(i,held.copyWithCount(n+old.getCount()));
            held.shrink(n);
            amount-=n;
        }
        dst.setChanged();
        if (held.isEmpty()) rows.remove(rows.size()-1); else row.put("Item",held.save(l.registryAccess()));
        pack(rows);
        if (before>held.getCount() && !row.getBoolean("Shell") && job.getCompound("Lot").contains("SignedObservation")
                && gt()) SignedProcess.deposited(this,key,delivered,before-held.getCount());
        if (delivering && before>held.getCount()) {
            // Only inventory accepted from this actor counts, including a partial delivery.
            long start=row.contains("Taken")?row.getLong("Taken"):l.getGameTime();
            int elapsed=(int)Math.max(1,Math.min(72000,l.getGameTime()-start));
            NpcLifeMap.learn(actor,"格雷交货",true,elapsed);
        }
        if (delivering && count(dst,goal)>=job.getInt("Target")) stage("归库");
        else if (before==held.getCount()) why(key+" 已满或有过滤，保留货物");
    }

    private void finish(boolean cancelled) {
        job.putBoolean("Active",false);
        stage(cancelled?"已撤单":"已核对交付");
        job.remove("Seen");

        if (!job.hasUUID("BaseRule")) team.workOrder.putLong("NextSurvey",l.getGameTime()+100);
    }
}
