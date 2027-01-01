package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.feature.IVoidable;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;

/** A GT completion edge is the only authority for a chance miss. The sealed
 * bus list belongs to this controller and is never used for extraction. */
final class FactoryAccount {
    private FactoryAccount() {}

    static void seal(IndustryPort port,CompoundTag lot,CompoundTag tag) {
        if (!(port.machine instanceof SimpleTieredMachine)) lot.putBoolean("Multi",true);
        FactoryReconcile.sign(lot,tag);
        tag.putLongArray("Buses",port.outputs.keySet().stream().mapToLong(BlockPos::asLong).toArray());
    }

    private static void append(ListTag items,NotifiableItemStackHandler slots) {
        for (int i=0;i<slots.getSlots();i++) {
            var stack=slots.getStackInSlot(i);
            if (!stack.isEmpty()) items.add(NeoCivilCompat.save(stack));
        }
    }

    private static ListTag read(MetaMachine machine,CompoundTag tag,boolean input) {
        var items=new ListTag();
        if (machine instanceof SimpleTieredMachine mill) {
            if (!input && mill.isAutoOutputItems()) return null;
            append(items,input?mill.importItems:mill.exportItems);
        } else if (machine instanceof WorkableElectricMultiblockMachine multi && multi.isFormed()) {
            var level=machine.getLevel();
            var expected=tag.getLongArray("Buses");
            int seen=0;
            for (var part:multi.getParts()) {
                if (!(part instanceof ItemBusPartMachine bus) || bus.getInventory().getHandlerIO()!=(input?IO.IN:IO.OUT)) continue;
                var at=bus.getPos();
                if (!bus.hasController(machine.getPos()) || !level.hasChunkAt(at) || MetaMachine.getMachine(level,at)!=bus
                        || !input && Arrays.stream(expected).noneMatch(pos->pos==at.asLong())) return null;
                append(items,bus.getInventory());
                seen++;
            }
            if (!input && seen!=expected.length) return null;
        } else return null;
        return items;
    }

    static void observe(MetaMachine machine,CompoundTag tag,boolean finished) {
        if (!tag.getBoolean("Sealed")) return;
        var products=read(machine,tag,false);
        if (products==null || !finished && !products.isEmpty()
                || machine instanceof IVoidable v && v.getVoidingMode()!=IVoidable.VoidingMode.VOID_NONE) {
            tag.putBoolean("Mismatch",true);
            return;
        }
        if (finished) tag.put("ObservedItems",products);
    }

    private static boolean matches(ListTag bill,ListTag remaining,ListTag collected,boolean input) {
        if (remaining==null) return false;
        var stacks=new ArrayList<ItemStack>();
        for (var raw:bill) {
            var row=(CompoundTag)raw;
            if (input && (row.contains("mB") || row.getBoolean("Carrier"))) continue;
            var stack=NeoCivilCompat.item(row);
            if (stack.isEmpty()) return false;
            stacks.add(input?stack.copyWithCount(row.getInt("Qty")):stack);
        }
        for (var list:List.of(remaining,collected)) for (var raw:list) {
            var item=NeoCivilCompat.item((CompoundTag)raw);
            if (item.isEmpty()) return false;
            for (var stack:stacks) {
                if (item.isEmpty()) break;
                if (!CrewOrder.same(item,stack)) continue;
                int n=Math.min(item.getCount(),stack.getCount());
                stack.shrink(n);
                item.shrink(n);
            }
            if (!item.isEmpty()) return false;
        }
        return stacks.stream().allMatch(ItemStack::isEmpty);
    }

    static void collected(CompoundTag lot,ItemStack actual) {
        var collected=lot.getList("TakenItems",10);
        collected.add(NeoCivilCompat.save(actual));
        lot.put("TakenItems",collected);
    }

    static boolean check(CrewOrder w,IndustryPort port,CompoundTag lot,CompoundTag tag) {
        if (!tag.getBoolean("Sealed")) return true;
        if (lot.getBoolean("BalanceConflict") || !FactoryReconcile.paid(lot,tag)) return false;
        var logic=port.machine.getRecipeLogic();
        boolean done=tag.getBoolean("Done");
        boolean started=done || logic.getProgress()>0 || logic.getDuration()>0;
        var stall=w.job.getCompound("StalledLot");
        boolean paused=stall.hasUUID("Ticket") && stall.getUUID("Ticket").equals(tag.getUUID("Ticket"));
        if (!FactoryLiquid.verifyHatches(port,lot,started,done)) return false;
        if (!paused && !done) return true;
        var machine=(MetaMachine)port.machine;
        var input=read(machine,tag,true);
        boolean ok=input!=null && (started?LessonReturns.remaining(lot,input):matches(tag.getList("Bill",10),input,new ListTag(),true));
        if (lot.contains("TankRead") && (lot.contains("LiquidNeeds") || paused))
            ok&=FactoryLiquid.remaining(port,lot,started);
        if (done) {
            ok&=tag.contains("ObservedItems") && matches(tag.getList("ObservedItems",10),read(machine,tag,false),
                    lot.getList("TakenItems",10),false);
            if (tag.contains("Taught")) ok&=LessonReturns.products(tag.getCompound("Taught"),tag.getList("ObservedItems",10));
            if (lot.getBoolean("ExactOutput")) {
                int n=0;
                var goal=NeoCivilCompat.item(lot.getCompound("Goal"));
                for (var raw:tag.getList("ObservedItems",10)) {
                    var stack=NeoCivilCompat.item((CompoundTag)raw);
                    if (!CrewOrder.same(stack,goal)) return false;
                    n+=stack.getCount();
                }
                ok&=n==lot.getInt("YieldEach");
            }
        } else {
            ok&=!port.outputOccupied() && port.fluidOutput()==lot.getLong("Before");
            if (started) {
                var recipe=logic.getLastOriginRecipe();
                if (recipe==null) recipe=logic.getLastRecipe();
                ok&=recipe!=null && recipe.id!=null && lot.getString("Recipe").equals(recipe.id.toString());
            }
        }
        if (paused && lot.getBoolean("Multi")) {
            stall.putString("Balance","多方块实投 "+lot.getInt("Debited")+" 件、注入 "+lot.getLong("DebitedMB")
                    +" mB，复核 "+port.inputs.size()+" 个输入总线、"+port.outputs.size()+" 个输出总线，"
                    +(ok?done?"完工待取":"保留原机加工":"账物不符，锁定原批"));
        }
        return ok;
    }
}
