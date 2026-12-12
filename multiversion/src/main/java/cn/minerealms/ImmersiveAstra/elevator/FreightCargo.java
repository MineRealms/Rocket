package cn.minerealms.ImmersiveAstra.elevator;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;

/** The manifest stays with the reserved freight lane until its receiving hatch takes delivery. */
final class FreightCargo {
    private static final int TANK_CAPACITY = 16_000;
    final int lane;
    private ItemStack item = ItemStack.EMPTY;
    private FluidStack fluid = FluidStack.EMPTY;

    FreightCargo(int lane) {
        if (lane < 0 || lane >= 8 || lane % 2 != 1) throw new IllegalArgumentException("Invalid freight lane");
        this.lane = lane;
    }

    static boolean port(Object part, IO io) {
        // Never extract from a storage proxy, disabled hatch or shared bus.
        if (part.getClass() == ItemBusPartMachine.class) {
            var bus = (ItemBusPartMachine) part;
            return bus.isWorkingEnabled() && bus.getControllers().size() == 1 && bus.getInventory().getHandlerIO() == io;
        }
        if (part.getClass() == FluidHatchPartMachine.class) {
            var hatch = (FluidHatchPartMachine) part;
            return hatch.isWorkingEnabled() && hatch.getControllers().size() == 1 && hatch.tank.getHandlerIO() == io;
        }
        return false;
    }

    static boolean waiting(MetaMachine source) {
        if (source instanceof ItemBusPartMachine bus) {
            var inventory = bus.getInventory();
            for (int slot = 0; slot < inventory.getSlots(); slot++) if (!inventory.getStackInSlot(slot).isEmpty()) return true;
        } else if (source instanceof FluidHatchPartMachine hatch) {
            for (int tank = 0; tank < hatch.tank.getTanks(); tank++) if (!hatch.tank.getFluidInTank(tank).isEmpty()) return true;
        }
        return false;
    }

    boolean empty() {
        return item.isEmpty() && fluid.isEmpty();
    }

    void load(MetaMachine source) {
        if (!empty()) return;
        if (source instanceof ItemBusPartMachine bus) {
            var inventory = bus.getInventory();
            for (int slot = 0; slot < inventory.getSlots(); slot++) {
                item = inventory.extractItemInternal(slot, 64, false);
                if (!item.isEmpty()) return;
            }
        } else if (source instanceof FluidHatchPartMachine hatch) {
            fluid = hatch.tank.drainInternal(TANK_CAPACITY, FluidAction.EXECUTE);
        }
    }

    boolean deliver(MetaMachine target) {
        int before = item.getCount() + fluid.getAmount();
        if (!item.isEmpty() && target instanceof ItemBusPartMachine bus) {
            var inventory = bus.getInventory();
            for (int slot = 0; slot < inventory.getSlots() && !item.isEmpty(); slot++) {
                item = inventory.insertItemInternal(slot, item.copy(), false);
            }
        } else if (!fluid.isEmpty() && target instanceof FluidHatchPartMachine hatch) {
            int inserted = hatch.tank.fillInternal(fluid.copy(), FluidAction.EXECUTE);
            fluid.shrink(inserted);
        }
        return before != item.getCount() + fluid.getAmount();
    }

    CompoundTag save(HolderLookup.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("Lane", lane);
        if (!item.isEmpty()) tag.put("Item", item.save(registries));
        if (!fluid.isEmpty()) tag.put("Fluid", fluid.save(registries));
        return tag;
    }

    static FreightCargo read(CompoundTag tag, HolderLookup.Provider registries) {
        var cargo = new FreightCargo(tag.getInt("Lane"));
        cargo.item = ItemStack.parseOptional(registries, tag.getCompound("Item"));
        cargo.fluid = FluidStack.parseOptional(registries, tag.getCompound("Fluid"));
        return cargo;
    }
}
