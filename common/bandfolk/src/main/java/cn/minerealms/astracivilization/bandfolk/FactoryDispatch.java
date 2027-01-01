package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** One planning pass. Only metered, running machines on an authorised
 * physical network can delay a start. All readings expire with this pass. */
final class FactoryDispatch {
    private final ServerLevel level;
    private final UUID owner;
    private final Predicate<BlockPos> allowed;
    private record Load(MetaMachine machine,long rate,int remaining) {}
    private final Map<BlockPos,Load> active=new LinkedHashMap<>();
    private final Map<BlockPos,Map<BlockPos,Long>> readings=new HashMap<>();

    FactoryDispatch(ServerLevel level,UUID owner,Predicate<BlockPos> allowed) {
        this.level=level;
        this.owner=owner;
        this.allowed=allowed;
    }

    void register(IRecipeLogicMachine device) {
        if (!(device instanceof MetaMachine m) || active.size()>=32 || !allowed.test(m.getPos())) return;
        var logic=device.getRecipeLogic();
        if (!logic.isWorking() || logic.getLastRecipe()==null) return;
        long rate=logic.getLastRecipe().getInputEUt().getTotalEU();
        if (rate>0) active.putIfAbsent(m.getPos(),new Load(m,rate,Math.max(1,logic.getDuration()-logic.getProgress())));
    }

    // A switch reading alone cannot explain a downstream recovery.
    // Check both original branches, even if a different recipe now wins.
    private Set<Long> review;
    void retest(net.minecraft.nbt.CompoundTag job,MetaMachine m) {
        var trace=job.getCompound("FactoryTrace");
        var root=trace.getCompound("Retest");
        if (!job.hasUUID("Id") || !trace.hasUUID("Order") || !trace.getUUID("Order").equals(job.getUUID("Id"))
                || !allowed.test(m.getPos())) return;
        long now=level.getGameTime(),age=now-root.getLong("When");
        if (trace.contains("Predictions")) {
            String world=level.dimension().location().toString();
            long here=m.getPos().asLong();
            if (review==null) review=FactoryExperiment.survey(trace,world,now);
            if (review.remove(here)) {
                var reading=new FactoryPower(level,m,owner,allowed);
                reading.apply(0);
                FactoryExperiment.check(trace,world,here,now,reading::outcome);
            }
            return;
        }
        if (!root.contains("Stop") || root.contains("Verified")) return;
        if (age<0 || age>600) {trace.remove("Retest");return;}
        long at=m.getPos().asLong();
        String end=at==root.getLong("A")?"First":at==root.getLong("B")?"Second":"";
        if (end.isEmpty()) return;
        if (!root.contains("Read") || root.getLong("Read")!=now) {
            root.remove("First");
            root.remove("Second");
            root.putLong("Read",now);
        }
        var reading=new FactoryPower(level,m,owner,allowed);
        reading.apply(0);
        if (!reading.retested(root.getString("Stop"))) return;
        root.putBoolean(end,reading.receiving());
        if (root.getBoolean("First") && root.getBoolean("Second")) root.putLong("Verified",now);
    }

    private Map<BlockPos,Long> sources(MetaMachine m) {
        return readings.computeIfAbsent(m.getPos(),at->new FactoryPower(level,m,owner,allowed).sources());
    }

    static boolean defer(FactoryPower.Supply ours,FactoryPower.Supply other,long running,long demand,
                         long stored,int ticks) {
        return ours!=null && other!=null && ours.source().equals(other.source()) && demand>0 && running>0 && ticks>0
                && depletion(List.of(new Load(null,running,ticks)),ours.ceiling(),demand,ticks)>stored;
    }

    private static long add(long a,long b) {return Long.MAX_VALUE-a<b?Long.MAX_VALUE:a+b;}

    String waitFor(IRecipeLogicMachine device,long rate,int ticks) {
        return waitFor(device,rate,ticks,0);
    }

    String waitFor(IRecipeLogicMachine device,long rate,int ticks,long reserve) {
        if (active.isEmpty() || rate<=0 || ticks<=0 || !(device instanceof MetaMachine machine)) return "";
        long stored;
        if (device instanceof SimpleTieredMachine m) stored=m.energyContainer.getEnergyStored();
        else if (device instanceof WorkableElectricMultiblockMachine multi && multi.isFormed()
                && multi.getEnergyContainer()!=null) stored=multi.getEnergyContainer().getEnergyStored();
        else return "";
        long usable=Math.max(0,stored-Math.max(0,reserve));
        if (usable/rate>=ticks) return "";
        var ours=sources(machine);
        if (ours.isEmpty()) return "";
        // Check the incoming line first, then connected groups. Include a
        // peer's entire draw only when every verified alternate supply for
        // that peer is included too. Duplicate hatches never add capacity.
        var pool=new LinkedHashMap<>(ours);
        var pending=new ArrayList<>(active.values());
        pending.removeIf(load->load.machine==machine);
        var running=new ArrayList<Load>();
        for (int pass=0;pass<8;pass++) {
            for (var it=pending.iterator();it.hasNext();) {
                var load=it.next();
                var other=sources(load.machine);
                if (other.isEmpty() || !pool.keySet().containsAll(other.keySet())) continue;
                other.forEach((at,n)->pool.merge(at,n,Math::max));
                running.add(load);
                it.remove();
            }
            if (!running.isEmpty()) {
                long ceiling=0;
                for (long output:pool.values()) ceiling=add(ceiling,output);
                long draw=0;
                for (var load:running) draw=add(draw,load.rate);
                long deficit=depletion(running,ceiling,rate,ticks);
                if (deficit>usable) return "共享供电端 "+pool.size()+" 处，"+running.size()+" 条在制线共 "+draw
                        +" EU/t，新增 "+rate+" EU/t，当前可核实上限 "+ceiling+" EU/t。预计需动用本机储能 "
                        +deficit+" EU，可用 "+usable+" EU"+(reserve>0?"，保留 "+reserve+" EU":"")
                        +"。待在制批次完成或补电后复查";
            }
            int before=pool.size();
            for (var load:pending) {
                var other=sources(load.machine);
                if (Collections.disjoint(pool.keySet(),other.keySet())) continue;
                other.forEach((at,n)->pool.merge(at,n,Math::max));
                if (pool.size()>8) return "";
            }
            if (pool.size()==before) break;
        }
        return "";
    }

    // Protect existing production first. Recompute free capacity whenever
    // one batch finishes. Neither past inflow nor a future refill is promised.
    private static long depletion(List<Load> running,long capacity,long rate,int ticks) {
        int elapsed=0;
        long need=0;
        while (elapsed<ticks) {
            int until=ticks;
            long committed=0;
            for (var load:running) if (load.remaining>elapsed) {
                committed=add(committed,load.rate);
                until=Math.min(until,load.remaining);
            }
            if (committed==0) break;
            long gap=rate-Math.max(0,capacity-committed);
            if (gap<=0) break;
            int overlap=until-elapsed;
            if (gap>Long.MAX_VALUE/overlap) return Long.MAX_VALUE;
            need=add(need,gap*overlap);
            elapsed=until;
        }
        return need;
    }
}
