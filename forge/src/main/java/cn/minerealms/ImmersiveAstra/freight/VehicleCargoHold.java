package cn.minerealms.ImmersiveAstra.freight;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Inventory that travels with the vehicle and remains sealed outside the appropriate access state. */
public final class VehicleCargoHold extends ItemStackHandler {
    public VehicleCargoHold(int rows) {
        super(rows * 9);
    }

    public int units() {
        int total = 0;
        for (int slot = 0; slot < getSlots(); slot++) total += getStackInSlot(slot).getCount();
        return total;
    }

    public List<ItemStack> contents() {
        List<ItemStack> result = new ArrayList<>();
        for (int slot = 0; slot < getSlots(); slot++) {
            ItemStack stack = getStackInSlot(slot);
            if (!stack.isEmpty()) result.add(stack.copy());
        }
        return result;
    }

    public static boolean move(net.minecraftforge.items.IItemHandlerModifiable source,
                               net.minecraftforge.items.IItemHandlerModifiable destination,
                               Predicate<ItemStack> filter) {
        if (destination == source) return false;
        ItemStackHandler plan = new ItemStackHandler(destination.getSlots());
        for (int slot = 0; slot < plan.getSlots(); slot++) {
            plan.setStackInSlot(slot, destination.getStackInSlot(slot).copy());
        }
        List<Integer> moving = new ArrayList<>();
        for (int slot = 0; slot < source.getSlots(); slot++) {
            ItemStack stack = source.getStackInSlot(slot);
            if (stack.isEmpty() || !filter.test(stack)) continue;
            if (!ItemHandlerHelper.insertItemStacked(plan, stack.copy(), false).isEmpty()) return false;
            moving.add(slot);
        }
        if (moving.isEmpty()) return false;
        for (int slot = 0; slot < plan.getSlots(); slot++) {
            destination.setStackInSlot(slot, plan.getStackInSlot(slot));
        }
        for (int slot : moving) source.setStackInSlot(slot, ItemStack.EMPTY);
        return true;
    }

    public boolean open(ServerPlayer player, Component title, Predicate<ServerPlayer> accessible) {
        if (!accessible.test(player)) return false;
        var container = new SimpleContainer(getSlots()) {
            @Override public ItemStack getItem(int slot) { return getStackInSlot(slot); }
            @Override public ItemStack removeItem(int slot, int count) { return extractItem(slot, count, false); }
            @Override public ItemStack removeItemNoUpdate(int slot) { return extractItem(slot, getMaxStackSize(), false); }
            @Override public void setItem(int slot, ItemStack stack) { setStackInSlot(slot, stack); }
            @Override public boolean isEmpty() { return units() == 0; }
            @Override public boolean stillValid(Player viewer) {
                return viewer instanceof ServerPlayer server && accessible.test(server);
            }
        };
        player.openMenu(new SimpleMenuProvider((id, inv, viewer) ->
                new ChestMenu(getSlots() == 9 ? net.minecraft.world.inventory.MenuType.GENERIC_9x1
                        : net.minecraft.world.inventory.MenuType.GENERIC_9x3, id, inv, container, getSlots() / 9),
                title));
        return true;
    }
}
