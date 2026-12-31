package cn.minerealms.ImmersiveAstra.frontier.exchange;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public final class ExchangeMenu extends AbstractContainerMenu {
    private static final int STORAGE_SIZE = 9;
    private final boolean vault;
    private final BlockPos terminalPos;
    private final Container storage;
    private final ServerPlayer owner;
    private final ServerLevel level;
    private final ExchangeSite site;
    private boolean closed;

    public ExchangeMenu(int id, Inventory inventory, FriendlyByteBuf buffer) {
        this(id, inventory, buffer.readBoolean(), buffer.readBlockPos(), null);
    }

    ExchangeMenu(int id, Inventory inventory, boolean vault, BlockPos terminalPos, ExchangeSite site) {
        super(Exchange.MENU.get(), id);
        this.vault = vault;
        this.terminalPos = terminalPos.immutable();
        this.site = site;
        owner = site == null ? null : (ServerPlayer) inventory.player;
        level = owner == null ? null : owner.serverLevel();
        storage = site == null ? new SimpleContainer(STORAGE_SIZE) : vault ? site.vault : site.desk;
        checkContainerSize(storage, STORAGE_SIZE);
        storage.startOpen(inventory.player);
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                addSlot(new Slot(storage, row * 3 + column, 26 + 18 * column, 58 + 18 * row) {
                    @Override public boolean mayPlace(ItemStack stack) {
                        return stillValid(inventory.player) && super.mayPlace(stack);
                    }
                    @Override public boolean mayPickup(Player player) {
                        return stillValid(player) && super.mayPickup(player);
                    }
                });
            }
        }
        for (int row = 0; row < 3; row++)
            for (int column = 0; column < 9; column++)
                addSlot(new Slot(inventory, column + row * 9 + 9, 69 + column * 18, 144 + row * 18));
        for (int column = 0; column < 9; column++)
            addSlot(new Slot(inventory, column, 69 + column * 18, 202));
    }

    public boolean vault() { return vault; }
    public BlockPos terminalPos() { return terminalPos; }

    @Override public boolean stillValid(Player player) {
        if (closed) return false;
        if (player.level().isClientSide) return true;
        return player == owner && player.isAlive() && !player.isSpectator() && player.level() == level
                && terminalPos.closerToCenterThan(player.position(), 6) && level.hasChunkAt(terminalPos)
                && level.getBlockState(terminalPos).is(vault ? Exchange.VAULT.get() : Exchange.DESK.get())
                && ExchangeSite.at(level, terminalPos) == site
                && level.hasChunkAt(site.center) && level.getBlockState(site.center).is(Exchange.CORE.get())
                && (!vault || ExchangeTerminal.access(owner, site));
    }

    @Override public void clicked(int slot, int button, ClickType type, Player player) {
        if (stillValid(player)) super.clicked(slot, button, type, player);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        var slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        var stack = slot.getItem();
        var original = stack.copy();
        boolean moved = index < STORAGE_SIZE ? moveItemStackTo(stack, STORAGE_SIZE, slots.size(), true)
                : moveItemStackTo(stack, 0, STORAGE_SIZE, false);
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }

    @Override public void removed(Player player) {
        if (closed) return;
        super.removed(player);
        closed = true;
        storage.stopOpen(player);
    }
}
