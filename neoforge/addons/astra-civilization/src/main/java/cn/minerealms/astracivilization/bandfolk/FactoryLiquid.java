package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.neoforged.neoforge.fluids.FluidStack;

/** Compare each authorised input tank, including its position in the port
 * order, before the first debit and between trips to distinct hatches. */
final class FactoryLiquid {
    private FactoryLiquid() {}
    static void budget(IndustryPort port,com.gregtechceu.gtceu.api.recipe.kind.GTRecipe recipe,FactoryScenario plan) {
        var cap=com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability.CAP;
        for (boolean output:new boolean[]{false,true}) {
            var entries=output?recipe.getOutputContents(cap):recipe.getInputContents(cap);
            for (var entry:entries) {
                if (!(entry.content instanceof net.neoforged.neoforge.fluids.crafting.FluidIngredient need)
                        || need.getStacks().length!=1 || entry.chance<=0 || entry.chance!=entry.maxChance) continue;
                long amount=0;
                int count=0,slot=0;
                long at=0;
                for (var handler:(output?port.drains:port.sources).entrySet()) {
                    var tank=handler.getValue();
                    for (int i=0;i<tank.getTanks();i++) {
                        var held=tank.getFluidInTank(i);
                        if (!held.isFluidEqual(need.getStacks()[0]) && !(output && held.isEmpty())) continue;
                        amount=output?tank.getTankCapacity(i)-held.getAmount():held.getAmount();
                        at=handler.getKey().asLong();
                        slot=i;
                        count++;
                    }
                }
                // A routed, filtered or split supply needs a new live survey.
                if (count==1) plan.tank(at,slot,output,amount,need.getAmount());
            }
        }
    }

    // Single-tank hatches can be matched to a deterministic recipe before
    // starting. Other layouts retain their existing aggregate verification.
    static ListTag hatches(IndustryPort port,com.gregtechceu.gtceu.api.recipe.kind.GTRecipe recipe) {
        var rows=new ListTag();
        var used=new java.util.HashSet<Long>();
        var cap=com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability.CAP;
        for (boolean out:new boolean[]{false,true}) {
            var terms=out?recipe.getOutputContents(cap):recipe.getInputContents(cap);
            for (var term:terms) {
                if (term.chance<=0 || term.chance!=term.maxChance || rows.size()>=8
                        || !(term.content instanceof net.neoforged.neoforge.fluids.crafting.FluidIngredient need)
                        || need.getStacks().length!=1 || need.getAmount()<=0) return null;
                var medium=new FluidStack(need.getStacks()[0],need.getAmount());
                var row=new CompoundTag();
                for (var entry:(out?port.drains:port.sources).entrySet()) {
                    var tank=entry.getValue();
                    if (tank.getTanks()!=1) return null;
                    var held=tank.getFluidInTank(0);
                    if (!held.isEmpty() && !held.isFluidEqual(medium)) continue;
                    if (out?tank.getTankCapacity(0)-held.getAmount()<need.getAmount():held.getAmount()<need.getAmount()) continue;
                    if (!row.isEmpty() || !used.add(entry.getKey().asLong())) return null;
                    row.putLong("Port",entry.getKey().asLong());
                    row.putBoolean("Out",out);
                    row.putInt("Before",held.getAmount());
                    row.putInt("Capacity",tank.getTankCapacity(0));
                    row.putInt("Change",need.getAmount());
                    row.put("Medium",medium.writeToNBT(new CompoundTag()));
                }
                if (row.isEmpty()) return null;
                rows.add(row);
            }
        }
        return rows;
    }

    static boolean verifyHatches(IndustryPort port,CompoundTag lot,boolean started,boolean done) {
        if (!lot.contains("Hatches")) return true;
        for (var raw:lot.getList("Hatches",10)) {
            var row=(CompoundTag)raw;
            boolean out=row.getBoolean("Out");
            var at=net.minecraft.core.BlockPos.of(row.getLong("Port"));
            var tank=(out?port.drains:port.sources).get(at);
            if (tank==null || tank.getTanks()!=1 || tank.getTankCapacity(0)!=row.getInt("Capacity")) return false;
            var fluid=FluidStack.loadFluidStackFromNBT(row.getCompound("Medium"));
            int delta=row.getInt("Change");
            long expected=(long)row.getInt("Before")+(out?(done?delta:0):(started?-delta:0));
            var actual=tank.getFluidInTank(0);
            if (fluid.isEmpty() || fluid.getAmount()!=delta || expected!=actual.getAmount()
                    || !actual.isEmpty() && !actual.isFluidEqual(fluid)) return false;
        }
        return true;
    }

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
