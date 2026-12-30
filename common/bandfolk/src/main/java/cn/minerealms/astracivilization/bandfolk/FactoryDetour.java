package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcErrand;
import cn.minerealms.astracivilization.storage.NpcPassage;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/** One decision after pickup and before a single input or ticket is issued.
 * A transfer changes the destination only. It cannot create a second bill
 * of materials, carry a claim to another controller, or displace a paid lot. */
final class FactoryDetour {
    private FactoryDetour() {}

    record Station(String key,BlockPos pos,long stored,long inflow) {}
    private record Bid(Station station,int travel,int delay,long deficit,int risk,double score) {
        String details() {
            return station.key+" "+station.pos.toShortString()+"，行程约 "+travel+" 刻，历史停等 "+delay+" 刻，储能缺口 "
                    +deficit+" EU，受阻风险成本 "+risk;
        }
    }

    static boolean movable(CompoundTag job,CompoundTag lot) {
        if (!job.getBoolean("Active") || !job.hasUUID("Id") || job.hasUUID("Ticket") || job.getBoolean("Cancel")
                || job.contains("Trial") || job.hasUUID("BaseRule") || job.hasUUID("Rule") || job.contains("Freight")
                || lot.contains("Ticket") || lot.contains("Redirected") || lot.contains("Reagent") || lot.contains("Inject")
                || lot.contains("TankRead") || lot.contains("CarryMB") || lot.contains("Carrier") || lot.contains("Sent")
                || lot.contains("Blend") || lot.contains("Roll") || lot.getBoolean("BalanceConflict")
                || lot.contains("Checked") || lot.getInt("Debited")!=0 || lot.getLong("DebitedMB")!=0
                || lot.getLong("EU")<=0 || lot.getInt("BaseTime")<=0 || lot.getString("Recipe").isEmpty()
                || !lot.contains("At") || lot.getString("Key").isEmpty()) return false;
        var rows=lot.getList("Rows",10);
        if (rows.isEmpty() || rows.size()>7) return false;
        for (var raw:rows) {
            var row=(CompoundTag)raw;
            if (row.contains("mB") || row.getBoolean("Done") || row.getInt("Qty")<=0
                    || row.getString("From").startsWith("@")) return false;
        }
        return true;
    }

    // Adapters have already checked the live recipe, input face, aggregate
    // space and ownership. Rank the remaining physical controllers once.
    static Station select(CompoundTag book,CompoundTag job,CompoundTag lot,HandEntity actor,
                          BlockPos destination,List<Station> options,String reason,int yield) {
        if (!movable(job,lot) || destination==null || options.isEmpty() || yield<=0) return null;
        var seen=new HashSet<BlockPos>();
        var bids=new ArrayList<Bid>();
        long now=actor.level().getGameTime();
        var world=actor.level().dimension().location().toString();
        var start=actor.blockPosition();
        var recipe=lot.getString("Recipe");
        long rate=lot.getLong("EU"),energy=lot.getLong("ExpectedEU");
        int duration=lot.getInt("BaseTime");
        if (energy<=0) return null;
        for (var station:options) {
            var at=station.pos;
            if (at.asLong()==lot.getLong("At") || station.stored<rate || !seen.add(at)) continue;
            int travel=(int)Math.ceil(4*(Math.sqrt(start.distSqr(at))+Math.sqrt(at.distSqr(destination))
                    +NpcPassage.detour(actor,start,at)+NpcPassage.detour(actor,at,destination)));
            int delay=FactoryDelays.risk(book,world,at.asLong(),recipe,now);
            int risk=(int)Math.ceil(Math.max(0,NpcErrand.cost(actor,at,NpcErrand.FETCH)))
                    +FactoryTrace.outageRisk(job,station.key,at,recipe,now,station.stored,station.inflow,rate,duration);
            long deficit=Math.max(0,energy-station.stored);
            // Only measured inflow may soften the penalty for a predicted
            // mid-cycle loss. Do not count it as additional stored energy.
            double power=Math.min(600,deficit/(double)rate)*(station.inflow>0?.35:1.0);
            bids.add(new Bid(station,travel,delay,deficit,risk,travel+delay+power+risk));
        }
        if (bids.isEmpty()) return null;
        bids.sort(Comparator.comparingDouble(Bid::score));
        var winner=bids.get(0);
        var record=new CompoundTag();
        record.putUUID("Order",job.getUUID("Id"));
        record.putLong("From",lot.getLong("At"));
        record.putLong("At",winner.station.pos.asLong());
        record.putString("Recipe",recipe);
        record.putLong("Time",now);
        record.putInt("Options",bids.size());
        record.putInt("Rows",lot.getList("Rows",10).size());
        String summary=lot.getString("Key")+" "+reason+"，原料随身，比较 "+bids.size()+" 处可用备机。改往 "+winner.details()
                +(bids.size()>1?"。另一方案 "+bids.get(1).details():"")
                +"。本批基础 "+duration+" 刻、"+energy+" EU，不再领料";
        record.putString("Decision",summary);
        job.put("Diversion",record);
        job.putString("Alternatives",summary);
        job.putString("Plan",winner.station.key+" "+recipe+" 原料随身改道");
        lot.putBoolean("Redirected",true);
        lot.putLong("At",winner.station.pos.asLong());
        lot.putString("Key",winner.station.key);
        FactoryOutlook.plan(lot,FactoryOutlook.estimate(lot.getList("Rows",10),lot.getInt("Required"),yield,
                rate,duration,winner.station.stored));
        FactoryTrace.resumed(job,lot,now);
        actor.getNavigation().stop();
        return winner.station;
    }

    static void armed(CompoundTag job,CompoundTag lot,UUID ticket) {
        var row=job.getCompound("Diversion");
        if (lot.getBoolean("Redirected") && row.hasUUID("Order") && job.hasUUID("Id")
                && row.getUUID("Order").equals(job.getUUID("Id")) && !row.hasUUID("Ticket")
                && row.getLong("At")==lot.getLong("At") && row.getString("Recipe").equals(lot.getString("Recipe")))
            row.putUUID("Ticket",ticket);
    }
}
