package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

/** An ordinary commissioned order may carry its intact bill to another
 * registered simple machine. Commissioning trials stay at their named site. */
final class FactoryRedirect {
    private FactoryRedirect() {}

    static boolean tryMove(CrewOrder w,CompoundTag lot,IndustryPort old,String reason) {
        if (lot.contains("Taught") || !FactoryDetour.movable(w.job,lot) || !(old.machine instanceof SimpleTieredMachine)
                || old.at.asLong()!=lot.getLong("At") || lot.contains("Practiced") || lot.contains("PeerTrial")
                || lot.getBoolean("Relieved") || lot.getInt("YieldEach")<=0 || !w.bag.getItem(0).isEmpty()) return false;
        var fixture=NeoCivilCompat.item(lot.getCompound("QuotedFixture"));
        boolean changed=!old.matches(lot);
        if (changed && (fixture.isEmpty() || !old.fingerprint(fixture).equals(lot.getString("Ports")))) return false;
        if (!changed) fixture=old.circuit;
        var rows=lot.getList("Rows",10);
        var held=new ArrayList<ItemStack>();
        for (int i=0;i<rows.size();i++) {
            var row=rows.getCompound(i);
            var item=w.bag.getItem(i+1);
            if (!row.getBoolean("Loaded") || !CrewOrder.same(item,NeoCivilCompat.item(row)) || item.getCount()!=row.getInt("Qty")) return false;
            var from=row.getString("From");
            if (!ProductionChain.permitted(w,from)) return false;
            var at=w.site(from);
            if (at==null || !w.level.hasChunkAt(at) || !CrewSpace.mayUse(w.level,at,w.band.commander)
                    || !DockPermit.valid(w.level,at,w.band) || HandStorage.forOrder(w.level,w.band,at)==null
                    || !HandStorage.unlocks(w.level,at,w.hand)) return false;
            held.add(item);
        }
        for (int i=rows.size()+1;i<=7;i++) if (!w.bag.getItem(i).isEmpty()) return false;
        var goal=NeoCivilCompat.item(lot.getCompound("Goal"));
        if (goal.isEmpty()) return false;
        var rule=FactoryAdvice.rules(w.level,old.machine.getRecipeType(),goal).stream()
                .filter(r->r.id().equals(lot.getString("Recipe")) && r.rate()==lot.getLong("EU")
                        && r.ticks()==lot.getInt("BaseTime") && r.yield()==lot.getInt("YieldEach"))
                .findFirst().orElse(null);
        if (rule==null || changed && rule.fixed().isEmpty()) return false;
        int cursor=0;
        for (var input:rule.inputs()) {
            int need=input.count();
            while (need>0 && cursor<held.size()) {
                var item=held.get(cursor++);
                if (!input.accepts().test(item)) return false;
                need-=item.getCount();
            }
            if (need!=0) return false;
        }
        if (cursor!=held.size()) return false;
        var choices=new LinkedHashMap<String,IndustryPort>();
        var bids=new ArrayList<FactoryDetour.Station>();
        for (String key:FactoryFleet.machines(w.book)) {
            if (key.equals(old.key) || !ProductionChain.permitted(w,key)) continue;
            var pos=net.minecraft.core.BlockPos.of(w.book.getCompound(key).getLong("At"));
            if (pos.equals(old.at) || !pos.closerToCenterThan(w.hand.position(),48)) continue;
            var p=IndustryPort.open(w,key);
            if (p==null
                    || !(p.machine instanceof SimpleTieredMachine mill) || mill.getRecipeType()!=old.machine.getRecipeType()
                    || p.voltage!=old.voltage || p.voltage<rule.voltage() || p.capacity!=old.capacity
                    || !p.blocked().isEmpty() || p.energy<FactoryOffice.minimum(w,p,rule.rate())
                    || p.outputs.isEmpty() || p.itemOutputs()<1 || mill.isAutoOutputItems()
                    || !CycleReceipt.read(p).isEmpty() || FactoryFleet.claimed(w,p)
                    || !(p.circuit.isEmpty() && fixture.isEmpty() || CrewOrder.same(p.circuit,fixture))
                    || rule.fixed().stream().anyMatch(in->p.circuit.isEmpty() || !in.accepts().test(p.circuit))
                    || !fits(p.inputs.get(p.at),held)) continue;
            choices.put(key,p);
            bids.add(new FactoryDetour.Station(key,p.at,p.energy,mill.energyContainer.getInputPerSec()));
        }
        var destination=w.site(lot.getInt("Depth")>1?"仓库":"交付箱");
        var winner=FactoryDetour.select(w.band.workOrder,w.job,lot,w.hand,destination,bids,reason,rule.yield());
        if (winner==null) return false;
        var p=choices.get(winner.key());
        lot.putString("Ports",p.fingerprint());
        lot.putLongArray("Locks",new long[]{p.at.asLong()});
        // Do not attribute the old station's setup or training to the new one.
        lot.remove("Layout");
        lot.remove("SignedObservation");
        SignedProcess.begin(w,lot);
        ProcessPlanner.inspect(w,p.key,lot.getLong("ReserveEU"));
        w.stage("联产备料");
        return true;
    }

    // Match the first-fit order of the actual handler. Reserve simulated
    // capacity locally so two distinct rows cannot both claim one empty slot.
    private static boolean fits(IItemHandler input,List<ItemStack> held) {
        if (input==null || input.getSlots()<1 || input.getSlots()>256) return false;
        var reserved=new ItemStack[input.getSlots()];
        for (var item:held) {
            int left=item.getCount();
            for (int i=0;i<reserved.length && left>0;i++) {
                var other=reserved[i];
                if (other!=null && !CrewOrder.same(item,other)) continue;
                if (!input.getStackInSlot(i).isEmpty()) continue;
                int used=other==null?0:other.getCount();
                int n=Math.min(used+left,Math.min(input.getSlotLimit(i),item.getMaxStackSize()));
                if (n<=used) continue;
                int accepted=n-input.insertItem(i,item.copyWithCount(n),true).getCount();
                if (accepted<=used || accepted>n) continue;
                left-=accepted-used;
                reserved[i]=item.copyWithCount(accepted);
            }
            if (left!=0) return false;
        }
        return true;
    }
}
