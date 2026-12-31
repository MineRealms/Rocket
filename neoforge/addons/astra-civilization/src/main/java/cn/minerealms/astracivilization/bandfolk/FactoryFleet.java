package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.fml.ModList;

/** The parent is a dispatch board. Each lane still owns exactly one normal order and one saved freight bag. */
final class FactoryFleet {
    static final int MACHINES=32, DEPTH=12, LANES=8;
    private FactoryFleet() {}

    static String site(String prefix,int i) { return i==1?prefix:prefix+i; }

    static Set<String> sites(Set<String> original) {
        var keys=new LinkedHashSet<>(original);
        for (int i=1;i<=MACHINES;i++) keys.add(site("机器",i));
        for (int i=1;i<=LANES;i++) keys.add(site("流体交付罐",i));
        return Collections.unmodifiableSet(keys);
    }

    static boolean machine(String key) { return key.startsWith("机器") && CrewOrders.SITES.contains(key); }

    static List<String> machines(CompoundTag book) {
        var names=new ArrayList<String>();
        for (int i=1;i<=MACHINES;i++) {
            var key=site("机器",i);
            if (book.contains(key)) names.add(key);
        }
        return names;
    }

    static List<CompoundTag> jobs(CompoundTag board) {
        if (!board.contains("Lanes")) return List.of(board);
        var jobs=new ArrayList<CompoundTag>();
        for (var row:board.getList("Lanes",10)) jobs.add((CompoundTag)row);
        return jobs;
    }

    static CompoundTag forHand(CompoundTag board,UUID id) {
        if (!board.contains("Lanes")) return board;
        for (var job:jobs(board)) if (Workshop.role(job,id)!=null) return job;
        return new CompoundTag();
    }

    static void refresh(CompoundTag board) {
        if (board.contains("Lanes")) board.putBoolean("Active",jobs(board).stream().anyMatch(j->j.getBoolean("Active")));
    }

    static boolean parallel(CompoundTag job) {
        return job.getBoolean("Process") && !job.getBoolean("Moon") && !job.contains("Threshold");
    }

    static String order(ServerPlayer player,BandData.Band band,String[] words) {
        var book=band.workOrder;
        var board=book.getCompound("Job");
        boolean liquid=words[0].equals("流体");
        var sample=player.getMainHandItem();
        if (!ModList.get().isLoaded("gtceu") || !book.contains("机器") || !book.contains("仓库")
                || book.contains("输入箱") || book.contains("输出箱"))
            return "请登记仓库和格雷机器，并解绑外接输入箱、输出箱";
        if (words.length<2 || words.length>(liquid?4:3) || !words[1].matches("[1-9][0-9]{0,6}")
                || words.length>=3 && (!words[2].matches("[1-9][0-9]{0,2}") || Integer.parseInt(words[2])>256)
                || words.length==4 && !words[3].matches("[1-8]"))
            return "手持样品 /ia crew 并线 件数 [总批次] 或 流体 毫桶 [总批次] [罐号1–8]";
        int count=Integer.parseInt(words[1]);
        int limit=words.length>=3?Integer.parseInt(words[2]):16;
        var dest=liquid?site("流体交付罐",words.length==4?Integer.parseInt(words[3]):1):"交付箱";
        if (!book.contains(dest)) return "请先登记 "+dest;
        if (sample.isEmpty() || !liquid && count>sample.getMaxStackSize()) return "手持目标样品，物品订单一组以内";
        var fluid=liquid?FluidUtil.getFluidContained(sample.copyWithCount(1)).orElse(FluidStack.EMPTY):FluidStack.EMPTY;
        if (liquid && fluid.isEmpty()) return "请手持装有目标流体的桶或储液单元";
        if (board.getBoolean("Active")) {
            int active=0;
            for (var j:jobs(board)) {
                if (!j.getBoolean("Active")) continue;
                if (!parallel(j)) return "请等待当前非联产订单完成";
                if (liquid?dest.equals(j.getString("Tank")):!j.contains("Tank") && CrewOrder.same(sample,NeoCivilCompat.item(j.getCompound("Product"))))
                    return "目标已在生产，请查看进度";
                active++;
            }
            if (active>=LANES) return "并行工位已满";
        }
        var at=BlockPos.of(book.getCompound(dest).getLong("At"));
        var workers=player.serverLevel().getEntitiesOfClass(HandEntity.class,player.getBoundingBox().inflate(48),
                h->CrewOrders.eligible(h,band) && !CrewOrder.assigned(player.serverLevel(),h));
        var worker=workers.stream().min(Comparator.comparingDouble(h->CrewBrain.leader(h,at,false)
                -(book.hasUUID("First") && book.getUUID("First").equals(h.getUUID())?1000:0))).orElse(null);
        if (worker==null) return "需要附近一名空闲、处于干活指令的受雇伙计";
        var order=CrewOrders.build(band,player.getUUID(),worker,null,sample,count);
        order.putBoolean("Process",true);
        order.putInt("Batches",limit);
        if (liquid) {
            order.putString("Tank",dest);
            order.put("Fluid",fluid.save(NeoCivilCompat.REGISTRIES));
        }
        int number=append(book,order);
        BandData.get(player.serverLevel()).setDirty();
        return "工线 "+number+"  "+worker.getName().getString()+"  "+(liquid?fluid.getDisplayName().getString():sample.getHoverName().getString())
                +" 补至 "+count+(liquid?" mB":" 件")+"，最多 "+limit+" 批";
    }

    static int append(CompoundTag book,CompoundTag next) {
        var old=book.getCompound("Job");
        var board=new CompoundTag();
        var rows=new ListTag();
        if (old.getBoolean("Active")) for (var job:jobs(old)) rows.add(job);
        int slot=0;
        while (slot<rows.size() && rows.getCompound(slot).getBoolean("Active")) slot++;
        if (slot==rows.size()) rows.add(next); else rows.set(slot,next);
        board.put("Lanes",rows);
        board.putBoolean("Active",true);
        board.putBoolean("Process",true);
        board.putUUID("Team",next.getUUID("Team"));
        book.put("Job",board);
        return slot+1;
    }

    static CompoundTag lane(CompoundTag board,String number) {
        if (!number.matches("[1-8]")) return new CompoundTag();
        var lanes=jobs(board);
        int index=Integer.parseInt(number)-1;
        return index<lanes.size()?lanes.get(index):new CompoundTag();
    }

    static String summary(CompoundTag board) {
        var out=new StringJoiner("\n");
        int i=0;
        for (var job:jobs(board)) {
            boolean fluid=job.contains("Tank");
            var label=fluid?FluidStack.parseOptional(NeoCivilCompat.REGISTRIES, job.getCompound("Fluid")).getDisplayName()
                    :NeoCivilCompat.item(job.getCompound("Product")).getHoverName();
            var a=job.getCompound("A");
            out.add("工线 "+(++i)+" "+label.getString()+" "+job.getString("Stage")+" "+a.getString("Name")+" 目标 "
                    +job.getInt("Count")+(fluid?" mB "+job.getString("Tank"):" 件")+" 待交 "+job.getInt("Need")+(fluid?" mB":" 件")
                    +" 批次 "+job.getInt("Cycles")+"/"+job.getInt("Batches")+" "+job.getString("Mill")+" "+a.getString("Message"));
        }
        return out.toString();
    }

    // Subtract only pending pickups. Once taken the real stock already reflects that withdrawal.
    static int reserved(CrewOrder w,String source,ItemStack sample) {
        int n=0;
        var here=w.book.getCompound(source);
        for (var job:jobs(w.book.getCompound("Job"))) {
            if (job==w.job || !job.getBoolean("Active")) continue;
            var s=job.getCompound("Industrial");
            if (s.getBoolean("Return")) continue;
            var rows=s.getCompound("Lot").getList("Rows",10);
            if (rows.isEmpty()) continue;
            var view=PlanetSupply.view(w.band.workOrder,job);
            for (var element:rows) {
                var row=(CompoundTag)element;
                if (row.getBoolean("Loaded") || row.getBoolean("Done")) continue;
                String name=row.getString("From");
                var other=view.getCompound(name);
                // Different registrations can refer to one physical barrel. A
                // volunteer's virtual key, conversely, is scoped to their UUID.
                if (source.startsWith("@") ? !source.equals(name) :
                        !other.contains("At") || !here.contains("At") || other.getLong("At")!=here.getLong("At")
                        || !other.getString("World").equals(here.getString("World"))) continue;
                if (CrewOrder.same(sample,NeoCivilCompat.item(row))) n+=row.getInt("Qty");
            }
        }
        return n;
    }

    static boolean claimed(CrewOrder w,IndustryPort port) {
        if (!w.book.getCompound("Job").contains("Lanes")) return false;
        for (var job:jobs(w.book.getCompound("Job"))) {
            if (job==w.job || !job.getBoolean("Active")) continue;
            var machine=PlanetSupply.view(w.band.workOrder,job).getCompound("机器");
            if (machine.contains("World") && !machine.getString("World").equals(w.level.dimension().location().toString())) continue;
            var state=job.getCompound("Industrial");
            if (!state.contains("Lot") || state.getBoolean("Return")) continue;
            var lot=state.getCompound("Lot");
            if (lot.getLong("At")==port.at.asLong()) return true;
            for (long pos:lot.getLongArray("Locks")) if (port.locks.contains(pos)) return true;
        }
        return false;
    }
}
