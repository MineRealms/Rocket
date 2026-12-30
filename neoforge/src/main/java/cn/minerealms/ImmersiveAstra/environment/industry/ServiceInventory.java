package cn.minerealms.ImmersiveAstra.environment.industry;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import static cn.minerealms.ImmersiveAstra.environment.industry.ServiceStation.*;

/** Automation can only supply consumables and retrieve byproducts. */
final class ServiceInventory extends ItemStackHandler {
    private final ServiceStation station;

    ServiceInventory(ServiceStation station) {
        super(SLOTS);
        this.station = station;
    }

    @Override protected void onContentsChanged(int slot) {
        if (slot == MODULE) station.plant.moduleChanged();
        station.setChanged();
    }

    @Override public int getSlotLimit(int slot) {
        return slot == DRONE || slot == COLLECTOR || slot == MODULE ? 1 : 64;
    }

    @Override public boolean isItemValid(int slot, ItemStack stack) {
        return switch (slot) {
            case FILTER -> stack.is(ServiceBlocks.FILTER.get());
            case COOLANT -> stack.is(ServiceBlocks.COOLANT.get());
            case KIT -> stack.is(ServiceBlocks.KIT.get());
            case DRONE -> stack.is(ServiceBlocks.DRONE.get());
            case COLLECTOR -> stack.is(ServiceBlocks.COLLECTOR.get());
            case OUTPUT -> stack.is(ServiceBlocks.DUST.get());
            case MODULE -> Abatement.mode(stack) != null;
            case ALKALI -> stack.is(ServiceBlocks.ALKALI.get());
            case CAKE -> stack.is(ServiceBlocks.CAKE.get());
            case WASTE -> stack.is(ServiceBlocks.SILT.get()) || stack.is(ServiceBlocks.SLUDGE.get());
            default -> false;
        };
    }

    final IItemHandler automation = new IItemHandler() {
        @Override public int getSlots() {
            return ServiceInventory.this.getSlots();
        }

        @Override public ItemStack getStackInSlot(int slot) {
            return ServiceInventory.this.getStackInSlot(slot).copy();
        }

        @Override public int getSlotLimit(int slot) {
            return ServiceInventory.this.getSlotLimit(slot);
        }

        @Override public boolean isItemValid(int slot, ItemStack stack) {
            return (slot <= KIT || slot == ALKALI || slot == CAKE) && ServiceInventory.this.isItemValid(slot, stack);
        }

        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return isItemValid(slot, stack) ? ServiceInventory.this.insertItem(slot, stack.copy(), simulate) : stack;
        }

        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return slot == OUTPUT || slot == WASTE ? ServiceInventory.this.extractItem(slot, amount, simulate) : ItemStack.EMPTY;
        }
    };
}
