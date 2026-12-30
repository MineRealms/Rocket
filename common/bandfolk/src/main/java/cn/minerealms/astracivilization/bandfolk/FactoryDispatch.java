package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** One planning pass. A load is counted only when the other registered
 * machine is actually running from the same sole observed source. */
final class FactoryDispatch {
    private final ServerLevel level;
    private final UUID owner;
    private final Predicate<BlockPos> allowed;
    private final List<SimpleTieredMachine> active=new ArrayList<>();
    private final Map<BlockPos,Optional<FactoryPower.Supply>> readings=new HashMap<>();

    FactoryDispatch(ServerLevel level,UUID owner,Predicate<BlockPos> allowed) {
        this.level=level;
        this.owner=owner;
        this.allowed=allowed;
    }

    void register(SimpleTieredMachine m) {
        if (active.size()<8 && m.getRecipeLogic().isWorking() && !active.contains(m)
                && allowed.test(m.getPos())) active.add(m);
    }

    // A switch reading alone cannot explain a downstream recovery.
    // Check both original branches, even if a different recipe now wins.
    void retest(net.minecraft.nbt.CompoundTag job,SimpleTieredMachine m) {
        var trace=job.getCompound("FactoryTrace");
        var root=trace.getCompound("Retest");
        if (!job.hasUUID("Id") || !trace.hasUUID("Order") || !trace.getUUID("Order").equals(job.getUUID("Id"))
                || !root.contains("Stop") || root.contains("Verified")) return;
        long now=level.getGameTime(),age=now-root.getLong("When");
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

    private FactoryPower.Supply supply(SimpleTieredMachine m) {
        return readings.computeIfAbsent(m.getPos(),at->Optional.ofNullable(
                new FactoryPower(level,m,owner,allowed).supply())).orElse(null);
    }

    static boolean defer(FactoryPower.Supply ours,FactoryPower.Supply other,long running,long demand,
                         long stored,int ticks) {
        return ours!=null && other!=null && ours.source().equals(other.source()) && demand>0 && running>0
                && ticks>0 && stored/demand<ticks && demand>ours.ceiling()-running;
    }

    String waitFor(SimpleTieredMachine machine,long rate,int ticks) {
        long stored=machine.energyContainer.getEnergyStored();
        if (active.isEmpty() || rate<=0 || ticks<=0 || stored/rate>=ticks) return "";
        var ours=supply(machine);
        if (ours==null) return "";
        long running=0;
        for (var other:active) {
            if (other==machine || !other.getRecipeLogic().isWorking()) continue;
            var recipe=other.getRecipeLogic().getLastRecipe();
            if (recipe==null) continue;
            long load=recipe.getInputEUt().getTotalEU();
            var peer=supply(other);
            if (load<=0 || peer==null || !ours.source().equals(peer.source())) continue;
            running=running>Long.MAX_VALUE-load?Long.MAX_VALUE:running+load;
            if (defer(ours,peer,running,rate,stored,ticks))
                return "共享供电端 "+ours.source().toShortString()+" 已有 "+running+" EU/t，新增 "+rate
                        +" EU/t 超过线路上限 "+ours.ceiling()+" EU/t，本机储能仅够基础 "+stored/rate
                        +" 刻。先让在制批次完成，待负载下降或储能补足再投料";
        }
        return "";
    }
}
