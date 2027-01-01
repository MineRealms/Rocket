package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/** A started controller owns its inputs. Only a matching completion callback
 * and a physical output can free the intermediate for a different controller. */
final class FactoryReconcile {
    private FactoryReconcile() {}

    private static final java.util.List<String> TERMS=java.util.List.of("Blend","Roll","RollMax","Extras","Multi","TankRead","LiquidNeeds",
            "Reagent","DemandMB","PriorMB","Inject","ExactOutput","YieldEach","Goal","Ports","Peers","Locks","Hatches","Taught");

    static void sign(CompoundTag lot,CompoundTag receipt) {
        receipt.putBoolean("Sealed",true);
        for (String key:TERMS) if (lot.contains(key)) receipt.put(key,lot.get(key).copy());
        var rows=lot.getList("Rows",10).copy();
        long units=0,fill=0;
        for (int i=0;i<rows.size();i++) {
            var row=rows.getCompound(i);
            row.remove("Loaded");
            row.remove("Done");
            if (row.getBoolean("Carrier") || row.getBoolean("Loan")) continue;
            if (row.contains("mB")) fill+=row.getInt("mB");
            else units+=row.getInt("Qty");
        }
        receipt.put("Bill",rows);
        receipt.putLong("Units",units);
        receipt.putLong("Fill",fill);
        receipt.putLong("At",lot.getLong("At"));
    }

    static boolean paid(CompoundTag lot,CompoundTag receipt) {
        if (receipt.getBoolean("Sealed")) {
            if (!receipt.contains("Bill")) return false;
            for (String key:TERMS) if (!java.util.Objects.equals(lot.get(key),receipt.get(key))) return false;
        }
        if (!receipt.contains("Bill")) return true; // Existing tickets retain their original checks.
        if (receipt.getLong("At")!=lot.getLong("At") || receipt.getLong("Units")!=lot.getInt("Debited")
                || receipt.getLong("Fill")!=lot.getLong("DebitedMB")) return false;
        var bill=receipt.getList("Bill",10);
        var rows=lot.getList("Rows",10);
        if (bill.isEmpty() || rows.size()!=bill.size()) return false;
        for (int i=0;i<bill.size();i++) {
            var row=rows.getCompound(i).copy();
            row.remove("Done");
            row.remove("Loaded");
            if (!row.equals(bill.getCompound(i))) return false;
        }
        return true;
    }

    private static int items(com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler slots) {
        int count=0;
        for (int i=0;i<slots.getSlots();i++) count+=slots.getStackInSlot(i).getCount();
        return count;
    }

    static long liquid(SimpleTieredMachine machine,boolean input) {
        var tanks=input?machine.importFluids:machine.exportFluids;
        long amount=0;
        for (int i=0;i<tanks.getTanks();i++) amount+=tanks.getFluidInTank(i).getAmount();
        return amount;
    }

    // Both loaders observe onRecipeFinish, so the callback is still absent
    // while a suspended recipe already owns its inputs. GT sets duration
    // after taking inputs and retains it during suspension, even at tick zero.
    static boolean started(SimpleTieredMachine machine,CompoundTag receipt) {
        var logic=machine.getRecipeLogic();
        return receipt.getBoolean("Done") || logic.getProgress()>0 || logic.getDuration()>0;
    }

    static boolean inspect(CompoundTag job,CompoundTag lot,CompoundTag receipt,SimpleTieredMachine machine,
                           boolean started,boolean validFluid) {
        if (lot.getBoolean("BalanceConflict") || !receipt.hasUUID("Ticket")) return false;
        var stall=job.getCompound("StalledLot");
        if (!stall.hasUUID("Ticket") || !receipt.getUUID("Ticket").equals(stall.getUUID("Ticket"))
                || stall.getLong("At")!=machine.getPos().asLong()) return true;
        int in=items(machine.importItems),out=items(machine.exportItems);
        long remaining=liquid(machine,true),produced=liquid(machine,false);
        boolean done=receipt.getBoolean("Done");
        String status=started?done?"完工待取":"已启动，保留原机加工":"等待原机启动";
        int tools=lot.getBoolean("RecoveredTools")?0:LessonReturns.retained(lot);
        boolean consistent=!lot.getBoolean("BalanceConflict") && paid(lot,receipt) && validFluid
                && in==tools+(started?0:lot.getInt("Debited"))
                && (done || out==0 && produced==0);
        if (started && !done) {
            var logic=machine.getRecipeLogic();
            var recipe=logic.getLastOriginRecipe();
            if (recipe==null) recipe=logic.getLastRecipe();
            if (recipe==null || recipe.id==null || !lot.getString("Recipe").equals(recipe.id.toString())) consistent=false;
        }
        stall.putString("Balance","实投 "+lot.getInt("Debited")+" 件、注入 "+lot.getLong("DebitedMB")
                +" mB，输入余 "+in+" 件、"+remaining+" mB，输出 "+out+" 件、"+produced+" mB。"
                +(consistent?status:"账物不符，锁定原批"));
        if (!consistent) {
            stall.putBoolean("Conflict",true);
            lot.putBoolean("BalanceConflict",true);
        }
        return !stall.getBoolean("Conflict");
    }

    static boolean canContinue(CompoundTag job,CompoundTag lot,UUID ticket,ItemStack actual,int left) {
        var stalled=job.getCompound("StalledLot");
        return left>0 && job.getBoolean("Active") && !job.getBoolean("Cancel") && !job.contains("Trial")
                && !job.hasUUID("BaseRule") && !job.hasUUID("Rule") && !job.contains("Freight")
                && !job.contains("Tank") && !lot.getBoolean("Relieved") && !lot.contains("Carrier")
                && !lot.contains("Taught") && !lot.contains("Blend") && !lot.contains("Roll") && !lot.contains("TankRead") && !lot.contains("Reagent")
                && !lot.getBoolean("Multi") && !lot.getBoolean("OutputChanged")
                && job.hasUUID("Id") && stalled.hasUUID("Order") && job.getUUID("Id").equals(stalled.getUUID("Order"))
                && lot.getLong("At")==stalled.getLong("At") && lot.getString("Recipe").equals(stalled.getString("Recipe"))
                && !lot.contains("PeerTrial") && !lot.contains("Practiced") && !lot.contains("SurplusFor")
                && stalled.hasUUID("Ticket") && ticket.equals(stalled.getUUID("Ticket"))
                && stalled.contains("Finished") && !stalled.getBoolean("Conflict") && !lot.getBoolean("BalanceConflict")
                && !actual.isEmpty() && actual.getCount()==stalled.getInt("Actual");
    }

    static void onward(CompoundTag job,CompoundTag previous,CompoundTag next,ItemStack held) {
        var stall=job.getCompound("StalledLot");
        String text=previous.getString("Key")+" 同票实收 "+held.getHoverName().getString()+" ×"+held.getCount()
                +"，随身转往 "+next.getString("Key")+" "+next.getString("Recipe")+"，重新核验产线，无需再领半成品";
        stall.putString("Onward",text);
        job.putString("Plan",text);
        job.putString("Alternatives",text);
    }
}
