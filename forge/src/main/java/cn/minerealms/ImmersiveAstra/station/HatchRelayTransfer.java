package cn.minerealms.ImmersiveAstra.station;

import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

/** Moves resources between ordinary GT buffer hatches on the server thread. */
final class HatchRelayTransfer {
    private static final int ITEMS_PER_TRANSFER = 64;
    private static final int FLUID_PER_TRANSFER = 1000;

    private HatchRelayTransfer() {}

    static void items(NotifiableItemStackHandler source, NotifiableItemStackHandler target) {
        for (int from = 0; from < source.getSlots(); from++) {
            ItemStack available = source.extractItemInternal(from, ITEMS_PER_TRANSFER, true);
            if (available.isEmpty()) continue;
            for (int to = 0; to < target.getSlots(); to++) {
                int accepted = available.getCount() - target.insertItemInternal(to, available.copy(), true).getCount();
                if (accepted <= 0) continue;
                ItemStack original = source.getStackInSlot(from).copy();
                ItemStack removed = source.extractItemInternal(from, accepted, false);
                if (removed.isEmpty()) return;
                int moved = removed.getCount() - target.insertItemInternal(to, removed.copy(), false).getCount();
                if (moved < removed.getCount()) {
                    original.shrink(moved);
                    source.setStackInSlot(from, original);
                }
                return;
            }
        }
    }

    static void fluid(NotifiableFluidTank source, NotifiableFluidTank target) {
        for (int from = 0; from < source.getTanks(); from++) {
            FluidStack original = source.getFluidInTank(from).copy();
            if (original.isEmpty()) continue;
            FluidStack available = new FluidStack(original, Math.min(FLUID_PER_TRANSFER, original.getAmount()));
            int accepted = target.fillInternal(available, FluidAction.SIMULATE);
            if (accepted <= 0) continue;

            // Remove from the exact tank we sampled. This can differ from the tank chosen by aggregate drain.
            source.setFluidInTank(from, remaining(original, accepted));
            int moved = target.fillInternal(new FluidStack(original, accepted), FluidAction.EXECUTE);
            if (moved < accepted) source.setFluidInTank(from, remaining(original, moved));
            return;
        }
    }

    private static FluidStack remaining(FluidStack original, int moved) {
        int left = original.getAmount() - moved;
        return left == 0 ? FluidStack.EMPTY : new FluidStack(original, left);
    }

    static void energy(IEnergyContainer source, IEnergyContainer target) {
        long voltage = source.getInputVoltage();
        long amperage = Math.min(source.getInputAmperage(), target.getOutputAmperage());
        if (voltage <= 0 || voltage != target.getOutputVoltage() || amperage <= 0) return;
        long rate = voltage * Math.min(amperage, Long.MAX_VALUE / voltage);
        long amount = Math.min(rate, Math.min(source.getEnergyStored(), target.getEnergyCanBeInserted()));
        if (amount <= 0) return;
        long removed = source.removeEnergy(amount);
        if (removed <= 0) return;
        long inserted = target.addEnergy(removed);
        if (inserted < removed) source.addEnergy(removed - inserted);
    }
}
