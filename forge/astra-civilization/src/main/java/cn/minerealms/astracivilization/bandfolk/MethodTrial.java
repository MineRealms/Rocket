package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

import com.gregtechceu.gtceu.api.machine.*;
import net.minecraft.world.item.ItemStack;

/** Teaching is a preference among legal options, never an additional capability. */
final class MethodTrial {
    static String setup(SimpleTieredMachine mill,int face) {
        var slots=mill.getCircuitInventory();
        ItemStack circuit=slots==null || slots.getSlots()==0 ? ItemStack.EMPTY:slots.getStackInSlot(0);
        return mill.getRecipeType()+" "+mill.getOverclockVoltage()+"V 输入"+face+" 输出"+mill.getOutputFacingItems()
                +" 正面"+mill.getFrontFacing()+" 电路"+circuit.save(new CompoundTag());
    }

    static void teach(ServerLevel level,BandData.Band band,CompoundTag skills,String id,BlockPos at,ItemStack output) {
        if (!(MetaMachine.getMachine(level,at) instanceof SimpleTieredMachine mill)) return;
        var steps=skills.getCompound("Steps");
        for (String known:new ArrayList<>(steps.getAllKeys())) if (!skills.getCompound("Methods").contains(known)) steps.remove(known);
        for (String key:FactoryFleet.machines(band.workOrder)) {
            var mark=band.workOrder.getCompound(key);
            if (!CrewOrders.samePlace(mark,level,at)) continue;
            var row=new CompoundTag();
            row.putString("Setup",setup(mill,mark.getInt("Face")));
            row.putString("Family",ProcedureMemory.signature(level,id));
            row.putString("Expected",WorkshopRecipes.id(output.getItem()));
            row.putLong("Taught",level.getGameTime());
            steps.put(id,row);
            skills.put("Steps",steps);
            return;
        }
    }

    static double preference(CrewOrder w,IndustryPort port,String id) {
        double base=FieldTeaching.adjustment(w.hand,id);
        if (base==0) return 0;
        var skills=w.hand.getPersistentData().getCompound(FieldTeaching.SKILLS);
        var steps=skills.getCompound("Steps");
        if (steps.isEmpty()) return base;
        if (!(port.machine instanceof SimpleTieredMachine mill)) return 0;
        String setup=setup(mill,w.book.getCompound(port.key).getInt("Face"));
        String shape=ProcedureMemory.signature(w.level,id);
        var methods=skills.getCompound("Methods");
        boolean exact=methods.hasUUID(id);
        for (var k:steps.getAllKeys()) {
            if (!methods.hasUUID(k) || !w.band.canManage(methods.getUUID(k)) || exact && !k.equals(id)) continue;
            var row=steps.getCompound(k);
            if (!setup.equals(row.getString("Setup")) || !shape.equals(row.getString("Family"))
                    || !exact && (shape.isEmpty() || !shape.equals(ProcedureMemory.signature(w.level,k)))) continue;
            var past=skills.getCompound("Practice").getCompound(id);
            return setup.equals(past.getString("Setup"))?adjust(base,past):base;
        }
        return 0;
    }

    static double adjust(double base,CompoundTag result) {
        int clean=result.getInt("Clean");
        return base+Math.min(100,result.getInt("Faults")*15)
                -(clean<2?0:Math.min(12,clean*2)/(1+result.getDouble("Ticks")/400));
    }

    static void start(CrewOrder w,CompoundTag lot) {
        String id=lot.getString("Recipe");
        if (id.isEmpty() || FieldTeaching.adjustment(w.hand,id)==0) return;
        var at=BlockPos.of(lot.getLong("At"));
        if (!w.level.hasChunkAt(at) || !(MetaMachine.getMachine(w.level,at) instanceof SimpleTieredMachine mill)) return;
        lot.putString("Practiced",setup(mill,w.book.getCompound(lot.getString("Key")).getInt("Face")));
        lot.putLong("PracticeAt",w.now);
    }

    static void result(CrewOrder w,CompoundTag lot,boolean success) {
        if (!lot.contains("Practiced") || lot.getBoolean("ReviewedPractice")) return;
        lot.putBoolean("ReviewedPractice",true);
        String id=lot.getString("Recipe");
        if (FieldTeaching.adjustment(w.hand,id)==0) return;
        var skills=w.hand.getPersistentData().getCompound(FieldTeaching.SKILLS);
        var history=skills.getCompound("Practice");
        if (!history.contains(id) && history.size()>=24)
            history.getAllKeys().stream().min(Comparator.comparingLong(k->history.getCompound(k).getLong("Updated"))).ifPresent(history::remove);
        var row=history.getCompound(id);
        if (!lot.getString("Practiced").equals(row.getString("Setup"))) row=new CompoundTag();
        row.putString("Setup",lot.getString("Practiced"));
        row.putLong("Updated",w.now);
        if (success) {
            row.putInt("Clean",Math.min(10,row.getInt("Clean")+1));
            row.putInt("Faults",Math.max(0,row.getInt("Faults")-1));
            long time=Math.max(1,w.now-lot.getLong("PracticeAt"));
            row.putDouble("Ticks",row.contains("Ticks")?.75*row.getDouble("Ticks")+.25*time:time);
        } else {
            row.putInt("Clean",0);
            row.putInt("Faults",Math.min(7,row.getInt("Faults")+1));
        }
        history.put(id,row);
        skills.put("Practice",history);
    }
}
