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

/** One deterministic reagent, one isolated input tank type, at most one
 * full container. No execution on a preview or a deserialised stock sample. */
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

    static boolean validate(FactoryLine w,SimpleTieredMachine m,FactoryGT.Formula f,CompoundTag lot,Direction side) {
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
