package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;

/** The controller owns every transfer. Bind preloaded, unambiguous tanks to
 * the same ticket as the solid input. No pipe operation or synthetic output. */
final class FactoryHatches {
    private final ServerLevel level;
    private final Map<Long,FluidHatchPartMachine> ports=new TreeMap<>();

    FactoryHatches(ServerLevel level,WorkableElectricMultiblockMachine machine) {
        this.level=level;
        for (var part:machine.getParts()) if (part instanceof FluidHatchPartMachine hatch)
            ports.put(hatch.getPos().asLong(),hatch);
    }

    private boolean assign(ListTag rows,Set<Long> taken,SizedFluidIngredient need,boolean output) {
        var options=need.getFluids();
        if (options.length!=1 || options[0].isEmpty() || need.amount()<=0) return false;
        var fluid=options[0].copyWithAmount(need.amount());
        if (!need.test(fluid)) return false;
        var row=new CompoundTag();
        for (var entry:ports.entrySet()) {
            var tank=entry.getValue().tank;
            if (tank.getHandlerIO()!=(output?IO.OUT:IO.IN) || tank.getTanks()!=1) continue;
            var held=tank.getFluidInTank(0);
            if (!held.isEmpty() && !FluidStack.isSameFluidSameComponents(held,fluid)) continue;
            if (output?(!tank.isFluidValid(0,fluid) || tank.getTankCapacity(0)-held.getAmount()<need.amount())
                    :held.getAmount()<need.amount()) continue;
            // If two hatches could fulfil this position, the actual GT
            // routing cannot be inferred. Leave the goods where they are.
            if (!row.isEmpty() || !taken.add(entry.getKey())) return false;
            row.putLong("Port",entry.getKey());
            row.putBoolean("Out",output);
            row.putInt("Before",held.getAmount());
            row.putInt("Change",need.amount());
            row.putInt("Capacity",tank.getTankCapacity(0));
            row.put("Medium",fluid.save(level.registryAccess()));
        }
        if (row.isEmpty()) return false;
        rows.add(row);
        return true;
    }

    ListTag quote(FactoryGT.Formula recipe) {
        var rows=new ListTag();
        var taken=new HashSet<Long>();
        if (recipe.liquid()!=null && !assign(rows,taken,recipe.liquid(),false)) return null;
        for (var need:recipe.blend()) if (!assign(rows,taken,need,false)) return null;
        for (var out:recipe.discharge()) if (!assign(rows,taken,out,true)) return null;
        return matches(rows,false,false)?rows:null;
    }

    boolean matches(ListTag rows,boolean started,boolean done) {
        if (rows.size()>8 || done && !started) return false;
        var taken=new HashSet<Long>();
        for (int i=0;i<rows.size();i++) {
            var row=rows.getCompound(i);
            long key=row.getLong("Port");
            var hatch=ports.get(key);
            if (hatch==null || !taken.add(key)) return false;
            var tank=hatch.tank;
            boolean out=row.getBoolean("Out");
            if (tank.getTanks()!=1 || tank.getHandlerIO()!=(out?IO.OUT:IO.IN)) return false;
            var fluid=FluidStack.parseOptional(level.registryAccess(),row.getCompound("Medium"));
            int before=row.getInt("Before"),change=row.getInt("Change");
            if (fluid.isEmpty() || before<0 || change!=fluid.getAmount()
                    || row.getInt("Capacity")!=tank.getTankCapacity(0)) return false;
            long expected=(long)before+(out?(done?change:0):(started?-change:0));
            var actual=tank.getFluidInTank(0);
            if (expected!=actual.getAmount() || !actual.isEmpty() && !FluidStack.isSameFluidSameComponents(fluid,actual))
                return false;
        }
        for (var entry:ports.entrySet()) if (!taken.contains(entry.getKey()) && !entry.getValue().tank.isEmpty()) return false;
        return true;
    }
}
