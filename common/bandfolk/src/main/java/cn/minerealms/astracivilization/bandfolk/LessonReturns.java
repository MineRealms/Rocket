package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcRehearsal;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import java.util.*;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;

/** A loan belongs to one sealed, demonstrated GT cycle. A row never creates a
 * tool. It binds a real withdrawal to its original cargo slot and warehouse. */
final class LessonReturns {
    private LessonReturns() {}

    private static String id(ItemStack item) {
        return WitnessGT.plain(item)?BuiltInRegistries.ITEM.getKey(item.getItem()).toString():"";
    }

    static CompoundTag example(CrewOrder w,IndustryPort port,String recipe,ItemStack target) {
        if (w.job.contains("Trial") || w.job.contains("Tank") || !w.job.getBoolean("Active")
                || !w.job.hasUUID("Issuer") || !w.band.canManage(w.job.getUUID("Issuer"))
                || !CrewOrder.matches(w.job,"A",w.hand.getUUID())
                || !(port.machine instanceof SimpleTieredMachine mill) || mill!=WitnessGT.machine(w.level,w.band,port.key)
                || !w.hand.getPersistentData().contains(ObservedLine.KEY)
                || !w.book.getCompound("仓库").equals(w.band.workOrder.getCompound("仓库"))) return null;
        var lesson=ObservedLine.find(w.level,w.hand,w.band,port.key,recipe,true);
        if (lesson==null || !LessonRecipe.returnsStock(lesson.example())
                || !id(target).equals(lesson.example().getString("Made"))) return null;
        var record=lesson.example().copy();
        record.putUUID("Teacher",lesson.teacher());
        record.put("Shelf",w.book.getCompound("仓库").copy());
        return record;
    }

    // Only the designated warehouse lends tools. Keep them out of upstream
    // purchases, peer contributions and the recipe's consumable allocation.
    static Map<Integer,Integer> borrow(CompoundTag step,List<ProcessPlanner.Stock> survey,int[] free,ListTag rows) {
        var loans=new LinkedHashMap<Integer,Integer>();
        for (var tool:NpcRehearsal.items(step,"Retained").entrySet()) {
            int i=0;
            while (i<free.length && (free[i]<tool.getValue() || !"仓库".equals(survey.get(i).key())
                    || !tool.getKey().equals(id(survey.get(i).kind())))) i++;
            if (i==free.length) return null;
            int count=tool.getValue();
            free[i]-=count;
            loans.put(i,count);
            var row=ProcessPlanner.row(survey.get(i),count);
            row.putBoolean("Loan",true);
            rows.add(row);
        }
        return loans;
    }

    static boolean matches(CompoundTag step,ListTag rows) {
        var tools=new TreeMap<String,Integer>();
        var parts=new TreeMap<String,Integer>();
        for (var raw:rows) {
            var row=(CompoundTag)raw;
            var item=WitnessGT.unpack(row);
            boolean loan=row.getBoolean("Loan");
            int n=row.getInt("Qty");
            if (n<1 || n>item.getMaxStackSize() || id(item).isEmpty() || row.contains("mB") || row.getBoolean("Carrier")
                    || loan && (!"仓库".equals(row.getString("From")) || tools.containsKey(id(item)))) return false;
            (loan?tools:parts).merge(id(item),n,Integer::sum);
        }
        return parts.equals(ObservedLine.debit(step)) && tools.equals(NpcRehearsal.items(step,"Retained"));
    }

    static boolean ready(CrewOrder w,IndustryPort port,CompoundTag lot) {
        if (!lot.contains("Taught")) return true;
        if (!(port.machine instanceof SimpleTieredMachine mill)) return false;
        var rule=WitnessGT.recipe(w.level,mill,lot.getString("Recipe"));
        if (rule==null || rule.duration!=lot.getInt("BaseTime") || rule.getInputEUt().getTotalEU()!=lot.getLong("EU")) return false;
        var step=lot.getCompound("Taught");
        var live=example(w,port,lot.getString("Recipe"),WitnessGT.unpack(lot.getCompound("Goal")));
        return step.equals(live) && matches(step,lot.getList("Rows",10));
    }

    static boolean products(CompoundTag proof,ListTag outputs) {
        var expected=new TreeMap<>(NpcRehearsal.items(proof,"Byproducts"));
        expected.put(proof.getString("Made"),proof.getInt("Amount"));
        var actual=new TreeMap<String,Integer>();
        for (var raw:outputs) {
            var item=WitnessGT.unpack((CompoundTag)raw);
            actual.merge(id(item),item.getCount(),Integer::sum);
        }
        return actual.equals(expected);
    }

    static int retained(CompoundTag lot) {
        var tools=lot.getCompound("Taught").getCompound("Retained");
        int n=0;
        for (var key:tools.getAllKeys()) n+=tools.getInt(key);
        return n;
    }

    static boolean remaining(CompoundTag lot,ListTag input) {
        if (lot.getBoolean("RecoveredTools")) return input.isEmpty();
        var expected=NpcRehearsal.items(lot.getCompound("Taught"),"Retained");
        if (expected.isEmpty()) return input.isEmpty();
        var actual=new TreeMap<String,Integer>();
        for (var raw:input) {
            var item=WitnessGT.unpack((CompoundTag)raw);
            actual.merge(id(item),item.getCount(),Integer::sum);
        }
        return actual.equals(expected);
    }

    // GT deliberately disallows extraction through the inlet. The worker
    // must stand at the authorized machine, as the demonstrator did, and
    // handle only its own surviving tool through the machine inventory.
    static boolean recover(CrewOrder w,IndustryPort p,CompoundTag lot) {
        if (retained(lot)==0 || lot.getBoolean("RecoveredTools")) return true;
        var receipt=CycleReceipt.read(p);
        var proof=lot.getCompound("Taught");
        if (!receipt.getBoolean("Done") || !CycleReceipt.owns(lot,receipt) || !receipt.getBoolean("Sealed")
                || !FactoryReconcile.paid(lot,receipt) || !(p.machine instanceof SimpleTieredMachine mill)
                || !proof.getCompound("Shelf").equals(w.book.getCompound("仓库"))
                || !WitnessGT.authorized(w.level,w.band,"仓库") || !proof.hasUUID("Teacher")
                || !w.band.canManage(proof.getUUID("Teacher"))) {
            w.pause("借用凭据或原仓授权已变化，请核对模具和本批原票");
            return false;
        }
        if (!w.reach("物品输入",p.at)) return false;
        for (var face:Direction.values()) if (mill.getCoverContainer().hasCover(face)) {
            w.pause("机台覆盖板有变，请核对模具取回权限");
            return false;
        }
        var slots=mill.importItems;
        var rows=lot.getList("Rows",10);
        var sourceSlots=new TreeMap<Integer,Integer>();
        for (int i=0;i<rows.size();i++) {
            var row=rows.getCompound(i);
            if (!row.getBoolean("Loan")) continue;
            var sample=WitnessGT.unpack(row);
            int n=row.getInt("Qty");
            int slot=0;
            while (slot<slots.getSlots() && !CrewOrder.same(slots.getStackInSlot(slot),sample)) slot++;
            if (slot==slots.getSlots() || !w.bag.getItem(i+1).isEmpty() || slots.getStackInSlot(slot).getCount()!=n
                    || slots.extractItemInternal(slot,n,true).getCount()!=n || sourceSlots.containsValue(slot)) {
                w.pause("模具、数量或原货位不符，保留本批待核对");
                return false;
            }
            sourceSlots.put(i,slot);
        }
        for (var entry:sourceSlots.entrySet()) {
            var row=rows.getCompound(entry.getKey());
            var tool=slots.extractItemInternal(entry.getValue(),row.getInt("Qty"),false);
            w.bag.setItem(entry.getKey()+1,tool);
            if (!CrewOrder.same(tool,WitnessGT.unpack(row)) || tool.getCount()!=row.getInt("Qty")) {
                lot.putBoolean("BalanceConflict",true);
                w.pause("取回模具与本批原票不符，保留实物待核对");
                return false;
            }
        }
        lot.putBoolean("RecoveredTools",true);
        return true;
    }
}
