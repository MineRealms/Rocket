package cn.minerealms.ImmersiveAstra.space;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

final class FieldMenu extends AbstractContainerMenu {
    final FieldDevice device;
    final BlockPos pos;
    // Vanilla menu data values are signed shorts on the wire.
    final SimpleContainerData values = new SimpleContainerData(8);

    FieldMenu(int id, Inventory inventory, BlockPos pos) {
        super(SpaceDevices.MENU.get(), id);
        this.pos = pos;
        device = inventory.player.level().getBlockEntity(pos) instanceof FieldDevice d ? d : null;
        addDataSlots(values);
    }

    @Override public void broadcastChanges() {
        if (device != null && device.getLevel() != null && !device.getLevel().isClientSide) {
            values.set(0, device.status.ordinal());
            values.set(1, device.energy & 65535);
            values.set(2, device.energy >>> 16);
            values.set(3, device.active == null ? 0 : device.demand);
            values.set(4, device.percent);
            values.set(5, (device.enabled ? 1 : 0) | (device.useStation ? 2 : 0));
            int volume = device.active == null ? 0 : device.active.volume();
            values.set(6, volume & 65535);
            values.set(7, volume >>> 16);
        }
        super.broadcastChanges();
    }

    int number(int low) { return (values.get(low) & 65535) | (values.get(low + 1) << 16); }

    @Override public boolean stillValid(Player player) {
        return device != null && !device.isRemoved() && player.isAlive() && player.level() == device.getLevel()
                && player.distanceToSqr(Vec3.atCenterOf(pos)) <= 64 && player.level().getBlockEntity(pos) == device
                && (player.level().isClientSide || device.canControl(player));
    }
    @Override public boolean clickMenuButton(Player player, int button) {
        return stillValid(player) && !player.level().isClientSide && device.command(button);
    }
    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
}
