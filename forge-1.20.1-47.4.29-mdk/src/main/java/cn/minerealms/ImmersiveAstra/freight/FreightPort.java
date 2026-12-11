package cn.minerealms.ImmersiveAstra.freight;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.templates.FluidTank;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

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

    IFluidHandler externalTank() {
        return new IFluidHandler() {
            @Override public int getTanks() { return 1; }
            @Override public FluidStack getFluidInTank(int slot) { return present ? tank.getFluidInTank(slot) : FluidStack.EMPTY; }
            @Override public int getTankCapacity(int slot) { return tank.getTankCapacity(slot); }
            @Override public boolean isFluidValid(int slot, FluidStack stack) { return present && sending && tank.isFluidValid(slot, stack); }
            @Override public int fill(FluidStack stack, FluidAction action) { return present && sending ? tank.fill(stack, action) : 0; }
            @Override public FluidStack drain(FluidStack stack, FluidAction action) {
                return present && !sending ? tank.drain(stack, action) : FluidStack.EMPTY;
            }
            @Override public FluidStack drain(int amount, FluidAction action) {
                return present && !sending ? tank.drain(amount, action) : FluidStack.EMPTY;
            }
        };
    }

    IItemHandler external() {
        return new IItemHandler() {
            @Override public int getSlots() { return SLOTS; }
            @Override public ItemStack getStackInSlot(int slot) { return present ? stock.getStackInSlot(slot) : ItemStack.EMPTY; }
            @Override public int getSlotLimit(int slot) { return stock.getSlotLimit(slot); }
            @Override public boolean isItemValid(int slot, ItemStack stack) { return present && sending && stock.isItemValid(slot, stack); }
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return present && sending ? stock.insertItem(slot, stack, simulate) : stack;
            }
            @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return present && !sending ? stock.extractItem(slot, amount, simulate) : ItemStack.EMPTY;
            }
        };
    }

    boolean authorizes(UUID actor) {
        return owner.equals(actor) || team && cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets.freightTeam(owner, actor);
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

    void take(List<ItemStack> shipment) {
        for (var stack : shipment) {
            int left = stack.getCount();
            for (int slot = 0; slot < SLOTS && left > 0; slot++) {
                if (ItemStack.isSameItemSameTags(stock.getStackInSlot(slot), stack)) {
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
        copy.deserializeNBT(stock.serializeNBT());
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

    CompoundTag save() {
        var tag = new CompoundTag();
        tag.putUUID("Id", id);
        tag.putUUID("Owner", owner);
        tag.put("Address", address.save());
        tag.putBoolean("Sending", sending);
        tag.putBoolean("Present", present);
        tag.putBoolean("Team", team);
        tag.putInt("Keep", keep);
        if (filter != null) tag.putString("Filter", filter.toString());
        tag.put("Inventory", stock.serializeNBT());
        tag.put("Tank", tank.writeToNBT(new CompoundTag()));
        return tag;
    }

    static FreightPort read(CompoundTag tag, Runnable changed) {
        var address = FreightAddress.read(tag.getCompound("Address"));
        if (address == null || !tag.hasUUID("Id") || !tag.hasUUID("Owner")) return null;
        var result = new FreightPort(tag.getUUID("Id"), tag.getUUID("Owner"), address, tag.getBoolean("Sending"), changed);
        result.present = tag.getBoolean("Present");
        result.team = tag.getBoolean("Team");
        result.keep = Math.max(0, tag.getInt("Keep"));
        result.filter = FreightFilter.parse(tag.getString("Filter"));
        result.stock.deserializeNBT(tag.getCompound("Inventory"));
        result.tank.readFromNBT(tag.getCompound("Tank"));
        return result;
    }
}
