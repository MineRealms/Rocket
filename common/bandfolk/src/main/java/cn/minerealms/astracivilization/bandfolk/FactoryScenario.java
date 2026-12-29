package cn.minerealms.astracivilization.bandfolk;

import java.util.HashMap;
import java.util.Map;
import java.util.StringJoiner;
import net.minecraft.nbt.CompoundTag;

/** Scratch work for one search. Indices refer to exact stacks in the same
 * authorised survey. No inventory, machine or reservation survives the search. */
final class FactoryScenario {
    private record Load(long cost,long stored) {}
    private final Map<Long,Load> power=new HashMap<>();
    private final long[] use;
    private final long repeats;
    private long runs,ticks,energy,fluid;
    private boolean outside;

    FactoryScenario(FactoryOutlook.Quote quote,long at,long stored,int duration,int[] stock,int[] free) {
        runs=repeats=quote.runs();
        energy=quote.eu();
        ticks=product(runs,duration);
        fluid=product(runs,quote.fluidPerLot());
        power.put(at,new Load(energy,Math.max(0,stored)));
        use=new long[stock.length];
        for (int i=0;i<use.length;i++) use[i]=product(repeats,stock[i]-free[i]);
    }

    private static long product(long a,long b) {
        return a<=0 || b<=0?0:a>Long.MAX_VALUE/b?Long.MAX_VALUE:a*b;
    }
    private static long add(long a,long b) {return a>Long.MAX_VALUE-b?Long.MAX_VALUE:a+b;}

    // Each child priced the outstanding ingredients for ONE parent cycle.
    // Project repeating that bill of materials, without assuming surplus reuse.
    void include(FactoryScenario child) {
        if (child==null) {outside=true;return;}
        outside|=child.outside;
        runs=add(runs,product(repeats,child.runs));
        ticks=add(ticks,product(repeats,child.ticks));
        energy=add(energy,product(repeats,child.energy));
        fluid=add(fluid,product(repeats,child.fluid));
        for (int i=0;i<use.length;i++) use[i]=add(use[i],product(repeats,child.use[i]));
        child.power.forEach((at,load)->power.merge(at,new Load(product(repeats,load.cost),load.stored),
                (a,b)->new Load(add(a.cost,b.cost),Math.min(a.stored,b.stored))));
    }

    // A 1,000 mB bucket can supply ten 100 mB cycles. Credit the
    // measured initial tank level and round only the outstanding draw.
    void singleReagent(long demand,long initial,int container,int size) {
        long required=product(repeats,demand);
        long draw=Math.max(0,required-Math.max(0,initial));
        if (container<0 || size<=0) {
            if (draw>0) outside=true;
            fluid=draw;
            return;
        }
        long units=draw==0?0:1+(draw-1)/size;
        use[container]=add(Math.max(0,use[container]-repeats),units);
        fluid=product(units,size);
    }

    long missing(int[] stock) {
        long n=0;
        for (int i=0;i<use.length;i++) n=add(n,Math.max(0,use[i]-stock[i]));
        return n;
    }

    long gap() {
        long n=0;
        for (var load:power.values()) n=add(n,Math.max(0,load.cost-load.stored));
        return n;
    }

    // Only a preference: future supply, actual GT yields and overclocking
    // can change the outcome. Replan after the first real cycle.
    double penalty(int[] stock,int left) {
        return (runs>left?600:0)+Math.min(480,missing(stock)*24.0)
                +Math.min(240,160.0*gap()/Math.max(1,energy));
    }

    String describe(int[] stock,int left) {
        return "按原方案重复约 "+runs+" 批"+(runs>left?"（余 "+left+" 批，可能超限）":"")
                +"，基础 "+ticks+" 刻 / "+energy+" EU，需补电 "+gap()+" EU"
                +(fluid>0?"，注液 "+fluid+" mB":"")
                +(missing(stock)>0?"，原仓位预计缺 "+missing(stock)+" 件":"")
                +(outside?"，另计外部供货":"");
    }

    static String compare(int count,String first,String second) {
        StringJoiner text=new StringJoiner("。");
        text.add("比较 "+count+" 个方案，采用 "+first);
        if (!second.isEmpty()) text.add("备选 "+second);
        return text.toString();
    }

    // Evidence is keyed to the physical controller and condition. A different
    // route succeeding or a missing reading cannot clear an outstanding fault.
    static void inspect(CompoundTag job,long at,String test,String fault,long now) {
        var list=job.getList("PlantChecks",10);
        CompoundTag row=null;
        for (var raw:list) {
            var old=(CompoundTag)raw;
            if (old.getLong("At")==at && old.getString("Test").equals(test)) {row=old;break;}
        }
        if (fault.isEmpty()) {
            if (row!=null && !row.contains("Clear") && now>=row.getLong("Since")) row.putLong("Clear",now);
            return;
        }
        if (row==null) {
            row=new CompoundTag();
            row.putLong("At",at);
            row.putString("Test",test);
            while (list.size()>=12) list.remove(0);
            list.add(row);
            job.put("PlantChecks",list);
        }
        if (!row.contains("Since") || row.contains("Clear") || now<row.getLong("Since")) {
            row.putLong("Since",now);
            row.putString("First",fault.substring(0,Math.min(140,fault.length())));
            row.remove("Clear");
        }
    }

    static String report(CompoundTag job) {
        var list=job.getList("PlantChecks",10);
        StringJoiner text=new StringJoiner("；");
        for (int i=list.size()-1;i>=Math.max(0,list.size()-4);i--) {
            var row=list.getCompound(i);
            text.add(net.minecraft.core.BlockPos.of(row.getLong("At")).toShortString()+" "+row.getString("Test")+" "
                    +row.getString("First")+(row.contains("Clear")?" → "+(row.getLong("Clear")-row.getLong("Since"))
                    +" 刻后复查通过":" → 待复查"));
        }
        return text.toString();
    }
}
