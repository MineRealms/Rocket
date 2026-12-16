package cn.minerealms.armory;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;

final class AuroraMenu extends AbstractContainerMenu {
    static final int START = 0, REMOVE = 1;
    private final AuroraMissile missile;
    private final DataSlot clear = DataSlot.standalone();

    AuroraMenu(int id, Inventory inventory) { this(id, inventory, null); }

    AuroraMenu(int id, Inventory inventory, AuroraMissile missile) {
        super(Platform.AURORA_MENU.get(), id);
        this.missile = missile;
        addDataSlot(clear);
    }

    boolean ready() { return clear.get() == 1; }

    @Override public void broadcastChanges() {
        if (missile != null) clear.set(missile.clear() ? 1 : 0);
        super.broadcastChanges();
    }

    @Override public boolean stillValid(Player player) {
        return missile == null ? player.level().isClientSide :
                player instanceof ServerPlayer server && missile.editable(server);
    }

    @Override public boolean clickMenuButton(Player player, int action) {
        if (missile == null || !(player instanceof ServerPlayer p) || p.containerMenu != this
                || !missile.choose(p, action)) return false;
        p.closeContainer();
        return true;
    }

    @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
}
