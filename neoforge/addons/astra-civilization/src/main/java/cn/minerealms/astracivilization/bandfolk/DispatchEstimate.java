package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/** Advisory only. The normal freight ledger must still admit and sign every load. */
final class DispatchEstimate {
    private DispatchEstimate() {}
    private static final String KEY="DispatchEstimate";
    private static final int UNKNOWN=24000;
    record Choice(int score,int seconds,int trips,int shortage,int cost,boolean quoted) {}

    static int runway(CompoundTag history,int count,int goal,long now,double learned) {
        long age=now-history.getLong("Seen");
        double rate=history.getDouble("Rate");
        if (!history.contains("Seen") || age<0 || age>1200) rate=0;
        else if (age>0) rate=(600*rate+Math.max(0,history.getInt("Count")-count))/(600+age);
        history.putLong("Seen",now);
        history.putInt("Count",count);
        history.putDouble("Rate",rate);
        if (count>=goal) return Integer.MAX_VALUE;
        if (count==0) return 0;
        double consumption=Math.max(learned,rate);
        if (consumption<=0.00001) return UNKNOWN+count*1200/Math.max(1,goal);
        return (int)Math.min(UNKNOWN-1,Math.ceil(count/consumption));
    }

    // Compare only other outstanding members of the same source group. Move
    // neither the round-robin cursor nor a flight already holding cargo.
    static CompoundTag first(ServerLevel context,Band team,CompoundTag office,CompoundTag current,long now) {
        var origin=current.getCompound("Pact");
        if (!origin.getBoolean("Triage") || !origin.hasUUID("Supply") || PlanetNetwork.bound(current)
                || !office.getBoolean("Network") || !office.getBoolean("Run")) return current;
        CompoundTag best=current;
        long earliest=Long.MAX_VALUE;
        int reads=0;
        var rows=office.getList("Rules",10);
        int cursor=Math.floorMod(office.getInt("CompareFrom"),Math.max(1,rows.size()));
        for (int i=0;i<rows.size();i++) {
            int idx=(cursor+i)%rows.size();
            var r=rows.getCompound(idx);
            var policy=r.getCompound("Pact");
            if (!policy.getBoolean("Triage") || !policy.hasUUID("Supply")
                    || !origin.getUUID("Supply").equals(policy.getUUID("Supply")) || PlanetNetwork.bound(r)
                    || FreightTerms.frozen(team,r,now) || ColonyGrowth.paused(r)
                    || r.getBoolean("Requote") || r.getInt("DockBalance")>0) continue;
            var depot=r.getCompound("Depot");
            if (!FreightTerms.allowed(team,r) || !FreightTerms.allowed(team,depot)) continue;
            var history=r.getCompound(KEY);
            r.put(KEY,history);
            if (!history.contains("Seen") || now-history.getLong("Seen")>=80 || now<history.getLong("Seen")) {
                // At most two loaded inventory reads per pass. Do not count a sleeping depot as empty.
                if (reads>=2) continue;
                reads++;
                office.putInt("CompareFrom",(idx+1)%rows.size());
                var world=PlanetNetwork.world(context,depot);
                var stock=world==null?null:PlanetSupply.store(world,team,PlanetSupply.pos(depot));
                if (stock==null) {
                    history.putString("Reason","仓库未加载或无法核实");
                    history.remove("Seen");
                    continue;
                }
                var item=NeoCivilCompat.item(r.getCompound("Sample"));
                int count=CrewOrder.count(stock,item);
                var dev=r.getCompound("Development");
                double rate=now-dev.getLong("Seen")<1200 && !dev.getBoolean("Offline")?dev.getDouble("Rate"):0;
                int eta=runway(history,count,r.getInt("Target"),now,rate);
                history.putInt("Runway",eta);
                history.putString("Reason","实存 "+count+"，"+(eta==Integer.MAX_VALUE?"达到目标":
                        eta>=UNKNOWN?"消耗样本不足，按缺口比例排序":"预计 "+(eta/20)+" 秒用完"));
                if (eta==Integer.MAX_VALUE) history.remove("Waiting");
                else if (!history.contains("Waiting")) history.putLong("Waiting",now);
            }
            if (history.getInt("Runway")==Integer.MAX_VALUE) continue;
            long aging=Math.max(0,now-history.getLong("Waiting"));
            long due=policy.contains("Due")?Math.max(0,policy.getLong("Due")-now):Long.MAX_VALUE;
            long priority=Math.min(due,history.getInt("Runway"))-Math.min(50000,aging/4);
            if (history.getLong("Backoff")>now) priority+=100000;
            if (priority<earliest || priority==earliest && r==current) {
                earliest=priority;
                best=r;
            }
        }
        return best;
    }

    static void tried(CompoundTag r,long now) {
        if (!r.contains(KEY)) return;
        var history=r.getCompound(KEY);
        if (PlanetNetwork.bound(r)) {
            history.remove("Waiting");
            history.remove("Backoff");
            history.remove("Seen");
        } else if (history.contains("Waiting")) history.putLong("Backoff",now+60);
    }

    // Penalise an unstocked line, a second loading operation and an ETA longer
    // than the destination's runway. Only compare already authorised candidates.
    static Choice compare(CompoundTag demand,CompoundTag offer,int wanted,int staged,int free,int score) {
        var q=offer.getCompound("Quote");
        int batch=FreightTerms.size(demand,offer,wanted);
        int trips=(wanted+Math.max(1,batch)-1)/Math.max(1,batch);
        int missing=Math.max(0,batch-free-staged);
        int handling=(Math.max(0,batch-staged)+15)/16;
        int transit=Math.max(offer.getInt("LastSeconds"),q.getInt("Seconds"));
        int seconds=Math.min(86400,Math.max(0,transit))+handling*3+missing*5;
        int cost=batch*q.getInt("Unit");
        int remaining=demand.getCompound(KEY).getInt("Runway");
        boolean late=demand.getCompound(KEY).contains("Runway") && remaining<UNKNOWN && remaining<seconds*20;
        int total=score-Math.min(260,missing*12)-Math.min(180,handling*9)
                -Math.min(150,(trips-1)*25)-Math.min(300,seconds/(late?1:4))-Math.min(150,cost/4);
        return new Choice(total,seconds,trips,missing,cost,transit>0);
    }
    static String describe(Choice c) {
        return (c.quoted?"约 ":"航时未知，另计装货备料约 ")+c.seconds+" 秒，预计 "+c.trips+" 批，待产 "+c.shortage+" 件，首批计划成本 "+c.cost;
    }
}
