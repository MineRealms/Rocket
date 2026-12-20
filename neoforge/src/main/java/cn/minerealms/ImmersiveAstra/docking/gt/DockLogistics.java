package cn.minerealms.ImmersiveAstra.docking.gt;

import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;

/** Stock GT bus buffers are the only inventory endpoints. A transfer completes within a server tick. */
final class DockLogistics {
    private DockLogistics() {}

    static int service(long tick, DockController dock, DockController core, int maxEU, int lanes) {
        if (dock.lastService == tick || core.lastService == tick) return 0;
        long elapsed = dock.lastService == Long.MIN_VALUE ? 1 : Math.min(5, Math.max(1, tick - dock.lastService));
        dock.lastService = core.lastService = tick;
        if (!(DockMachines.part(dock, "energy") instanceof EnergyHatchPartMachine input)
                || !(DockMachines.part(core, "energy") instanceof EnergyHatchPartMachine output)
                || !exclusive(input, dock) || !exclusive(output, core)
                || !input.isWorkingEnabled() || !output.isWorkingEnabled()) return 0;

        var source = input.energyContainer;
        var target = output.energyContainer;
        long voltage = source.getInputVoltage();
        long amps = Math.min(source.getInputAmperage(), target.getOutputAmperage());
        if (voltage <= 0 || voltage != target.getOutputVoltage() || amps <= 0) return 0;
        // Keep one rated packet for port control and the mechanical lock.
        long surplus = Math.max(0, source.getEnergyStored() - voltage);
        long budget = Math.min(surplus, voltage * amps * elapsed);
        if (budget <= 0) return 0;

        // Reserve one amp for propulsion if the caller can accept it, then fill the onboard grid.
        long propulsion = Math.min(Math.max(0, maxEU), Math.min(voltage * elapsed, budget));
        long shore = Math.min(budget - propulsion, target.getEnergyCanBeInserted() + core.gridRoom());
        long taken = source.removeEnergy(propulsion + shore);
        int charged = (int) Math.min(taken, propulsion);
        long transferred = target.addEnergy(Math.min(taken - charged, target.getEnergyCanBeInserted()));
        long remainder = taken - charged - transferred;
        remainder -= core.acceptShore(remainder);
        if (remainder > 0) source.addEnergy(remainder);

        if (lanes > 0 && (dock.lastCargo == Long.MIN_VALUE || tick - dock.lastCargo >= 5)) {
            dock.lastCargo = tick;
            items(dock, "import_item", core, "import_item", lanes);
            items(core, "export_item", dock, "export_item", lanes);
            fluids(dock, "import_fluid", core, "import_fluid", 1000 * lanes);
            fluids(core, "export_fluid", dock, "export_fluid", 1000 * lanes);
        }
        return charged;
    }

    private static boolean exclusive(IMultiPart part, DockController controller) {
        return part.getControllers().size() == 1 && part.getControllers().contains(controller);
    }

    private static void items(DockController from, String fromPort, DockController to, String toPort, int limit) {
        if (!(DockMachines.part(from, fromPort) instanceof ItemBusPartMachine source)
                || !(DockMachines.part(to, toPort) instanceof ItemBusPartMachine target)
                || !exclusive(source, from) || !exclusive(target, to)
                || !source.isWorkingEnabled() || !target.isWorkingEnabled()) return;
        var origin = source.getInventory();
        var destination = target.getInventory();
        for (int fromSlot = 0; fromSlot < origin.getSlots() && limit > 0; fromSlot++) {
            if (moveItem(origin, fromSlot, destination)) limit--;
        }
    }

    private static boolean moveItem(NotifiableItemStackHandler from, int fromSlot, NotifiableItemStackHandler to) {
        ItemStack available = from.extractItemInternal(fromSlot, 64, true);
        if (available.isEmpty()) return false;
        for (int toSlot = 0; toSlot < to.getSlots(); toSlot++) {
            int accepted = available.getCount() - to.insertItemInternal(toSlot, available.copy(), true).getCount();
            if (accepted <= 0) continue;
            ItemStack original = from.getStackInSlot(fromSlot).copy();
            ItemStack removed = from.extractItemInternal(fromSlot, accepted, false);
            if (removed.isEmpty()) return false;
            int moved = removed.getCount() - to.insertItemInternal(toSlot, removed.copy(), false).getCount();
            if (moved < removed.getCount()) {
                original.shrink(moved);
                from.setStackInSlot(fromSlot, original);
            }
            return moved > 0;
        }
        return false;
    }

    private static void fluids(DockController from, String fromPort, DockController to, String toPort, int limit) {
        if (!(DockMachines.part(from, fromPort) instanceof FluidHatchPartMachine source)
                || !(DockMachines.part(to, toPort) instanceof FluidHatchPartMachine target)
                || !exclusive(source, from) || !exclusive(target, to)
                || !source.isWorkingEnabled() || !target.isWorkingEnabled()) return;
        moveFluid(source.tank, target.tank, limit);
    }

    private static void moveFluid(NotifiableFluidTank from, NotifiableFluidTank to, int limit) {
        for (int tank = 0; tank < from.getTanks(); tank++) {
            FluidStack original = from.getFluidInTank(tank).copy();
            if (original.isEmpty()) continue;
            int accepted = to.fillInternal(original.copyWithAmount(Math.min(limit, original.getAmount())), FluidAction.SIMULATE);
            if (accepted <= 0) continue;
            from.setFluidInTank(tank, remaining(original, accepted));
            int moved = to.fillInternal(original.copyWithAmount(accepted), FluidAction.EXECUTE);
            if (moved < accepted) from.setFluidInTank(tank, remaining(original, moved));
            return;
        }
    }

    private static FluidStack remaining(FluidStack original, int moved) {
        int amount = original.getAmount() - moved;
        return amount == 0 ? FluidStack.EMPTY : original.copyWithAmount(amount);
    }
}
