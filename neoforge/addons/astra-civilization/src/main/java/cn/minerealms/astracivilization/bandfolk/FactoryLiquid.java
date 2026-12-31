package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;

/** A single reagent can be delivered in one sealed container. Blends must
 * already be in isolated tanks. Their exact components and debits are bound
 * to the receipt before GT is allowed to see the first solid ingredient. */
final class FactoryLiquid {
    private FactoryLiquid() {}

    static int stored(SimpleTieredMachine m,FluidStack fluid) {
        long sum=0;
        for (int i=0;i<m.importFluids.getTanks();i++) {
            var at=m.importFluids.getFluidInTank(i);
            if (at.isEmpty()) continue;
            if (!FluidStack.isSameFluidSameComponents(at,fluid)) return -1;
            sum+=at.getAmount();
        }
        return sum>Integer.MAX_VALUE?-1:(int)sum;
    }

    static FluidStack available(SimpleTieredMachine m,SizedFluidIngredient need) {
        for (int i=0;i<m.importFluids.getTanks();i++) {
            var here=m.importFluids.getFluidInTank(i);
            if (!here.isEmpty() && need.test(here.copyWithAmount(need.amount())) && stored(m,here)>=need.amount())
                return here.copyWithAmount(need.amount());
        }
        return FluidStack.EMPTY;
    }

    static FluidStack preview(ServerLevel l,SimpleTieredMachine m,Direction face,SizedFluidIngredient need,ItemStack bucket) {
        if (bucket.getCount()!=1 || face==m.getOutputFacingFluids() && !m.isAllowInputFromOutputSideFluids()) return FluidStack.EMPTY;
        var liquid=FluidUtil.getFluidContained(bucket.copy()).orElse(FluidStack.EMPTY);
        if (liquid.isEmpty() || !need.test(liquid.copyWithAmount(need.amount()))) return FluidStack.EMPTY;
        int before=stored(m,liquid);
        long total=(long)before+liquid.getAmount();
        if (before<0 || before>=need.amount() || total<need.amount() || total>Integer.MAX_VALUE) return FluidStack.EMPTY;
        var input=FluidUtil.getFluidHandler(l,m.getPos(),face).orElse(null);
        if (input==null || input.fill(liquid.copy(),IFluidHandler.FluidAction.SIMULATE)!=liquid.getAmount()
                || !FluidUtil.tryEmptyContainer(bucket.copy(),input,liquid.getAmount(),null,false).isSuccess()) return FluidStack.EMPTY;
        return liquid;
    }

    static ListTag blend(ServerLevel level,SimpleTieredMachine machine,java.util.List<SizedFluidIngredient> needs) {
        var rows=new ListTag();
        if (needs.size()<2 || needs.size()>4 || machine.isAutoOutputFluids() || !machine.exportFluids.isEmpty()) return rows;
        var kinds=new java.util.ArrayList<FluidStack>();
        for (var need:needs) {
            var variants=need.getFluids();
            if (variants.length!=1 || variants[0].isEmpty() || need.amount()<=0) return new ListTag();
            var fluid=variants[0].copyWithAmount(need.amount());
            if (!need.test(fluid) || kinds.stream().anyMatch(k->FluidStack.isSameFluidSameComponents(k,fluid))) return new ListTag();
            kinds.add(fluid);
            var entry=new CompoundTag();
            entry.put("Need",fluid.save(level.registryAccess()));
            int before=0;
            for (int i=0;i<machine.importFluids.getTanks();i++) {
                var contents=machine.importFluids.getFluidInTank(i);
                if (FluidStack.isSameFluidSameComponents(contents,fluid)) {
                    if (Integer.MAX_VALUE-before<contents.getAmount()) return new ListTag();
                    if (before==0) entry.putInt("Slot",i);
                    before+=contents.getAmount();
                }
            }
            if (before<need.amount()) return new ListTag();
            entry.putInt("Before",before);
            rows.add(entry);
        }
        return balance(level,machine,rows,false)?rows:new ListTag();
    }

    static boolean balance(ServerLevel level,SimpleTieredMachine machine,ListTag blend,boolean started) {
        if (blend.size()<2 || blend.size()>4 || machine.isAutoOutputFluids() || !machine.exportFluids.isEmpty()) return false;
        long total=0;
        var kinds=new java.util.ArrayList<FluidStack>();
        for (var raw:blend) {
            var row=(CompoundTag)raw;
            var demand=FluidStack.parseOptional(level.registryAccess(),row.getCompound("Need"));
            if (demand.isEmpty() || row.getInt("Before")<demand.getAmount()
                    || kinds.stream().anyMatch(k->FluidStack.isSameFluidSameComponents(k,demand))) return false;
            kinds.add(demand);
            long left=row.getInt("Before")-(started?demand.getAmount():0);
            for (int i=0;i<machine.importFluids.getTanks();i++) {
                var content=machine.importFluids.getFluidInTank(i);
                if (FluidStack.isSameFluidSameComponents(content,demand)) {
                    left-=content.getAmount();
                    total+=content.getAmount();
                }
            }
            if (left!=0) return false;
        }
        return total==FactoryReconcile.liquid(machine,true);
    }

    static boolean validate(FactoryLine w,SimpleTieredMachine m,FactoryGT.Formula f,CompoundTag lot,Direction side) {
        if (f.uncertain()!=lot.contains("Roll") || f.uncertain() && (f.chance()!=lot.getInt("Roll")
                || f.maximum()!=lot.getInt("RollMax"))) return false;
        if (!f.blend().isEmpty()) return !lot.contains("Reagent") && !lot.contains("Inject")
                && lot.contains("Blend") && !lot.getList("Blend",10).isEmpty()
                && blend(w.l,m,f.blend()).equals(lot.getList("Blend",10));
        if (lot.contains("Blend")) return false;
        if (f.liquid()==null) return !lot.contains("Reagent");
        var material=FluidStack.parseOptional(w.l.registryAccess(),lot.getCompound("Reagent"));
        int qty=lot.getInt("Inject");
        if (material.isEmpty() || material.getAmount()!=f.liquid().amount() || !f.liquid().test(material)
                || stored(m,material)!=lot.getInt("PriorMB") || !m.exportFluids.isEmpty()) return false;
        if (qty==0) return stored(m,material)>=f.liquid().amount();
        var held=CrewOrders.stack(w.l,w.cargo().getCompound(0),"Item");
        var check=preview(w.l,m,side,f.liquid(),held);
        return !check.isEmpty() && qty==check.getAmount() && FluidStack.isSameFluidSameComponents(material,check);
    }

    static void sign(CompoundTag lot,CompoundTag receipt) {
        if (!lot.contains("Reagent")) return;
        receipt.put("Reagent",lot.getCompound("Reagent").copy());
        receipt.putInt("AfterMB",lot.getInt("PriorMB")+lot.getInt("Inject")-lot.getInt("DemandMB"));
    }

    static boolean verified(ServerLevel l,SimpleTieredMachine m,CompoundTag receipt) {
        if (receipt.contains("Blend")) return balance(l,m,receipt.getList("Blend",10),true);
        if (!receipt.contains("Reagent")) return true;
        var fluid=FluidStack.parseOptional(l.registryAccess(),receipt.getCompound("Reagent"));
        return !fluid.isEmpty() && !m.isAutoOutputFluids() && m.exportFluids.isEmpty() && receipt.getInt("AfterMB")>=0
                && stored(m,fluid)==receipt.getInt("AfterMB");
    }

    static boolean submit(FactoryLine w,SimpleTieredMachine m,Direction side,CompoundTag lot,ListTag bag) {
        int qty=lot.getInt("Inject");
        if (qty==0) return true;
        var port=FluidUtil.getFluidHandler(w.l,m.getPos(),side).orElse(null);
        var row=bag.getCompound(0);
        var held=CrewOrders.stack(w.l,row,"Item");
        if (port==null || held.isEmpty()) return false;
        var moved=FluidUtil.tryEmptyContainer(held,port,qty,null,true);
        if (!moved.isSuccess()) return false;
        bag.remove(0);
        if (!moved.getResult().isEmpty()) {
            var shell=FactoryLine.row(w.l,row.getString("From"),moved.getResult());
            shell.putBoolean("Shell",true);
            bag.add(shell);
        }
        w.pack(bag);
        var fluid=FluidStack.parseOptional(w.l.registryAccess(),lot.getCompound("Reagent"));
        if (stored(m,fluid)!=lot.getInt("PriorMB")+qty) return false;
        lot.putLong("DebitedMB",qty);
        return true;
    }
}
