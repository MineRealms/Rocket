package cn.minerealms.ImmersiveAstra.frontier.biology;

import javax.annotation.Nullable;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.items.SlotItemHandler;

final class CloningMenu extends AbstractContainerMenu {
    static final int CLONE_BUTTON = 0;
    static final int MACHINE_ROW = 36;
    private final CloningMachine machine;
    private final ItemStackHandler contents;

    CloningMenu(int id, Inventory inventory, @Nullable CloningMachine machine) {
        super(BioResources.CLONER_MENU.get(), id);
        this.machine = machine;
        contents = machine == null ? CloningMachine.inventory(() -> {}) : machine.contents;

        for (int slot = 0; slot < CloningMachine.SIZE; slot++) {
            addSlot(new SlotItemHandler(contents, slot, machineX(slot), MACHINE_ROW) {
                @Override public void setChanged() {
                    super.setChanged();
                    if (machine != null) machine.setChanged();
                }
            });
        }
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++)
                addSlot(new Slot(inventory, column + row * 9 + 9, 8 + column * 18, 91 + row * 18));
        }
        for (int column = 0; column < 9; column++) addSlot(new Slot(inventory, column, 8 + column * 18, 149));
    }

    static int machineX(int slot) { return switch (slot) {
        case CloningMachine.CELL -> 31;
        case CloningMachine.DONOR -> 79;
        default -> 127;
    }; }

    boolean canClone() { return !CloningMachine.availableResult(contents).isEmpty(); }

    @Override public boolean stillValid(Player player) {
        if (player.level().isClientSide) return true;
        if (machine == null || !player.isAlive() || player.isSpectator() || machine.isRemoved()
                || player.level() != machine.getLevel()) return false;
        var pos = machine.getBlockPos();
        return player.distanceToSqr(Vec3.atCenterOf(pos)) <= 64 && player.level().hasChunkAt(pos)
                && player.level().getBlockEntity(pos) == machine;
    }

    @Override public boolean clickMenuButton(Player player, int button) {
        return button == CLONE_BUTTON && !player.level().isClientSide && stillValid(player) && machine.cloneEgg();
    }

    @Override public void clicked(int slot, int button, ClickType clickType, Player player) {
        if (stillValid(player)) super.clicked(slot, button, clickType, player);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        var slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        var stack = slot.getItem();
        var original = stack.copy();
        boolean moved = index < CloningMachine.SIZE ? moveItemStackTo(stack, CloningMachine.SIZE, slots.size(), true)
                : moveItemStackTo(stack, CloningMachine.CELL, CloningMachine.OUTPUT, false);
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return original;
    }
}
