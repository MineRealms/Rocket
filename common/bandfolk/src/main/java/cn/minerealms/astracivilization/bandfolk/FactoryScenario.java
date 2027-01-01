package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcPassage;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.ListTag;
import java.util.Map;
import java.util.StringJoiner;
import net.minecraft.nbt.CompoundTag;

/** Scratch work for one search. Indices refer to exact stacks in the same
 * authorised survey. No inventory, machine or reservation survives the search. */
final class FactoryScenario {
    private record Load(long cost,long stored) {}
    private final Map<Long,Load> power=new HashMap<>();
    private final long[] use,firstUse;
    private long[] loans;

    // A registered tool is present for the first cycle and returned before
    // another stage may borrow it. Only a loan actually deducted at this
    // station can reduce a forecast. Never discount a consumable twice.
    void loan(int slot,int count) {
        if (slot<0 || slot>=use.length || count<=0) return;
        if (loans==null) loans=new long[use.length];
        if (count>firstUse[slot]-loans[slot]) return;
        loans[slot]+=count;
        use[slot]-=product(repeats-1,count);
    }

    private long reusable(int slot) {return loans==null?0:loans[slot];}

    private long firstRuns=1;
    private final Map<Tank,Draw> tanks=new LinkedHashMap<>();
    private record Tank(long at,int slot,boolean output) {}
    private record Draw(long available,long first,long total) {}
    private final long repeats;
    private long runs,ticks,energy,fluid;
    private boolean outside;
    private int branches;
    private long longest,childCosts;
    private final long ownTicks;

    // A parent may merge several independent chains. Start a ready,
    // slower prerequisite before a short one even when the latter is more
    // expensive. This is a lower bound, not a claim that rigs run in parallel.
    long criticalPath() {
        long local=Math.max(0,add(delay,product(2,add(travel,detours)))-childCosts);
        return add(ownTicks,add(longest,local));
    }

    static int earlier(FactoryScenario a, FactoryScenario b) {
        if (a==null || b==null || a.outside || b.outside) return 0;
        boolean readyA=a.fluidGap(true)==0 && a.gap()==0;
        boolean readyB=b.fluidGap(true)==0 && b.gap()==0;
        if (readyA!=readyB) return readyA?-1:1;
        long x=a.criticalPath(),y=b.criticalPath();
        if (Math.abs(x-y)<20) return 0;
        return Long.compare(y,x);
    }

    private final Map<String,Long> operations=new LinkedHashMap<>();
    private long travel,delay,detours;
    private double exposure,recovery;
    private long rollback;
    private boolean unknownLeg;

    FactoryScenario(FactoryOutlook.Quote quote,long at,long stored,int duration,int[] stock,int[] free) {
        runs=repeats=quote.runs();
        energy=quote.eu();
        ownTicks=product(repeats,Math.max(1,duration));
        ticks=product(runs,duration);
        fluid=product(runs,quote.fluidPerLot());
        power.put(at,new Load(energy,Math.max(0,stored)));
        use=new long[stock.length];
        firstUse=new long[stock.length];
        for (int i=0;i<use.length;i++) {
            firstUse[i]=Math.max(0,stock[i]-free[i]);
            use[i]=product(repeats,firstUse[i]);
        }
    }

    private static long product(long a,long b) {
        return a<=0 || b<=0?0:a>Long.MAX_VALUE/b?Long.MAX_VALUE:a*b;
    }
    private static long add(long a,long b) {return a>Long.MAX_VALUE-b?Long.MAX_VALUE:a+b;}

    // Each child priced the outstanding ingredients for ONE parent cycle.
    // Project repeating that bill of materials, without assuming surplus reuse.
    void include(FactoryScenario child) {
        if (child==null) {outside=true;return;}
        branches++;
        longest=Math.max(longest,product(repeats,child.criticalPath()));
        childCosts=add(childCosts,product(repeats,add(child.delay,product(2,add(child.travel,child.detours)))));
        outside|=child.outside;
        firstRuns=add(firstRuns,child.runs);
        for (int i=0;i<use.length;i++) {
            long loan=child.reusable(i),extra=Math.max(0,loan-reusable(i));
            long spent=child.use[i]-loan;
            firstUse[i]=add(firstUse[i],add(spent,extra));
            use[i]=add(use[i],add(product(repeats,spent),extra));
            if (extra>0) {
                if (loans==null) loans=new long[use.length];
                loans[i]=loan;
            }
        }
        child.tanks.forEach((key,d)->draw(key,new Draw(d.available,d.total,product(repeats,d.total))));
        rollback=Math.max(rollback,child.rollback);
        unknownLeg|=child.unknownLeg;
        travel=add(travel,product(repeats,child.travel));
        detours=add(detours,product(repeats,child.detours));
        delay=add(delay,product(repeats,child.delay));
        child.operations.forEach((name,n)->{
            if (operations.size()<10 || operations.containsKey(name)) operations.merge(name,product(repeats,n),FactoryScenario::add);
        });
        runs=add(runs,product(repeats,child.runs));
        ticks=add(ticks,product(repeats,child.ticks));
        energy=add(energy,product(repeats,child.energy));
        fluid=add(fluid,product(repeats,child.fluid));
        child.power.forEach((at,load)->power.merge(at,new Load(product(repeats,load.cost),load.stored),
                (a,b)->new Load(add(a.cost,b.cost),Math.min(a.stored,b.stored))));
    }

    // One terminal lot can require several batches at each upstream step.
    // Never spend the last allowance on an intermediate the order cannot
    // convert. Repeated *terminal* lots remain estimates, not reservations.
    String blocked(int[] stock,int left) {
        // Unpriced external work cannot cancel a proven shortfall in the
        // steps already priced. Do not charge a batch for an unknown step.
        if (firstRuns<=1) return "";
        if (firstRuns>left) return "首批交货连同上游预计需 "+firstRuns+" 批，余 "+left+" 批，先补中间件，暂不领料";
        for (int i=0;i<firstUse.length;i++) if (firstUse[i]>stock[i])
            return "首批上游会透支同一批可领库存 "+(firstUse[i]-stock[i])+" 件，保留原料";
        long gap=fluidGap(true);
        return gap>0?"首批共用仓口余量不足 "+gap+" mB，先核对供液和回收空间":"";
    }

    // Bind a preloaded reagent or free discharge space to a physical tank.
    // Shared hatches contribute one balance even across several controllers.
    void tank(long at,int slot,boolean output,long available,long amount) {
        if (amount>0) draw(new Tank(at,slot,output),new Draw(Math.max(0,available),amount,product(repeats,amount)));
    }

    private void draw(Tank key,Draw draw) {
        tanks.merge(key,draw,(a,b)->new Draw(Math.min(a.available,b.available),add(a.first,b.first),add(a.total,b.total)));
    }
    private long fluidGap(boolean first) {
        long n=0;
        for (var draw:tanks.values()) n=add(n,Math.max(0,(first?draw.first:draw.total)-draw.available));
        return n;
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

    // Estimate the actual pickup sequence, then the machine and destination.
    // Subsequent lots start at the preceding drop. This is a distance estimate,
    // never a path clearance or a permission to visit an unregistered site.
    double transport(String name,BlockPos start,ListTag rows,Function<String,BlockPos> lookup,
                     boolean upstream,BlockPos machine,BlockPos drop,int wait) {
        return transport(name,start,rows,lookup,upstream,machine,drop,wait,null);
    }

    double transport(String name,BlockPos start,ListTag rows,Function<String,BlockPos> lookup,
                     boolean upstream,BlockPos machine,BlockPos drop,int wait,net.minecraft.world.entity.Mob actor) {
        operations.put(name.substring(0,Math.min(50,name.length())),repeats);
        var previous=start;
        BlockPos first=null;
        double route=0,extra=0;
        for (int i=0;i<rows.size()+(upstream?1:0);i++) {
            String key=i<rows.size()?rows.getCompound(i).getString("From"):"仓库";
            var at=lookup.apply(key);
            if (at==null) {unknownLeg=true;continue;}
            if (first==null) first=at;
            else {
                route+=Math.sqrt(previous.distSqr(at));
                extra+=NpcPassage.detour(actor,previous,at);
            }
            previous=at;
        }
        if (first==null) first=machine;
        else {
            route+=Math.sqrt(previous.distSqr(machine));
            extra+=NpcPassage.detour(actor,previous,machine);
        }
        // At the machine, a refused intact bill must return by the
        // pickup route. Do not include delivery of a nonexistent product.
        rollback=Math.max(rollback,Math.round(2*(route+extra)));
        if (drop!=null) {
            route+=Math.sqrt(machine.distSqr(drop));
            extra+=NpcPassage.detour(actor,machine,drop);
        } else unknownLeg=true;
        detours=Math.round(NpcPassage.detour(actor,start,first)+extra*repeats
                +(drop==null?0:NpcPassage.detour(actor,drop,first)*(repeats-1)));
        double initial=Math.sqrt(start.distSqr(first));
        double repeat=drop==null?0:Math.sqrt(drop.distSqr(first));
        travel=Math.round(initial+route*repeats+repeat*(repeats-1));
        delay=product(repeats,wait);
        return (travel*2.0+detours*2.0+delay)/repeats;
    }

    // Claim only this private search branch. A sibling must choose a
    // different feed if the first one already budgeted these exact slots.
    void accountFor(int[] remaining) {
        for (int i=0;i<use.length;i++) remaining[i]=(int)Math.max(0,remaining[i]-(use[i]-reusable(i)));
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

    double exposure(FactorySourcing supplies) {
        exposure=supplies.risk(use);
        // Travel to return a load matters only under observed trouble.
        // The multiplier is a bounded cost weight, not a failure probability.
        recovery=Math.min(240,rollback)*Math.min(1,(exposure+(delay+detours*2.0)/Math.max(1,runs))/120);
        return exposure+recovery;
    }

    String materials(FactorySourcing supplies) {
        String parts=supplies.materials(use);
        return (parts.isEmpty()?"":"，取料 "+parts)+(exposure>0?"，危险物品及受阻风险成本 "+Math.round(exposure):"")
                +(rollback>0?"，若拒收，最远一批原路退料约 "+rollback+" 刻":"");
    }

    java.util.List<int[]> alternatives(FactorySourcing supplies,int[] available) {
        return outside?java.util.List.of():supplies.alternatives(use,available);
    }

    boolean repeats(FactoryScenario other) {
        return other!=null && power.equals(other.power) && operations.equals(other.operations)
                && java.util.Arrays.equals(use,other.use) && java.util.Arrays.equals(loans,other.loans);
    }

    // Both proposals already passed the live recipe, machine, port and
    // power gates. Prefer a complete projected bill within the remaining
    // cycle allowance. An unmodelled external offer keeps its usual price.
    static boolean prefer(FactoryScenario a,double cost,FactoryScenario b,double previous,int[] available,int left) {
        if (a!=null && b!=null && !a.outside && !b.outside) {
            boolean complete=a.runs<=left && a.missing(available)==0 && a.fluidGap(false)==0;
            boolean prior=b.runs<=left && b.missing(available)==0 && b.fluidGap(false)==0;
            if (complete!=prior) return complete;
        }
        return cost<previous;
    }

    // Only a preference: future supply, actual GT yields and overclocking
    // can change the outcome. Replan after the first real cycle.
    double penalty(int[] stock,int left) {
        return (runs>left?600:0)+(fluidGap(false)>0?320:0)+Math.min(480,missing(stock)*24.0)
                +Math.min(240,160.0*gap()/Math.max(1,energy));
    }

    String describe(int[] stock,int left) {
        return "按原方案重复约 "+runs+" 批"+(runs>left?"（余 "+left+" 批，可能超限）":"")
                +"，基础 "+ticks+" 刻 / "+energy+" EU，需补电 "+gap()+" EU"
                +(branches>1?"，合流前 "+branches+" 路，最长前置约 "+longest+" 刻":"")
                +(firstRuns>1?"，首批交货含上游 "+firstRuns+" 批":"")
                +(fluidGap(false)>0?"，预装介质或回收空间预计差 "+fluidGap(false)+" mB":"")
                +(fluid>0?"，注液 "+fluid+" mB":"")
                +(missing(stock)>0?"，原仓位预计缺 "+missing(stock)+" 件":"")
                +(outside?"，另计外部供货":"")
                +(operations.isEmpty()?"":"，搬运直线约 "+travel+" 格"+(unknownLeg?"（部分路段未计）":"")
                    +(detours>0?"，按本人路况另计约 "+(2*detours)+" 刻":"")
                    +"，同线历史停等估计 "+delay+" 刻。分工序 "+breakdown());
    }

    private String breakdown() {
        var text=new StringJoiner("、");
        for (var e:operations.entrySet()) text.add(e.getKey()+" "+e.getValue()+" 批");
        return text.toString();
    }

    static String difference(FactoryScenario selected,FactoryScenario other,int[] stock) {
        if (selected==null || other==null) return "";
        var changes=new StringJoiner("，");
        detail(changes,"风险成本",Math.round(selected.exposure+selected.recovery),Math.round(other.exposure+other.recovery),"");
        detail(changes,"拒收退料",selected.rollback,other.rollback," 刻");
        detail(changes,"加工",selected.ticks,other.ticks,"刻");
        detail(changes,"耗电",selected.energy,other.energy," EU");
        detail(changes,"搬运",selected.travel,other.travel," 格");
        detail(changes,"绕行",selected.detours*2,other.detours*2," 刻");
        detail(changes,"停等风险",selected.delay,other.delay," 刻");
        detail(changes,"补电",selected.gap(),other.gap()," EU");
        detail(changes,"缺货",selected.missing(stock),other.missing(stock)," 件");
        detail(changes,"仓口缺额",selected.fluidGap(false),other.fluidGap(false)," mB");
        if (changes.length()==0) return "。两者测算相同，再按工位经验、其他成本和登记顺序选择";
        return "。与备选相比，"+changes;
    }

    private static void detail(StringJoiner changes,String key,long value,long other,String unit) {
        if (other!=value) changes.add(key+(value>other?"多":"少")+Math.abs(value-other)+unit);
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
