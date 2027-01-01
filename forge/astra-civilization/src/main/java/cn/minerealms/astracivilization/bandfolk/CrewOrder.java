package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.fml.ModList;
import cn.minerealms.astracivilization.storage.NpcStorageLids;
import cn.minerealms.astracivilization.storage.NpcReasoning;
import static cn.minerealms.astracivilization.bandfolk.BandData.*;

/** One durable ticket per band. The manifest is a receipt, never an additional copy of the physical payload. */
final class CrewOrder {
    static final String[] ROLES = {"A","B"};
    final ServerLevel level;
    final HandEntity hand;
    final Band band;
    final CompoundTag book, job, actor;
    final String role;
    final SimpleContainer bag;
    final ItemStack product;
    final long now;

    CrewOrder(ServerLevel level, HandEntity hand, Band band) {
        this.level = level;
        this.hand = hand;
        this.band = band;
        job = FactoryFleet.forHand(band.workOrder.getCompound("Job"),hand.getUUID());
        book = PlanetSupply.view(band.workOrder,job);
        var selected = Workshop.role(job,hand.getUUID());
        role = selected!=null ? selected : matches(job,"A",hand.getUUID()) ? "A" : "B";
        actor = job.getCompound(role);
        bag = hand.jobs.freight;
        product = ItemStack.of(job.getCompound("Product"));
        now = level.getGameTime();
    }

    static boolean matches(CompoundTag job, String role, UUID id) {
        var who = job.getCompound(role);
        return who.hasUUID("Worker") && who.getUUID("Worker").equals(id);
    }

    static boolean assigned(ServerLevel level, HandEntity hand) {
        Band band = BandData.get(level).forHand(hand.getUUID());
        if (band == null || !band.workOrder.contains("Job")) return false;
        var job = band.workOrder.getCompound("Job");
        return Workshop.role(FactoryFleet.forHand(job,hand.getUUID()),hand.getUUID())!=null;
    }

    static boolean latePower(ServerLevel level, HandEntity hand, Band band) {
        if (hand.jobs.nextPowerScan > level.getGameTime() || !band.workOrder.contains("Job")) return false;
        var job = band.workOrder.getCompound("Job");
        if (!job.contains("Line") || !matches(job,"A",hand.getUUID()) || job.getBoolean("Active")
                || !job.getString("Stage").equals("完成") || job.getBoolean("PowerDone")) return false;
        hand.jobs.nextPowerScan = level.getGameTime()+80;
        return ModList.get().isLoaded("gtceu") && CrewOrders.eligible(hand,band)
                && LinePower.resume(new CrewOrder(level,hand,band));
    }

    static void tick(ServerLevel level, HandEntity hand, Band band) {
        var tools = hand.jobs;
        if (tools.dispatchAfter > level.getGameTime()) return;
        tools.dispatchAfter = level.getGameTime() + 5;
        var work = new CrewOrder(level, hand, band);
        if (!work.job.getBoolean("Active") || !matches(work.job, work.role, hand.getUUID())) return;
        try {
            if (!band.commander.equals(hand.commander()) || !work.job.hasUUID("Issuer")
                    || !band.canManage(work.job.getUUID("Issuer")) || !band.commander.equals(work.job.getUUID("Team"))
                    || band.effectiveOrder(hand.getUUID()) != Order.WORK || !ForgeEventFactory.getMobGriefingEvent(level, hand)) {
                work.pause("派工权限、工作指令或生物破坏规则不允许操作");
                return;
            }
            if (hand.isPassenger()) return;
            if (work.actor.contains("Meal")) {
                work.actor.remove("Meal");
                tools.routeTicks = 0;
            }
            Continuity.review(work);
            work.advance();
        } finally {
            work.receipt();
            FactoryFleet.refresh(work.book.getCompound("Job"));
            BandData.get(level).setDirty();
        }
    }

    void receipt() {
        var text = new StringJoiner("、");
        for (int i = 0; i < bag.getContainerSize(); i++) {
            var item = bag.getItem(i);
            if (!item.isEmpty()) text.add(item.getHoverName().getString() + "×" + item.getCount());
        }
        actor.putString("Load", text.length() == 0 ? "空" : text.toString());
        actor.putString("Location", level.dimension().location() + " " + hand.blockPosition().toShortString());
    }

    void pause(String why) {
        if (job.hasUUID("HaulTeacher")) TeachingEvidence.haulPause(this);
        // Route updates overwrite Message while rechecking stock. Keep the last
        // alert separate so an unchanged shortage doesn't spam the issuer.
        if (!why.equals(actor.getString("LastAlert")) || now - actor.getLong("AlertAt") >= 1200) {
            var player = level.getServer().getPlayerList().getPlayer(job.getUUID("Issuer"));
            if (player != null) player.sendSystemMessage(hand.getName().copy().append("  ").append(CrewText.report(why)));
            actor.putString("LastAlert",why);
            actor.putLong("AlertAt",now);
        }
        actor.putString("Message", why);
        cn.minerealms.astracivilization.storage.NpcDeliberation.consider(hand,"检查停工原因",why,true);
        hand.jobs.dispatchAfter = now + 30;
        TaskTrace.waitFor(this,why);
        hand.getNavigation().stop();
    }

    String stage() { return job.getString("Stage"); }
    void stage(String next) {
        if (!next.equals("巡检") && !next.equals("看机") && !next.equals("联产清查"))
            job.remove("StockSurvey");
        job.putString("Stage", next);
        actor.remove("Message");
        hand.jobs.routeTicks = 0;
    }

    String machineKey() {
        String key=job.getString("Mill");
        return FactoryFleet.machine(key) ? key : "机器";
    }

    BlockPos site(String key) {
        var place = job.contains("Freight") && key.equals("交付箱") ? job.getCompound("Freight")
                : book.getCompound(key.equals("机器") ? machineKey() : key);
        if (!level.dimension().location().toString().equals(place.getString("World"))) return null;
        return BlockPos.of(place.getLong("At"));
    }

    Direction face(String key) { return Direction.from3DDataValue(book.getCompound(key.equals("机器") ? machineKey() : key).getInt("Face")); }

    boolean reach(String key) {
        var pos = site(key);
        return reach(key,pos);
    }

    boolean blockedRoute;

    boolean reach(String key,BlockPos pos) {
        blockedRoute=false;
        if (pos == null) { pause("请在当前维度指定 " + key); return false; }
        if (!level.hasChunkAt(pos)) { pause(key + " 区块暂未加载 " + pos.toShortString()); return false; }
        if (HandStorage.inReach(level, hand, pos)) {
            hand.getNavigation().stop();
            hand.jobs.routeTicks = 0;
            hand.brain.arrived(pos);
            NpcReasoning.verified(hand,"前往"+key,pos);
            // Assembly points and merely inspecting a location never reserve it.
            return switch(key) {
                case "机器","流体输入仓","物品输入","输出总线","流体输出仓","供氧机","接电点","发货总线","收货口","维护仓" ->
                        port(key,pos);
                default -> true;
            };
        }
        if (!pos.equals(hand.jobs.routeTarget)) {
            hand.jobs.routeTarget = pos;
            hand.jobs.routeTicks = 0;
        }
        if (hand.brain.routeDeferred(pos) || ++hand.jobs.routeTicks > 48 || !pos.closerToCenterThan(hand.position(),48)) {
            hand.jobs.routeTicks = 0;
            if (hand.brain.congested(pos)) {
                actor.putString("Message",key+" 通道拥挤，等候绕行 "+pos.toShortString());
                hand.jobs.dispatchAfter=now+8;
                return false;
            }
            blockedRoute=true;
            NpcReasoning.failed(hand,"前往"+key,pos,NpcReasoning.Cause.PATH);
            pause(key + " 无安全通道，请玩家清障或打开通道 " + pos.toShortString());
            return false;
        }
        actor.putString("Message", "前往" + key + " " + pos.toShortString());
        hand.brain.walkToStorage(pos, 1.0);
        return false;
    }

    private boolean port(String key,BlockPos pos) {
        if (HandJobs.turn(level,pos,hand)) return true;
        actor.putString("Message",key+" 正在交接，原货保留 "+pos.toShortString());
        hand.jobs.dispatchAfter=now+2;
        return false;
    }

    Container box(String key) {
        var mark=book.getCompound(key);
        if (mark.hasUUID("Issuer") && !band.canManage(mark.getUUID("Issuer"))) {
            pause(key+" 的登记人已失去权限，原单和随身物资保留");
            return null;
        }
        if (!reach(key)) return null;
        var pos = site(key);
        var inventory = HandStorage.forOrder(level, band, pos);
        if (inventory == null || !HandStorage.unlocks(level, pos, hand)
                || !CrewSpace.mayUse(level, pos, band.commander)) {
            NpcReasoning.failed(hand,"打开"+key,pos,NpcReasoning.Cause.ACCESS);
            pause(key + " 被锁定或未授权 " + pos.toShortString());
            return null;
        }
        if (!port(key,pos)) return null;
        NpcStorageLids.open(level, pos, hand);
        ZombieChestOwnership.recordUse(level, pos);
        WorkEvidence.see(this,key,pos,inventory);
        NpcReasoning.verified(hand,"打开"+key,pos);
        return inventory;
    }

    static boolean same(ItemStack a, ItemStack b) { return !a.isEmpty() && ItemStack.isSameItemSameTags(a,b); }
    static int count(Container box, ItemStack sample) {
        int n = 0;
        for (int i = 0; i < box.getContainerSize(); i++)
            if (same(box.getItem(i),sample)) n += box.getItem(i).getCount();
        return n;
    }

    int reserve(String key, ItemStack sample) {
        int protectedStock=Math.max(reserve(book,key,sample),DockPermit.reserve(this,key,sample));
        // Several labels may point at one physical barrel. Changing the label
        // cannot release protected stock or duplicate a production source.
        var site=book.getCompound(key);
        if (site.contains("At") && (book.contains("Keep") || job.contains("ProtectedSource"))) {
            for (var alias:List.of("仓库","仓库2","仓库3","原料箱",Workshop.BOX,"交付箱","成品仓","备件箱","工具箱")) {
                if (alias.equals(key) || !sameSite(site,book.getCompound(alias))) continue;
                protectedStock=Math.max(protectedStock,reserve(book,alias,sample));
            }
        }
        String origin=job.getString("ProtectedSource");
        if ((key.equals(origin) || sameSite(site,book.getCompound(origin))) && same(product,sample))
            protectedStock=Math.max(protectedStock,job.getInt("ProtectedQuantity"));
        if (!job.contains("Depot")) return protectedStock;
        if (job.contains("Line") && key.equals(LineOrders.BOX)) protectedStock=Math.max(protectedStock,reserve(book,"仓库",sample));
        else if (!key.equals("仓库")) return protectedStock;
        return Math.max(protectedStock,PlanetSupply.keep(book,job,sample));
    }

    static boolean sameSite(CompoundTag a,CompoundTag b) {
        return a.contains("At",4) && b.contains("At",4) && a.contains("World",8)
                && a.getLong("At")==b.getLong("At") && a.getString("World").equals(b.getString("World"));
    }

    static int reserve(CompoundTag book,String key,ItemStack sample) {
        int keep = 0;
        var keyId = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(sample.getItem());
        if (book.getBoolean("KeepPump") && keyId != null && keyId.getPath().contains("electric_pump")) keep = 1;
        var limits = book.getCompound("Keep");
        for (String name : limits.getAllKeys()) {
            var row = limits.getCompound(name);
            if ((key.equals(row.getString("Box")) || row.getString("Box").equals("*"))
                    && same(sample, ItemStack.of(row))) keep = Math.max(keep, row.getInt("Min"));
        }
        return keep;
    }

    // All callers run on the server thread, after arriving at the registered box.
    int take(String key, Container box, ItemStack kind, int max, int slot) {
        if (max <= 0 || kind.isEmpty()) return 0;
        var held = bag.getItem(slot);
        if (!held.isEmpty() && !same(held, kind)) return 0;
        // Removing the last unit mutates the source stack. Keep the matching key stable across slots.
        kind = kind.copyWithCount(1);
        int before = count(box, kind);
        int want = Math.min(Math.min(max, before - reserve(key, kind) - FactoryFleet.reserved(this,key,kind)), kind.getMaxStackSize() - held.getCount());
        int moved = 0;
        for (int i = 0; i < box.getContainerSize() && moved < want; i++) {
            if (!same(box.getItem(i), kind)) continue;
            var actual = box.removeItem(i, want - moved);
            if (actual.isEmpty()) continue;
            if (held.isEmpty()) { held = actual; bag.setItem(slot, held); }
            else held.grow(actual.getCount());
            moved += actual.getCount();
            box.setChanged();
        }
        if (before - count(box, kind) != moved) pause("库存变动异常，请核对 " + key);
        if (moved>0) TaskTrace.progress(this);
        return moved;
    }

    int put(Container box, int slot, int max) {
        var held = bag.getItem(slot);
        if (held.isEmpty() || max <= 0) return 0;
        int before = count(box, held);
        int amount = Math.min(held.getCount(), max);
        var copy = held.copyWithCount(amount);
        HandJobs.insert(box, copy);
        int accepted = count(box, held) - before;
        if (accepted < 0 || accepted > amount || accepted != amount - copy.getCount()) {
            pause("目的容器回执异常，请玩家检查");
            return 0;
        }
        held.shrink(accepted);
        if (accepted>0) {
            if (slot==8 && held.isEmpty()) ToolReturn.settled(this);
            TaskTrace.progress(this);
        }
        return accepted;
    }

    void advance() {
        if (job.hasUUID("HaulTeacher") && !band.canManage(job.getUUID("HaulTeacher"))) {
            pause("搬运示范者已撤权，暂停原单。请管理者复核或取消");return;
        }
        if (job.hasUUID("Rule")) {
            if (!ModList.get().isLoaded("gtceu")) { pause("格雷未加载，保留工厂订单"); return; }
            if (job.contains("Depot") && PlanetSupply.advance(this)) return;
            if (!job.getBoolean("Surveyed")) { FactoryOffice.service(this); job.putBoolean("Surveyed",true); }
            if (job.contains("Freight") && FactoryOffice.freight(this)) return;
        }
        if (job.contains("Tank")) {
            if (ModList.get().isLoaded("gtceu")) FluidDelivery.tick(this);
            else pause("未安装 GTCEu，保留流体订单");
            return;
        }
        if (job.contains("Workshop") && !LineSite.assistant(role)) {
            Workshop.tick(this);
            return;
        }
        if (stage().equals("施工") || stage().equals("接电") || stage().equals("还钳")) {
            if (ModList.get().isLoaded("gtceu")) LineWork.tick(this);
            else pause("未安装 GTCEu，保留施工进度");
            return;
        }
        if (stage().equals("月面") || stage().equals("飞行")) {
            if (ModList.get().isLoaded("immersiveastra")) CrewSpace.lunar(this);
            else pause("缺少 Immersive Astra，保留订单");
            return;
        }
        if (role.equals("B")) { pack(); return; }
        if (stage().equals("转补")) {
            var key=job.getString("ReturnSupply");
            var dest=box(key);
            if (dest==null) return;
            put(dest,7,64);
            if (!bag.getItem(7).isEmpty()) { pause(key+" 放不下代制补给"); return; }
            job.remove("ReturnSupply");
            job.remove("PackHelp");
            stage("装货");
            return;
        }
        switch (stage()) {
            case "清点" -> {
                var dest = box("交付箱");
                if (dest == null) return;
                int have=count(dest,product);
                if (job.hasUUID("Rule") && FactoryOffice.check(this,have)) return;
                int missing = Math.max(0, job.getInt("Count") - have);
                job.putInt("Need", missing);
                job.putLong("CountedAt",now);
                job.putInt("Counted",job.getInt("Count")-missing);
                if (job.contains("Threshold") && !job.getBoolean("Triggered")) {
                    if (job.getInt("Count") - missing >= job.getInt("Threshold")) {
                        job.putInt("Need",0);
                        stage("库存充足");
                        job.putBoolean("Active",false);
                        return;
                    }
                    job.putBoolean("Triggered",true);
                }
                if (missing == 0) ready();
                else if (job.getBoolean("Cooperate")) {
                    if (!Workshop.begin(this,product,missing,"交货")) pause("请检查协作箱和目标样品");
                } else stage("现货");
            }
            case "现货" -> {
                String from = fetch(SupplyPlan.Need.STOCK,"现货",job.getBoolean("HaulOnly")?new String[]{"仓库"}:new String[]{"仓库","仓库2","仓库3"},
                        "交付箱", item -> same(item,product),job.getInt("Need"),0,true);
                if ("".equals(from) && job.getBoolean("HaulOnly")) {
                    stage("清点");
                    pause("示范搬运的仓库现货不足，保留原单等候补货");
                } else if (from != null) stage(from.isEmpty() ? "巡检" : "交货");
            }
            case "交货" -> {
                var dest = box("交付箱");
                if (dest == null) return;
                int missing = Math.max(0, job.getInt("Count") - count(dest, product));
                int moved = put(dest, 0, missing);
                if (job.hasUUID("HaulTeacher")) TeachingEvidence.haulReceipt(this,moved);
                if (job.contains("Trial")) job.putInt("TrialStored",job.getInt("TrialStored")+moved);
                missing -= moved;
                job.putInt("Need", missing);
                job.putLong("CountedAt",now);
                job.putInt("Counted",job.getInt("Count")-missing);
                if (!bag.getItem(0).isEmpty()) {
                    if (missing == 0) stage("余料");
                    else pause("交付箱已满 " + site("交付箱").toShortString());
                } else if (job.getInt("Pending") > 0) stage("收线");
                else if (missing == 0 || job.contains("Trial")) ready();
                else stage("清点");
            }
            case "余料" -> {
                String store = !job.getBoolean("HaulOnly") && book.contains("成品仓") ? "成品仓" : "仓库";
                var dest = box(store);
                if (dest == null) return;
                put(dest, 0, 64);
                if (!bag.getItem(0).isEmpty()) pause("成品仓已满，请腾出位置");
                else if (job.contains("Trial")) complete();
                else if (job.getInt("Pending") > 0) stage("收线");
                else stage("清点");
            }
            case "清输出" -> {
                var dest=box("成品仓");
                if (dest==null) return;
                put(dest,0,64);
                if (bag.getItem(0).isEmpty()) stage("看机");
                else pause("成品仓已满，请清理后继续");
            }
            case "装货", "集合" -> pack();
            default -> {
                if (ModList.get().isLoaded("gtceu")) FactoryWork.tick(this);
                else { stage("清点"); pause("库存不足，未安装 GTCEu，等待仓库补货"); }
            }
        }
    }

    // Returns the supplying key, "" when all accessible stores lack stock, or null
    // while travelling / waiting. No change of stage authorizes a second withdrawal.
    String fetch(SupplyPlan.Need need, String purpose, String[] sources, String destination,
                 java.util.function.Predicate<ItemStack> accepts, int quantity, int slot, boolean partial) {
        var planner = new SupplyPlan(level, hand, need, job.getUUID("Id")+"/"+purpose, site(destination));
        for (var key : sources) planner.add(key,site(key));
        var held = bag.getItem(slot);
        if (!held.isEmpty()) {
            if (!accepts.test(held) || held.getCount() > quantity && !partial) {
                pause("原货仍在身上，请核对 " + held.getHoverName().getString());
                return null;
            }
            if (partial || held.getCount() == quantity) return actor.getString("LastSupply");
        }
        var choice = planner.choose();
        if (choice != null) {
            var pos = choice.pos();
            String key = choice.key();
            if (!HandStorage.inReach(level,hand,pos)) {
                if (planner.stalled(choice)) {
                    planner.fail(choice,SupplyPlan.Failure.BLOCKED);
                    hand.getNavigation().stop();
                } else {
                    actor.putString("Message","前往"+key+" "+pos.toShortString()+planner.estimate());
                    hand.brain.walkToStorage(pos,1.0);
                    return null;
                }
            } else {
                hand.getNavigation().stop();
                var box = HandStorage.forOrder(level,band,pos);
                if (box == null || !HandStorage.unlocks(level,pos,hand) || !CrewSpace.mayUse(level,pos,band.commander)
                        || job.contains("Line") && (!(level.getPlayerByUUID(job.getUUID("Issuer")) instanceof net.minecraft.server.level.ServerPlayer builder)
                        || !level.mayInteract(builder,pos) || HandStorage.locked(level,pos))
                        || HandStorage.streetBin(level,pos)) planner.fail(choice,SupplyPlan.Failure.DENIED);
                else if (!HandJobs.turn(level,pos,hand)) {
                    if (!planner.hasAlternative()) {
                        actor.putString("Message",key+" 正在交接，等待轮到取货 "+pos.toShortString());
                        hand.jobs.dispatchAfter=now+2;
                        return null;
                    }
                    planner.fail(choice,SupplyPlan.Failure.BUSY);
                }
                else {
                    NpcStorageLids.open(level,pos,hand);
                    ZombieChestOwnership.recordUse(level,pos);
                    WorkEvidence.see(this,key,pos,box);
                    int missing = quantity - held.getCount();
                    for (int i=0; i<box.getContainerSize(); i++) {
                        var item = box.getItem(i);
                        if (item.isEmpty() || !accepts.test(item) || !held.isEmpty() && !same(held,item)) continue;
                        int available = count(box,item) - reserve(key,item);
                        if (available < (partial ? 1 : missing)) continue;
                        int moved = take(key,box,item,missing,slot);
                        if (moved <= 0) continue;
                        if (need==SupplyPlan.Need.CUTTER) ToolReturn.borrowed(this,pos,slot);
                        actor.putString("LastSupply",key);
                        planner.success(choice);
                        if (partial || moved == missing) return key;
                        pause("实领数量发生变化，保留已领物资并复查");
                        return null;
                    }
                    // The same visit can supply an ingredient quote if no finished stock was taken.
                    if (need==SupplyPlan.Need.STOCK && job.getBoolean("Adaptive") && job.getBoolean("Process")
                            && !book.contains("维护仓") && ModList.get().isLoaded("gtceu"))
                        FactoryProcess.quoteStock(this,key,box);
                    boolean loan=need==SupplyPlan.Need.CUTTER && ToolReturn.out(level,pos);
                    if (loan) hand.jobs.traffic.waitFor(level,hand,pos,DockTraffic.Kind.CUTTER);
                    planner.fail(choice,loan?SupplyPlan.Failure.LOAN:SupplyPlan.Failure.EMPTY);
                }
            }
            if (planner.hasAlternative()) return null;
        }
        planner.endSweep();
        // Don't order another batch when stock in an inaccessible store is unverified.
        if (planner.unknown()!=null) {
            if (need==SupplyPlan.Need.STOCK) job.remove("StockSurvey");
            pause(planner.report()+"，保留原单等候复查");
            return null;
        }
        return "";
    }

    void ready() {
        if (job.getBoolean("Moon")) stage("装货");
        else complete();
    }

    void complete() {
        if (job.hasUUID("HaulTeacher")) TeachingEvidence.haulComplete(this);
        if (job.contains("Trial") && ModList.get().isLoaded("gtceu")) { CommissionGT.finish(this); return; }
        if (job.hasUUID("Rule")) FactoryOffice.finish(this);
        stage("完成");
        cn.minerealms.astracivilization.storage.NpcDeliberation.consider(hand,"核对交付","已完成原单，等下一项安排。",false);
        if (job.contains("FuelReport") && job.contains("FuelBefore")) {
            job.remove("FuelCheck");
            job.putString("FuelReport",job.contains("PowerReturned")?"已复查回电，本单交付完成":"补给后交付完成，未独立确认回电");
        }
        receipt();
        job.putBoolean("Active", false);
        var player = level.getServer().getPlayerList().getPlayer(job.getUUID("Issuer"));
        if (player != null) player.sendSystemMessage(CrewText.tr("progress.completed", CrewOrders.describeMessage(job)));
    }

    void pack() {
        if (role.equals("A") && !product.isEmpty() && !actor.getBoolean("Packed")) {
            var dest = box("交付箱");
            if (dest == null) return;
            int amount = job.getInt("Count");
            if (count(dest, product) - reserve("交付箱",product) < amount) {
                pause("交付箱不足或触及保留量，等待补足");
                return;
            }
            if (take("交付箱", dest, product, amount, 0) != amount) { pause("交付箱实际取货不符"); return; }
            actor.putBoolean("Packed", true);
        }
        var list = job.getCompound("Supplies");
        if (job.contains("PackHelp")) {
            String key = job.getString("PackHelp");
            var row = list.getCompound(key);
            if (role.equals("A") && stage().equals("装货")) {
                if (!bag.getItem(7).isEmpty()) { pause("转补槽占用，请核对原料"); return; }
                var store = box(row.getString("Box"));
                if (store==null) return;
                var sample = ItemStack.of(row);
                int need = row.getInt("Short") - Math.max(0,count(store,sample)-reserve(row.getString("Box"),sample));
                if (need <= 0) { job.remove("PackHelp"); return; }
                if (Workshop.begin(this,sample,need,"转补")) job.putString("ReturnSupply",row.getString("Box"));
                else { job.remove("PackHelp"); pause("缺少可制作补给或协作箱"); }
            } else actor.putString("Message","等待同伴补齐 "+row.getString("Box"));
            return;
        }
        for (int i = 1; i <= 6; i++) {
            var row = list.getCompound("S"+i);
            if (!row.getString("Carrier").equals(role)) continue;
            int need = row.getInt("Amount") - bag.getItem(i).getCount();
            if (need <= 0) continue;
            String from = row.getString("Box");
            var store = box(from);
            if (store == null) return;
            var sample = ItemStack.of(row);
            int moved = take(from, store, sample, need, i);
            if (moved < need && book.contains(Workshop.BOX) && WorkshopRecipes.plain(sample)) {
                row.putInt("Short",need-moved);
                job.putString("PackHelp","S"+i);
                job.getCompound("A").remove("Ready");
                actor.putString("Message","求助补给 "+sample.getHoverName().getString()+" ×"+(need-moved));
            } else if (moved < need) pause(from + " 缺 " + sample.getHoverName().getString() + "×" + (need-moved)
                    + "，另保留 " + reserve(from,sample));
            return;
        }
        if (!reach("集合点")) { actor.remove("Ready"); return; }
        actor.putBoolean("Ready", true);
        actor.putString("Message", "已就位，待船主确认");
        if (!stage().equals("集合") && job.getCompound("A").getBoolean("Ready")
                && job.getCompound("B").getBoolean("Ready")) stage("集合");
        hand.jobs.dispatchAfter = now + 20;
    }
}
