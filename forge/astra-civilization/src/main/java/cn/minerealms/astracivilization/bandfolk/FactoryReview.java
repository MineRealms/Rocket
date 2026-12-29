package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Evidence and estimates only. Neither a quote nor a diagnosis grants access to a port. */
final class FactoryReview {
    private FactoryReview() {}
    private static final int LIMIT=24;
    static final String SCAN="联产清查";

    static void skip(CrewOrder w,CompoundTag state,int index,String key,BlockPos at,String why) {
        state.putInt("Next",index+1);
        state.putString("Unknown",key+" "+at.toShortString()+" "+why);
        w.job.putString("Reason","联产清点 → "+state.getString("Unknown")+" → 先查其他授权仓，未知库存不采购");
        w.actor.putString("Message",w.job.getString("Reason"));
    }

    static double usefulYield(double expected,int requested) {
        int units=Math.max(1,requested);
        return units/Math.max(1,Math.ceil(units/expected));
    }

    static void compare(CrewOrder w,int choices,String steps,String forecast) {
        w.job.putString("Alternatives",forecast);
        cn.minerealms.astracivilization.storage.NpcReasoning.plan(w.hand,"联产",w.hand.blockPosition(),
                steps.substring(0,Math.min(128,steps.length()))+"，再清点实际产出",choices);
    }

    // Same equipment, location, world and recipe only. A failed batch never modifies a recipe.
    static double risk(CompoundTag book,String world,long at,String recipe,long now,int duration) {
        if (!book.contains("FactoryLessons")) return 0;
        for (var raw:book.getList("FactoryLessons",Tag.TAG_COMPOUND)) {
            var row=(CompoundTag)raw;
            if (row.getLong("At")!=at || !world.equals(row.getString("World")) || !recipe.equals(row.getString("Recipe"))) continue;
            long age=now-row.getLong("Time");
            if (age<0 || age>=48000) return 0;
            return (1-age/48000.0)*(row.getInt("Failures")*300
                    +Math.min(400,Math.max(0,row.getDouble("Mean")-duration)*.2));
        }
        return 0;
    }

    // Estimate handling and wait time for an unfamiliar recipe using two clean
    // batches on this particular line. This never changes EU, recipe or yield.
    static int overhead(CompoundTag book,String world,long site,String recipe,String layout,long now,int ticks) {
        if (layout.isEmpty() || ticks<=0 || !book.contains("FactoryLessons")) return 0;
        var list=book.getList("FactoryLessons",Tag.TAG_COMPOUND);
        int samples=0;
        double total=0;
        for (int i=list.size()-1;i>=0;i--) {
            var row=list.getCompound(i);
            long age=now-row.getLong("Time");
            if (row.getLong("At")!=site || !world.equals(row.getString("World")) || age<0 || age>=48000) continue;
            if (recipe.equals(row.getString("Recipe"))) return 0; // measured costs take precedence
            if (!layout.equals(row.getString("Layout")) || row.getInt("Failures")>0) continue;
            int weight=Math.min(3,row.getInt("Comparable"));
            samples+=weight;
            total+=weight*row.getDouble("Extra")*(1-age/48000.0);
        }
        return samples<2?0:(int)Math.min(Math.min(80,ticks/3.0+4),Math.round(total/samples));
    }

    static void review(CompoundTag book,CompoundTag lot,long now,boolean ok) {
        if (!lot.contains("Recipe") || !lot.contains("World") || !lot.contains("At") || lot.getBoolean("Reviewed")) return;
        lot.putBoolean("Reviewed",true);
        var list=book.getList("FactoryLessons",Tag.TAG_COMPOUND);
        var row=new CompoundTag();
        for (int i=0;i<list.size();i++) {
            var old=list.getCompound(i);
            if (old.getLong("At")==lot.getLong("At") && old.getString("World").equals(lot.getString("World"))
                    && old.getString("Recipe").equals(lot.getString("Recipe"))) {
                list.remove(i);
                if (now>=old.getLong("Time") && now-old.getLong("Time")<48000) row=old;
                break;
            }
        }
        row.putString("Recipe",lot.getString("Recipe"));
        row.putString("World",lot.getString("World"));
        row.putLong("At",lot.getLong("At"));
        row.putLong("Time",now);
        row.putInt("Failures",ok?0:Math.min(4,row.getInt("Failures")+1));
        String layout=lot.getString("Layout");
        if (!layout.equals(row.getString("Layout")) || !ok || lot.getBoolean("Interrupted")) {
            row.remove("Comparable");
            row.remove("Extra");
        }
        if (ok) {
            long elapsed=now-lot.getLong("Started");
            int ticks=lot.getInt("BaseTime");
            if (!layout.isEmpty() && !lot.getBoolean("Interrupted") && ticks>0 && lot.contains("Started")
                    && elapsed>0 && elapsed<=ticks*2L+200) {
                row.putString("Layout",layout);
                int n=Math.min(5,row.getInt("Comparable"));
                row.putDouble("Extra",(row.getDouble("Extra")*n+Math.max(0,elapsed-ticks))/(n+1));
                row.putInt("Comparable",n+1);
            }
            if (lot.contains("Started") && elapsed>0 && elapsed<24000)
                row.putDouble("Mean",row.contains("Mean")?.7*row.getDouble("Mean")+.3*elapsed:elapsed);
            row.putInt("Successes",Math.min(1000000,row.getInt("Successes")+1));
        }
        while (list.size()>=LIMIT) list.remove(0);
        list.add(row);
        book.put("FactoryLessons",list);
    }

    static int horizon(CompoundTag rule) {
        return Math.max(1200,Math.min(12000,(int)Math.ceil(rule.getDouble("DeliveryTime")*1.25)));
    }
    static void delivered(CompoundTag rule,long elapsed) {
        if (elapsed<=0 || elapsed>24000) return;
        double old=rule.getDouble("DeliveryTime");
        rule.putDouble("DeliveryTime",old>0?.65*old+.35*elapsed:elapsed);
    }

    // Two consecutive observations made while loaded. Never extrapolate across chunk gaps.
    static int remaining(CompoundTag history,long now,int energy,int floor) {
        long dt=now-history.getLong("Sample");
        if (!history.contains("Power") || dt<1 || dt>60 || energy<=floor) return -1;
        long drop=(long)history.getInt("Power")-energy;
        if (drop<=0) return -1;
        return (int)Math.min(Integer.MAX_VALUE,dt*(energy-floor)/drop);
    }

    static String report(CompoundTag book) {
        var text=new StringJoiner("\n");
        for (var task:FactoryFleet.jobs(book.getCompound("Job"))) {
            String stage=task.getString("Stage");
            if (stage.isEmpty()) continue;
            text.add((task.getBoolean("Active")?"正在":"上次")+stage+" · "+CrewOrders.describe(task));
            if (task.contains("Reason")) text.add("最近调查  "+task.getString("Reason"));
            if (task.contains("Investigation")) text.add(task.getString("Investigation"));
            if (task.contains("PlantChecks")) text.add(FactoryScenario.report(task));
            if (task.contains("FactoryTrace") || task.contains("StalledLot")) text.add(FactoryTrace.report(task));
            if (task.contains("Alternatives")) text.add(task.getString("Alternatives"));
            if (task.contains("SupplyChain")) text.add("最近核查 "+task.getString("SupplyChain"));
            if (task.contains("Apprentice")) text.add("现场带教 "+task.getString("Apprentice"));
            if (task.contains("PowerPlan")) text.add("供电决策 "+task.getString("PowerPlan"));
            var lot=task.getCompound("Industrial").getCompound("Lot");
            if (lot.contains("Forecast")) text.add(lot.getString("Forecast"));
            if (lot.contains("Flow")) text.add(lot.getString("Flow"));
            if (task.contains("BatchEvidence")) text.add("工序核对 "+task.getString("BatchEvidence"));
            if (task.contains("PowerProof") && Response.gt()) {
                String reading=PowerProof.report(task);
                if (!reading.isEmpty()) text.add(reading);
            }
            if (task.contains("FuelReport")) text.add(task.getString("FuelReport"));
            for (String role:CrewOrder.ROLES) {
                var actor=task.getCompound(role);
                if (actor.contains("LastResume")) text.add(role+" 已接回 "+actor.getInt("Resumes")+" 次，最近离岗 "
                        +actor.getLong("AwayTicks")+" 刻。"+actor.getString("LastResume"));
            }
            if (task.contains("Trail")) text.add(TaskTrace.summary(task));
        }
        var rows=book.getList("FactoryLessons",10);
        for (int i=rows.size()-1;i>=Math.max(0,rows.size()-3);i--) {
            var row=rows.getCompound(i);
            text.add(BlockPos.of(row.getLong("At")).toShortString()+" "+row.getString("Recipe")+" 成功 "+row.getInt("Successes")
                    +" 次，连续失败 "+row.getInt("Failures")+" 次，平均 "+Math.round(row.getDouble("Mean"))+" 刻");
        }
        for (var value:book.getCompound("Office").getList("Rules",10)) {
            var r=(CompoundTag)value;
            if (r.contains("Shift")) text.add("交接 "+r.getString("Shift"));
            if (r.contains("Investigation")) text.add(r.getString("Investigation"));
            if (r.contains("SourceChoice")) text.add("补料取舍 "+r.getString("SourceChoice"));
            if (r.contains("DeliveryTime")) text.add("补货提前量 "+horizon(r)+" 刻，预计缺口 "+r.getInt("Forecast")+" "+r.getString("Note"));
        }
        if (book.contains("ResponseLog")) text.add(Response.report(book));
        return text.length()==0?"还没有可复盘的订单":text.toString();
    }
}
