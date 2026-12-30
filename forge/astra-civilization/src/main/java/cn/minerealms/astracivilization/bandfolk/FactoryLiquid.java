package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraftforge.fluids.FluidStack;

/** Compare each authorised input tank, including its position in the port
 * order, before the first debit and between trips to distinct hatches. */
final class FactoryLiquid {
    private FactoryLiquid() {}
    static ListTag snapshot(IndustryPort port) {
        var tanks=new ListTag();
        for (var handler:port.tanks(true)) for (int i=0;i<handler.getTanks();i++) {
            var value=handler.getFluidInTank(i);
            tanks.add(value.isEmpty()?new CompoundTag():value.writeToNBT(new CompoundTag()));
        }
        return tanks;
    }

    static boolean matches(IndustryPort port,CompoundTag lot) {
        return !lot.contains("TankRead") || snapshot(port).equals(lot.getList("TankRead",10));
    }

    // Validate the residual after GT consumes the recipe. The last pre-start
    // snapshot already includes the actual bucket transfers.
    static boolean remaining(IndustryPort port,CompoundTag lot,boolean started) {
        if (!lot.contains("TankRead")) return true;
        if (!started) return matches(port,lot);
        if (!lot.contains("LiquidNeeds")) return false;
        var expected=new java.util.ArrayList<FluidStack>();
        for (var raw:lot.getList("TankRead",10)) expected.add(FluidStack.loadFluidStackFromNBT((CompoundTag)raw));
        for (var raw:lot.getList("LiquidNeeds",10)) {
            var need=FluidStack.loadFluidStackFromNBT((CompoundTag)raw);
            if (need.isEmpty()) return false;
            for (var stack:expected) {
                if (stack.isEmpty() || !stack.isFluidEqual(need)) continue;
                int used=Math.min(stack.getAmount(),need.getAmount());
                stack.shrink(used);
                need.shrink(used);
            }
            if (!need.isEmpty()) return false;
        }
        for (var raw:snapshot(port)) {
            var actual=FluidStack.loadFluidStackFromNBT((CompoundTag)raw);
            if (actual.isEmpty()) continue;
            for (var stack:expected) {
                if (stack.isEmpty() || !stack.isFluidEqual(actual)) continue;
                int used=Math.min(stack.getAmount(),actual.getAmount());
                stack.shrink(used);
                actual.shrink(used);
            }
            if (!actual.isEmpty()) return false;
        }
        return expected.stream().allMatch(FluidStack::isEmpty);
    }

    static boolean verifyFill(IndustryPort port,CompoundTag lot,FluidStack liquid,int quantity) {
        var after=snapshot(port);
        var before=lot.getList("TankRead",10);
        if (!lot.contains("TankRead")) return true; // earlier saves have no baseline
        if (before.size()!=after.size() || liquid.isEmpty()) return false;
        long added=0;
        for (int i=0;i<after.size();i++) {
            if (after.getCompound(i).equals(before.getCompound(i))) continue;
            var old=FluidStack.loadFluidStackFromNBT(before.getCompound(i));
            var now=FluidStack.loadFluidStackFromNBT(after.getCompound(i));
            if (!liquid.isFluidEqual(now) || !old.isEmpty() && !liquid.isFluidEqual(old)
                    || now.getAmount()<old.getAmount()) return false;
            added+=now.getAmount()-old.getAmount();
        }
        if (added!=quantity) return false;
        lot.put("TankRead",after);
        return true;
    }
}
