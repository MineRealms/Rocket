package cn.minerealms.astracivilization.bandfolk;

import static cn.minerealms.astracivilization.bandfolk.CrewOrder.*;
import java.util.Comparator;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.fml.ModList;
import static cn.minerealms.astracivilization.bandfolk.CrewOrder.*;

/** Standing mandates are reusable thresholds. Purchase allowances are finite, even across restarts. */
final class Demand {
    static final String MARKET = "寄售箱";
    private Demand() {}

    static String configure(BandData.Band band, UUID issuer, String[] args, ItemStack sample) {
        var book = band.workOrder;
        String verb = args[0];
        if (verb.equals("停供")) {
            book.remove("StockRules");
            book.remove("Prices");
            book.remove("BaseSupply");
            return "已关闭常备、采购和基地领料授权。已开工的订单请单独取消";
        }
        if (!verb.equals("常备") && !verb.equals("采购") && !verb.equals("基地领用")) return null;
        boolean stock = verb.equals("常备"), base = verb.equals("基地领用");
        int at = stock ? 2 : 1;
        if (sample.isEmpty() || args.length != at + 2
                || !args[at].matches("[0-9]{1,2}") || !args[at+1].matches("[1-9][0-9]?"))
            return "手持样品，使用 常备 协作/格雷/联产 下限 补到、采购 每件绿宝石数 总件数 或 基地领用 保留量 总件数";
        int first = Integer.parseInt(args[at]), last = Integer.parseInt(args[at+1]);
        if (last > 64 || !base && !WorkshopRecipes.plain(sample)) return "需要普通可堆叠样品，额度最多64件";
        if (stock) {
            boolean craft = args[1].equals("协作");
            if (first < 1 || first > last || last > sample.getMaxStackSize()
                    || !book.contains("交付箱") || !book.contains("仓库")
                    || (craft ? !book.contains(Workshop.BOX) : (!args[1].equals("格雷") && !args[1].equals("联产"))
                    || args[1].equals("联产") && (book.contains("输入箱") || book.contains("输出箱"))
                    || !ModList.get().isLoaded("gtceu") || !book.contains("机器")))
                return "请先登记交付箱、仓库和协作箱或格雷机器，满足 1 ≤ 下限 ≤ 目标 ≤ 一组";
        } else if (base) {
            if (!book.contains("基地仓") || NeoCivilCompat.hasData(sample) && sample.isDamageableItem())
                return "请先登记基地仓，手持实际补给样品";
        } else if (first < 1 || first > 64 || sample.is(Items.EMERALD)
                || !book.contains(MARKET) || !book.contains(Workshop.BOX)) {
            return "请先登记协作箱和相邻的寄售木桶，每件定价 1–64 绿宝石，不能买绿宝石";
        }
        String key = stock ? "StockRules" : base ? "BaseSupply" : "Prices";
        var rows = book.getList(key, 10);
        int index = 0;
        while (index < rows.size() && !same(NeoCivilCompat.item(rows.getCompound(index)), sample)) index++;
        if (index >= 8) return "同类授权最多八项";
        var row = (CompoundTag) sample.copyWithCount(1).save(NeoCivilCompat.REGISTRIES);
        row.putUUID("Issuer", issuer);
        row.putInt("Min", first);
        row.putInt("Amount", last);
        if (stock) {
            row.putBoolean("Craft", args[1].equals("协作"));
            row.putBoolean("Process",args[1].equals("联产"));
        }
        else row.put("Site", book.getCompound(base ? "基地仓" : MARKET).copy());
        if (index == rows.size()) rows.add(row); else rows.set(index,row);
        book.put(key, rows);
        return verb + " " + sample.getHoverName().getString() + (stock ? " 低于 " + first + " 补至 " + last
                : (base ? " 留 " + first : " 单价 " + first) + " 剩余额度 " + last);
    }

    static String report(CompoundTag book) {
        var out = new StringBuilder();
        for (var key : new String[]{"StockRules","Prices","BaseSupply"}) {
            var rows = book.getList(key,10);
            for (int i=0; i<rows.size(); i++) {
                var r=rows.getCompound(i);
                out.append("\n").append(NeoCivilCompat.item(r).getHoverName().getString());
                if (key.equals("StockRules")) out.append(r.getBoolean("Craft") ? " 协作" : r.getBoolean("Process") ? " 联产" : " 格雷")
                        .append(" 低于 ").append(r.getInt("Min")).append(" 补至 ").append(r.getInt("Amount"));
                else out.append(key.equals("Prices") ? " 单价 " : " 基地保留 ").append(r.getInt("Min"))
                        .append(" 余量 ").append(r.getInt("Amount"));
            }
        }
        return out.toString();
    }

    // Only one worker per band initiates a physical count. Never consume an unseen container remotely.
    static boolean poll(ServerLevel level, HandEntity worker, BandData.Band band) {
        var book = band.workOrder;
        // The brain already runs at configurable intervals. A modulo check here could miss every decision.
        if (!book.contains("StockRules") || level.getGameTime() < book.getLong("StockAfter")
                || book.getCompound("Job").getBoolean("Active")
                || !book.getCompound("交付箱").getString("World").equals(level.dimension().location().toString())) return false;
        var old = book.getCompound("Job");
        if (old.contains("Line") && old.getString("Stage").equals("完成") && !old.getBoolean("PowerDone")) return false;
        var at = BlockPos.of(book.getCompound("交付箱").getLong("At"));
        if (!level.hasChunkAt(at) || !at.closerToCenterThan(worker.position(),32)) return false;
        var rules = book.getList("StockRules",10);
        if (rules.isEmpty()) return false;
        book.putLong("StockAfter",level.getGameTime()+200);
        int i = Math.floorMod(book.getInt("StockIndex"),rules.size());
        var r = rules.getCompound(i);
        book.putInt("StockIndex",(i+1)%rules.size());
        BandData.get(level).setDirty();
        if (!r.hasUUID("Issuer") || !band.canManage(r.getUUID("Issuer"))
                || !book.contains("仓库") || !WorkshopRecipes.plain(NeoCivilCompat.item(r))
                || (r.getBoolean("Craft") ? !book.contains(Workshop.BOX)
                : !book.contains("机器") || !ModList.get().isLoaded("gtceu"))) return false;
        var pick = level.getEntitiesOfClass(HandEntity.class,new AABB(at).inflate(32), h ->
                (!book.hasUUID("First") || book.getUUID("First").equals(h.getUUID()))
                && CrewOrders.eligible(h,band) && !h.isSleeping() && !h.isNoAi() && !h.recovery.hungry()
                && h.getTarget()==null && !h.combatReady() && !h.jobs.pursuingWork() && !h.jobs.storingSupplies()
                && h.jobs.gatherId==null && !CrewBrain.building(h,old) && !HandTerrain.committed(band,h)
                && EventHooks.canEntityGrief(level,h)).stream().min(Comparator.comparingDouble(h ->
                        CrewBrain.leader(h,at,false))).orElse(null);
        if (pick == null) return false;
        CrewOrders.start(band,r.getUUID("Issuer"),pick,null,NeoCivilCompat.item(r),r.getInt("Amount"));
        var job = book.getCompound("Job");
        job.putInt("Threshold",r.getInt("Min"));
        job.putBoolean("Cooperate",r.getBoolean("Craft"));
        if (r.getBoolean("Process")) job.putBoolean("Process",true);
        return pick == worker;
    }

    static CompoundTag allowance(CrewOrder w, boolean lunar, ItemStack item) {
        var rows=w.book.getList(lunar ? "BaseSupply" : "Prices",10);
        for (int i=0; i<rows.size(); i++) {
            var row=rows.getCompound(i);
            if (row.hasUUID("Issuer") && w.band.canManage(row.getUUID("Issuer"))
                    && row.getCompound("Site").equals(w.book.getCompound(lunar ? "基地仓" : MARKET))
                    && same(NeoCivilCompat.item(row),item)) return row;
        }
        return null;
    }

    // Two adjacent vanilla barrels/chests. Check both balances, destinations and live permissions
    // in the same server tick. No simulated stock, virtual credit or persistent duplicate stacks.
    static boolean buy(CrewOrder w, Container bench, ItemStack item, int shortage) {
        var row = allowance(w,false,item);
        if (row == null || shortage <= 0) return false;
        if (row.getInt("Amount") <= 0) { w.pause("采购额度已用完，请补料或重新授权"); return true; }
        var pos = w.site(MARKET);
        var here = w.site(Workshop.BOX);
        if (pos==null || here==null || pos.distManhattan(here)!=1 || pos.getY()!=here.getY()
                || !w.level.hasChunkAt(pos) || !w.level.getBlockState(pos).is(Blocks.BARREL)
                || HandStorage.locked(w.level,pos) || HandStorage.streetBin(w.level,pos)) {
            w.pause("请在协作箱水平相邻位置登记独立、未锁的寄售木桶"); return true;
        }
        var market = w.box(MARKET);
        if (market==null) return true;
        if (!HandStorage.inReach(w.level,w.hand,here) || market==bench) {
            w.pause("请留出能同时够到协作箱和寄售箱的通路"); return true;
        }
        var coin = new ItemStack(Items.EMERALD);
        int price = row.getInt("Min");
        if (price<1 || price>64 || item.is(Items.EMERALD)) return false;
        int n = Math.min(Math.min(shortage,row.getInt("Amount")),64/price);
        n = Math.min(n,count(market,item)-w.reserve(MARKET,item));
        n = Math.min(n,(count(bench,coin)-w.reserve(Workshop.BOX,coin))/price);
        if (n<1) { w.pause("寄售缺货或协作箱缺普通绿宝石，保留原单"); return true; }
        var goods = item.copyWithCount(n);
        var fee = coin.copyWithCount(price*n);
        if (HandJobs.capacity(bench,goods)<n || HandJobs.capacity(market,fee)<price*n) {
            w.pause("寄售箱或协作箱没有收货空位"); return true;
        }
        remove(bench,coin,price*n);
        remove(market,item,n);
        HandJobs.insert(bench,goods);
        HandJobs.insert(market,fee);
        row.putInt("Amount",row.getInt("Amount")-n);
        w.job.putInt("Spent",w.job.getInt("Spent")+n*price);
        w.job.putString("LastHelp","采购 "+item.getHoverName().getString()+" ×"+n);
        return true;
    }

    private static void remove(Container box,ItemStack sample,int n) {
        for (int i=0; i<box.getContainerSize() && n>0; i++)
            if (same(box.getItem(i),sample)) n-=box.removeItem(i,n).getCount();
        box.setChanged();
    }
}
