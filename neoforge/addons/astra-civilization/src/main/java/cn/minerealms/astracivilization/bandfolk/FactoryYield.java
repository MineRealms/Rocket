package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** A chance result may be absent only if all deterministic co-products were
 * observed on the same finish edge and survive unchanged until collection. */
final class FactoryYield {
    private FactoryYield() {}

    private static List<ItemStack> extras(ServerLevel level,CompoundTag receipt) {
        var result=new ArrayList<ItemStack>();
        for (var raw:receipt.getList("Extras",10))
            result.add(ItemStack.parseOptional(level.registryAccess(),(CompoundTag)raw));
        return result;
    }

    private static boolean equal(ItemStack a,ItemStack b) {
        return FactoryLine.same(a,b) && a.getCount()==b.getCount();
    }

    // Reconcile copies only. Multiple rows may be merged into a single
    // physical stack, or split across several slots with the same components.
    static boolean accounts(net.neoforged.neoforge.items.IItemHandler slots,List<ItemStack> items) {
        if (items.isEmpty() || items.stream().anyMatch(ItemStack::isEmpty)) return false;
        var remaining=items.stream().map(ItemStack::copy).toList();
        for (int i=0;i<slots.getSlots();i++) {
            var got=slots.getStackInSlot(i);
            int count=got.getCount();
            if (got.isEmpty()) continue;
            for (var item:remaining) if (FactoryLine.same(got,item)) {
                int n=Math.min(count,item.getCount());
                item.shrink(n);
                count-=n;
                if (count==0) break;
            }
            if (count!=0) return false;
        }
        return remaining.stream().allMatch(ItemStack::isEmpty);
    }

    static boolean waitingInputs(ServerLevel level,CompoundTag tag,net.neoforged.neoforge.items.IItemHandler slots) {
        var items=new ArrayList<ItemStack>();
        for (var raw:tag.getList("Bill",10)) {
            var row=(CompoundTag)raw;
            if (row.contains("mB")) continue;
            var item=CrewOrders.stack(level,row,"Item");
            if (item.isEmpty() || item.getCount()!=row.getInt("Qty")) return false;
            items.add(item);
        }
        return accounts(slots,items);
    }

    static boolean matches(ServerLevel level,SimpleTieredMachine machine,CompoundTag receipt,ItemStack target) {
        if (!receipt.contains("Extras")) return FactoryGT.exact(machine,target);
        if (machine.isAutoOutputItems() || !machine.importItems.isEmpty()) return false;
        var expected=extras(level,receipt);
        if (expected.isEmpty() || expected.size()>5 || !receipt.contains("Roll")) return false;
        if (!target.isEmpty()) expected.add(target);
        return accounts(machine.exportItems,expected);
    }

    static boolean collect(FactoryLine w,SimpleTieredMachine machine,CompoundTag receipt,CompoundTag lot,
                           ItemStack goal,ItemStack planned) {
        int n=receipt.getInt("Observed");
        boolean valid=receipt.contains("Observed") && (n==0 || n==goal.getCount()) && equal(goal,planned)
                && !lot.getBoolean("OutputChanged") && matches(w.l,machine,receipt,n==0?ItemStack.EMPTY:goal)
                && machine.getVoidingMode()==com.gregtechceu.gtceu.api.machine.feature.IVoidable.VoidingMode.VOID_NONE;
        if (!valid) {
            lot.putBoolean("OutputChanged",true);
            w.why("实物与概率批次完工记录不符，保留原票，不再领料");
            return false;
        }
        var port=FactoryGT.port(w.l,machine.getPos(),machine.getOutputFacingItems());
        var bag=w.cargo();
        var products=extras(w.l,receipt);
        int occupied=0;
        for (int i=0;i<machine.exportItems.getSlots();i++)
            if (!machine.exportItems.getStackInSlot(i).isEmpty()) occupied++;
        if (port==null || bag.size()+Math.max(occupied,products.size()+(n>0?1:0))>7) {
            w.why("待核对输出面和随身货位");return false;
        }
        for (var product:products) {
            int left=product.getCount();
            for (int slot=0;slot<port.getSlots();slot++) {
                var preview=port.extractItem(slot,left,true);
                if (!FactoryLine.same(product,preview) || preview.getCount()>left) continue;
                var actual=port.extractItem(slot,preview.getCount(),false);
                if (!actual.isEmpty()) {
                    var row=FactoryLine.row(w.l,"仓库",actual);
                    row.putBoolean("Byproduct",true);
                    bag.add(row);
                    w.pack(bag);
                }
                if (!equal(preview,actual)) break;
                left-=actual.getCount();
                if (left==0) break;
            }
            if (left!=0) {
                lot.putBoolean("OutputChanged",true);
                w.why("副产物取出未通过核验，保留原货与凭据");
                return false;
            }
        }
        return true;
    }
}
