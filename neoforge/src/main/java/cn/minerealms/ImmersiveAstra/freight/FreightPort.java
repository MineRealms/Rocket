package cn.minerealms.ImmersiveAstra.freight;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;

/** Port stock and reserved cargo share the same SavedData file and save boundary. */
final class FreightPort {
    static final int SLOTS = 27;
    static final int TANK = 16000;
    final UUID id;
    final UUID owner;
    final FreightAddress address;
    final boolean sending;
    final ItemStackHandler stock;
    final FluidTank tank;
    boolean present = true;
    boolean team;
    UUID center;
    boolean sealed;
    String industrial = "";
    long accessEpoch;
    int keep;
    FreightFilter filter;

    FreightPort(UUID id, UUID owner, FreightAddress address, boolean sending, Runnable changed) {
        this.id = id;
        this.owner = owner;
        this.address = address;
        this.sending = sending;
        stock = new ItemStackHandler(SLOTS) {
            @Override
            protected void onContentsChanged(int slot) {
                changed.run();
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return FreightPort.this.filter == null || FreightPort.this.filter.matches(stack);
            }
        };
        tank = new FluidTank(TANK, stack -> filter == null || filter.matches(stack)) {
            @Override protected void onContentsChanged() { changed.run(); }
        };
    }

    boolean publicAccess() { return present && !sealed; }

    boolean empty() {
        if (!tank.isEmpty()) return false;
        for (int slot = 0; slot < SLOTS; slot++) {
            if (!stock.getStackInSlot(slot).isEmpty()) return false;
        }
        return true;
    }

    private boolean externalAccess(long epoch) { return epoch == accessEpoch && publicAccess(); }

    IFluidHandler externalTank() {
        long epoch = accessEpoch;
        return new IFluidHandler() {
            @Override public int getTanks() { return 1; }
            @Override public FluidStack getFluidInTank(int slot) { return externalAccess(epoch) ? tank.getFluidInTank(slot).copy() : FluidStack.EMPTY; }
            @Override public int getTankCapacity(int slot) { return externalAccess(epoch) ? tank.getTankCapacity(slot) : 0; }
            @Override public boolean isFluidValid(int slot, FluidStack stack) { return externalAccess(epoch) && sending && tank.isFluidValid(slot, stack); }
            @Override public int fill(FluidStack stack, FluidAction action) { return externalAccess(epoch) && sending ? tank.fill(stack, action) : 0; }
            @Override public FluidStack drain(FluidStack stack, FluidAction action) {
                return externalAccess(epoch) && !sending ? tank.drain(stack, action) : FluidStack.EMPTY;
            }
            @Override public FluidStack drain(int amount, FluidAction action) {
                return externalAccess(epoch) && !sending ? tank.drain(amount, action) : FluidStack.EMPTY;
            }
        };
    }

    IItemHandlerModifiable external() { return publicInventory(false); }

    IItemHandlerModifiable menuInventory() { return publicInventory(true); }

    private IItemHandlerModifiable publicInventory(boolean menu) {
        long epoch = accessEpoch;
        return new IItemHandlerModifiable() {
            @Override public int getSlots() { return SLOTS; }
            @Override public ItemStack getStackInSlot(int slot) { return externalAccess(epoch) ? stock.getStackInSlot(slot).copy() : ItemStack.EMPTY; }
            @Override public int getSlotLimit(int slot) { return externalAccess(epoch) ? stock.getSlotLimit(slot) : 0; }
            @Override public boolean isItemValid(int slot, ItemStack stack) { return externalAccess(epoch) && sending && stock.isItemValid(slot, stack); }
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return externalAccess(epoch) && sending ? stock.insertItem(slot, stack.copy(), simulate) : stack;
            }
            @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return externalAccess(epoch) && (menu || !sending) ? stock.extractItem(slot, amount, simulate) : ItemStack.EMPTY;
            }

            @Override public void setStackInSlot(int slot, ItemStack stack) {
                if (menu && externalAccess(epoch)) stock.setStackInSlot(slot, stack.copy());
            }
        };
    }

    boolean authorizes(UUID actor) {
        return owner.equals(actor) || !sealed && team && cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets.freightTeam(owner, actor);
    }

    int count(FreightFilter selector) {
        if (selector.fluid()) return selector.matches(tank.getFluid()) ? tank.getFluidAmount() : 0;
        int total = 0;
        for (int slot = 0; slot < SLOTS; slot++) {
            var stack = stock.getStackInSlot(slot);
            if (selector.matches(stack)) total += stack.getCount();
        }
        return total;
    }

    List<ItemStack> select(FreightFilter selector, int limit) {
        var selected = new ArrayList<ItemStack>();
        for (int slot = 0; slot < SLOTS && limit > 0; slot++) {
            var stack = stock.getStackInSlot(slot);
            if (selector.matches(stack) && (filter == null || filter.matches(stack))) {
                var take = stock.extractItem(slot, limit, true);
                if (!take.isEmpty()) {
                    selected.add(take);
                    limit -= take.getCount();
                }
            }
        }
        return selected;
    }

    boolean containsShipment(List<ItemStack> shipment) {
        int[] free = new int[SLOTS];
        for (int slot = 0; slot < SLOTS; slot++) free[slot] = stock.getStackInSlot(slot).getCount();
        for (var wanted : shipment) {
            int remaining = wanted.getCount();
            for (int slot = 0; slot < SLOTS && remaining > 0; slot++) {
                if (free[slot] == 0 || !ItemStack.isSameItemSameComponents(stock.getStackInSlot(slot), wanted)) continue;
                int count = Math.min(free[slot], remaining);
                free[slot] -= count;
                remaining -= count;
            }
            if (remaining != 0) return false;
        }
        return true;
    }

    void take(List<ItemStack> shipment) {
        for (var stack : shipment) {
            int left = stack.getCount();
            for (int slot = 0; slot < SLOTS && left > 0; slot++) {
                if (ItemStack.isSameItemSameComponents(stock.getStackInSlot(slot), stack)) {
                    left -= stock.extractItem(slot, left, false).getCount();
                }
            }
            if (left != 0) throw new IllegalStateException("Freight source changed during server transaction");
        }
    }

    boolean fits(List<ItemStack> shipment) {
        return fit(shipment).stream().mapToInt(ItemStack::getCount).sum()
                == shipment.stream().mapToInt(ItemStack::getCount).sum();
    }

    List<ItemStack> fit(List<ItemStack> shipment) {
        var copy = new ItemStackHandler(SLOTS) {
            @Override public boolean isItemValid(int slot, ItemStack stack) {
                return stock.isItemValid(slot, stack);
            }
        };
        for (int slot = 0; slot < SLOTS; slot++) copy.setStackInSlot(slot, stock.getStackInSlot(slot).copy());
        var accepted = new ArrayList<ItemStack>();
        for (var stack : shipment) {
            int count = stack.getCount() - insert(copy, stack.copy(), false).getCount();
            if (count > 0) accepted.add(stack.copyWithCount(count));
        }
        return accepted;
    }

    void receive(List<ItemStack> shipment) {
        for (var stack : shipment) {
            if (!insert(stock, stack.copy(), false).isEmpty()) {
                throw new IllegalStateException("Freight destination changed during server transaction");
            }
        }
    }

    static ItemStack insert(ItemStackHandler inventory, ItemStack stack, boolean simulate) {
        for (int slot = 0; slot < inventory.getSlots() && !stack.isEmpty(); slot++) {
            stack = inventory.insertItem(slot, stack, simulate);
        }
        return stack;
    }

    CompoundTag save(net.minecraft.core.HolderLookup.Provider registries) {
        var tag = new CompoundTag();
        tag.putUUID("Id", id);
        tag.putUUID("Owner", owner);
        tag.put("Address", address.save());
        tag.putBoolean("Sending", sending);
        tag.putBoolean("Present", present);
        tag.putBoolean("Team", team);
        if (center != null) tag.putUUID("Center", center);
        tag.putBoolean("Sealed", sealed);
        tag.putLong("AccessEpoch", accessEpoch);
        if (!industrial.isEmpty()) tag.putString("Industrial", industrial);
        tag.putInt("Keep", keep);
        if (filter != null) tag.putString("Filter", filter.toString());
        tag.put("Inventory", stock.serializeNBT(registries));
        tag.put("Tank", tank.writeToNBT(registries, new CompoundTag()));
        return tag;
    }

    static FreightPort read(CompoundTag tag, Runnable changed, net.minecraft.core.HolderLookup.Provider registries) {
        var address = FreightAddress.read(tag.getCompound("Address"));
        if (address == null || !tag.hasUUID("Id") || !tag.hasUUID("Owner")) return null;
        var result = new FreightPort(tag.getUUID("Id"), tag.getUUID("Owner"), address, tag.getBoolean("Sending"), changed);
        result.present = tag.getBoolean("Present");
        result.team = tag.getBoolean("Team");
        result.center = tag.hasUUID("Center") ? tag.getUUID("Center") : null;
        result.sealed = tag.getBoolean("Sealed");
        result.accessEpoch = tag.getLong("AccessEpoch");
        result.industrial = tag.getString("Industrial");
        result.keep = Math.max(0, tag.getInt("Keep"));
        result.filter = FreightFilter.parse(tag.getString("Filter"));
        result.stock.deserializeNBT(registries, tag.getCompound("Inventory"));
        result.tank.readFromNBT(registries, tag.getCompound("Tank"));
        return result;
    }
}
