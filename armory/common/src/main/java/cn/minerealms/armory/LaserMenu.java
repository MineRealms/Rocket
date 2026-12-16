package cn.minerealms.armory;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;

final class LaserMenu extends AbstractContainerMenu {
    private final LaserStation tile;
    private final ContainerData values = new SimpleContainerData(6);

    LaserMenu(int id, Inventory inventory) { this(id,inventory,null); }
    LaserMenu(int id, Inventory inventory, LaserStation tile) {
        super(Platform.LASER_MENU.get(), id);
        this.tile = tile;
        addDataSlots(values);
    }

    @Override public void broadcastChanges() {
        if (tile != null) {
            int energy = tile.aboard() ? tile.shipEU : tile.stored;
            values.set(0,tile.aboard() ? 1 : 0);
            values.set(5,tile.getBlockState().is(Armory.BLOCKS.get(Gear.LUV_LASER_CANNON).get()) ? 1 : 0);
            values.set(1,tile.flags);
            values.set(2,tile.status);
            values.set(3,energy & 65535);
            values.set(4,energy >>> 16);
        }
        super.broadcastChanges();
    }

    int energy() { return (values.get(3) & 65535) | (values.get(4) << 16); }
    boolean luv() { return values.get(5)!=0; }
    boolean ship() { return values.get(0) != 0; }
    boolean active(int key) { return (values.get(1) & key) != 0; }
    int status() { return values.get(2); }
    @Override public boolean stillValid(Player player) {
        return tile == null ? player.level().isClientSide : player instanceof ServerPlayer p && tile.access(p);
    }
    @Override public boolean clickMenuButton(Player player, int action) {
        return tile != null && player instanceof ServerPlayer p && p.containerMenu == this && tile.change(p,action);
    }
    @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
}
