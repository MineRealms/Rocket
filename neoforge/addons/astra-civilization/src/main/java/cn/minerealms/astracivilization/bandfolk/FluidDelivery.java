package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.machine.storage.DrumMachine;
import com.gregtechceu.gtceu.common.machine.storage.QuantumTankMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import java.util.UUID;

/** Millibuckets only count on arrival. The physical filled container travels in the existing saved bag. */
final class FluidDelivery {
    private FluidDelivery() {}

    static boolean permitted(ServerLevel level,BlockPos pos,Direction face,UUID owner) {
        if (pos==null || !level.hasChunkAt(pos) || !CrewSpace.mayUse(level,pos,owner)) return false;
        var machine=MetaMachine.getMachine(level,pos);
        return (machine instanceof DrumMachine || machine instanceof QuantumTankMachine)
                && FactoryGT.allowed(level,pos,owner) && FluidUtil.getFluidHandler(level,pos,face).isPresent();
    }

    static FluidStack target(CrewOrder w) {
        return FluidStack.parseOptional(NeoCivilCompat.REGISTRIES, w.job.getCompound("Fluid"));
    }

    private static IFluidHandler visit(CrewOrder w) {
        var key=w.job.getString("Tank");
        var pos=w.site(key);
        if (!w.reach(key,pos)) return null;
        if (!ProductionChain.permitted(w,key) || !permitted(w.level,pos,w.face(key),w.band.commander)) {
            w.pause(key+" 授权失效或接口变化 "+pos.toShortString());
            return null;
        }
        return FluidUtil.getFluidHandler(w.level,pos,w.face(key)).orElse(null);
    }

    private static int count(IFluidHandler tank,FluidStack kind) {
        int amount=0;
        for (int i=0;i<tank.getTanks();i++) {
            var stored=tank.getFluidInTank(i);
            if (kind.isFluidEqual(stored)) amount+=stored.getAmount();
        }
        return amount;
    }

    static int output(IndustryPort p,FluidStack kind) {
        return p.tanks(false).stream().mapToInt(t->count(t,kind)).sum();
    }

    static void tick(CrewOrder w) {
        if (!w.stage().equals("清点")) { FactoryWork.tick(w); return; }
        var tank=visit(w);
        if (tank==null) return;
        var kind=target(w);
        if (kind.isEmpty()) { w.pause("流体样品已失效"); return; }
        int have=count(tank,kind);
        if (w.job.hasUUID("Rule") && FactoryOffice.check(w,have)) return;
        int missing=Math.max(0,w.job.getInt("Count")-have);
        w.job.putInt("Need",missing);
        if (missing==0) { w.complete(); return; }
        kind.setAmount(missing);
        if (tank.fill(kind,IFluidHandler.FluidAction.SIMULATE)<missing) {
            w.pause("交付罐容量不足、流体冲突或输入面关闭"); return;
        }
        w.stage("巡检");
    }

    static boolean canCarry(ItemStack item,FluidStack kind,int amount) {
        if (amount<=0 || FluidUtil.getFluidContained(item).isPresent()) return false;
        var carrier=FluidUtil.getFluidHandler(item.copyWithCount(1)).orElse(null);
        return carrier!=null && carrier.fill(kind.copyWithAmount(amount),IFluidHandler.FluidAction.SIMULATE)==amount;
    }

    static FluidStack outputKind(CrewOrder w,CompoundTag lot) {
        return lot.contains("Reagent")?FluidStack.parseOptional(NeoCivilCompat.REGISTRIES, lot.getCompound("Reagent")):target(w);
    }

    static boolean harvest(CrewOrder w,CompoundTag lot,IndustryPort port) {
        if (!lot.contains("Carrier") || lot.contains("CollectedMB")) return true;
        var goal=outputKind(w,lot);
        int delta=output(port,goal)-lot.getInt("PriorMB");
        int amount=lot.contains("Reagent")?Math.min(delta,lot.getInt("CarryMB")):Math.min(w.job.getInt("Need"),delta);
        if (amount<=0) {
            if (lot.getBoolean("Guaranteed")) {
                w.pause("格雷已完工但目标液未到仓，请检查管道和输出仓"); return false;
            }
            lot.putInt("CollectedMB",0);
            return true;
        }
        int slot=lot.getInt("Carrier");
        var held=w.bag.getItem(slot);
        var cell=FluidUtil.getFluidHandler(held.copy()).orElse(null);
        if (cell==null || !canCarry(held,goal,amount)) {
            w.pause("随身空容器无法承载 "+amount+" mB"); return false;
        }
        for (var dock:port.drains.entrySet()) {
            var resource=goal.copyWithAmount(amount);
            if (FluidUtil.tryFluidTransfer(cell,dock.getValue(),resource,false).getAmount()!=amount) continue;
            if (!w.reach("流体输出仓",dock.getKey())) return false;
            var moved=FluidUtil.tryFluidTransfer(cell,dock.getValue(),resource,true);
            if (moved.isEmpty()) { w.pause("输出仓发生变化，待复查"); return false; }
            w.bag.setItem(slot,cell.getContainer());
            lot.putInt("CollectedMB",moved.getAmount());
            lot.putInt("Actual",moved.getAmount());
            return true;
        }
        w.pause("输出流体不可抽取，请检查仓口、过滤器和容器容量");
        return false;
    }

    static boolean deliver(CrewOrder w,CompoundTag lot) {
        if (lot.contains("Reagent") || !lot.contains("Carrier") || lot.getBoolean("Deposited") || lot.getInt("CollectedMB")==0) return true;
        var tank=visit(w);
        if (tank==null) return false;
        int slot=lot.getInt("Carrier");
        var carrier=FluidUtil.getFluidHandler(w.bag.getItem(slot).copy()).orElse(null);
        var kind=target(w);
        int before=count(tank,kind);
        int needed=Math.min(lot.getInt("CollectedMB"),w.job.getInt("Count")-before);
        if (needed>0) {
            var amount=kind.copyWithAmount(needed);
            if (carrier==null || FluidUtil.tryFluidTransfer(tank,carrier,amount,false).getAmount()!=needed) {
                w.pause("交付罐或容器无法精确转移 "+needed+" mB，保留实物"); return false;
            }
            var actual=FluidUtil.tryFluidTransfer(tank,carrier,amount,true);
            w.bag.setItem(slot,carrier.getContainer());
            if (actual.isEmpty()) { w.pause("交付罐拒收，保留订单"); return false; }
            int received=count(tank,kind)-before;
            w.job.putInt("DeliveredMB",w.job.getInt("DeliveredMB")+Math.max(0,received));
            w.job.putInt("Need",Math.max(0,w.job.getInt("Count")-before-received));
            lot.putBoolean("Deposited",true);
            if (received!=actual.getAmount()) { w.pause("交付罐净增量异常，将重新清点"); return false; }
        }
        lot.putBoolean("Deposited",true);
        return true;
    }
}
