package cn.minerealms.astracivilization.bandfolk;

import java.util.LinkedHashSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

/** A quotation is not a reservation. Compare full runs, including the unused
 * tail of the final batch, and measure only loaded, comparable intervals. */
final class FactoryOutlook {
    private FactoryOutlook() {}

    static class Window {
        private int tick, attempts;
        private long start;
        boolean admit(int current,long nanos) {
            if (attempts==0 || current!=tick) {
                tick=current;
                start=nanos;
                attempts=0;
            }
            if (attempts>=2 || nanos-start>=2_000_000L) return false;
            attempts++;
            return true;
        }
    }
    record Quote(long runs,long eu,long units,long fluidPerLot,long shortfall,double effort) {
        String text() {
            return "预计约 "+runs+" 批，原料 "+units+" 件"
                    +(fluidPerLot>0?"，首批需另注入 "+fluidPerLot+" mB":"")
                    +"，基础耗电 "+eu+" EU，按现有储能尚差 "+shortfall+" EU";
        }
    }

    static Quote estimate(ListTag rows,int quantity,double yield,long voltage,int ticks,long stored) {
        long runs=Math.max(1,Math.min(1_000_000L,(long)Math.ceil(quantity/Math.max(.0001,yield))));
        long items=0,liquid=0;
        var stops=new LinkedHashSet<String>();
        for (var raw:rows) {
            var r=(CompoundTag)raw;
            if (r.getBoolean("Carrier") || r.getBoolean("Loan")) continue;
            stops.add(r.getString("From"));
            if (!r.contains("mB")) items+=Math.max(0,r.getInt("Qty"));
            else liquid+=Math.max(0,r.getInt("mB"));
        }
        long eu=(long)Math.min(Long.MAX_VALUE,(double)voltage*Math.max(1,ticks)*runs);
        long gap=Math.max(0,eu-Math.max(0,stored));
        // One repeated trip to a different warehouse can be more costly than
        // processing another input locally. A live supply may still close a gap.
        double effort=(Math.max(0,stops.size()-1)*24.0 + Math.max(0,rows.size()-1)*4.0
                +Math.min(240,40.0*gap/Math.max(1,eu)))/Math.max(1,Math.min(yield,quantity));
        return new Quote(runs,eu,items*runs,liquid,gap,effort);
    }

    static void plan(CompoundTag lot,Quote q) {
        lot.putString("Forecast",q.text());
        lot.putLong("ExpectedUnits",q.units/q.runs);
        if (q.fluidPerLot>0) lot.putLong("ExpectedMB",q.fluidPerLot);
        lot.putLong("ExpectedEU",q.eu/q.runs);
    }

    static void debit(CompoundTag lot,int actual) {
        if (actual>0) lot.putInt("Debited",lot.getInt("Debited")+actual);
    }

    // Differentiate a stalled machine from active production that legitimately
    // drains its buffer. Never calculate "energy consumed" from a net meter drop.
    static void observe(CompoundTag lot,long energy,int progress,boolean enabled,boolean working,long now) {
        if (energy<0) return;
        long dt=now-lot.getLong("ReadAt");
        if (lot.contains("ReadAt") && dt>=0 && dt<10) return;
        if (!lot.contains("ReadAt") || dt<0 || dt>60) {
            lot.remove("Flow");
            lot.remove("Idle");
        } else {
            long change=energy-lot.getLong("ReadEU");
            boolean moving=working || progress>lot.getInt("ReadProgress");
            int idle=moving?0:Math.min(24000,lot.getInt("Idle")+(int)dt);
            lot.putInt("Idle",idle);
            String evidence="近 "+dt+" 刻储能变化 "+change+" EU，";
            if (!enabled) evidence+="工作开关关闭"+(energy<lot.getLong("EU")?"且供电不足":"");
            else if (moving) evidence+="工序推进，继续观察";
            else if (energy<lot.getLong("EU")) evidence+="未见推进，储能低于工序所需";
            else if (idle>=40) evidence+="已有启动电量，仍未见推进，复核输入、配方及输出空间";
            else evidence+="等待真实进度";
            lot.putString("Flow",evidence);
        }
        lot.putLong("ReadAt",now);
        lot.putLong("ReadEU",energy);
        lot.putInt("ReadProgress",progress);
    }

    static void close(CompoundTag job,CompoundTag lot,int actual) {
        String note=lot.getString("Forecast")+"；本批预计投 "+lot.getLong("ExpectedUnits")+" 件，实投 "
                +lot.getInt("Debited")+" 件"+(lot.contains("ExpectedMB")?"，实注入 "+lot.getLong("DebitedMB")+" mB":"")
                +(lot.contains("DemandMB")?"，罐内原有 "+lot.getInt("PriorMB")+" mB，配方需 "+lot.getInt("DemandMB")
                    +" mB，实余 "+(lot.getLong("PriorMB")+lot.getLong("DebitedMB")-lot.getLong("DemandMB"))+" mB":"")
                +"，目标实收 "+actual+(lot.contains("CollectedMB")?" mB":" 件")
                +"，本批基础耗电估计 "+lot.getLong("ExpectedEU")+" EU";
        if (lot.contains("Roll")) note+="，基础概率 "+lot.getInt("Roll")+"/"+lot.getInt("RollMax")
                +(actual==0?"，同票完工未命中，已计一批，复盘库存和批次余额后再决定补产":"，按实收结算");
        if (lot.contains("Blend")) note+="，已核对 "+lot.getList("Blend",10).size()+" 种预装介质余量";
        if (lot.contains("Hatches")) {
            long used=0,returned=0;
            for (var raw:lot.getList("Hatches",10)) {
                var row=(CompoundTag)raw;
                if (row.getBoolean("Out")) returned+=row.getInt("Change");
                else used+=row.getInt("Change");
            }
            note+="，逐仓实耗 "+used+" mB，回收 "+returned+" mB";
        }
        if (lot.contains("Flow")) note+="；"+lot.getString("Flow");
        job.putString("BatchEvidence",note);
    }
}
