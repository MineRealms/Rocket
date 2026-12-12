package cn.minerealms.astracivilization.bandfolk;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkHooks;

final class HandEquipmentMenu extends AbstractContainerMenu {
    static final List<EquipmentSlot> EQUIPMENT = List.of(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
    private final HandEntity hand;

    HandEquipmentMenu(int id, Inventory inventory, @Nullable HandEntity hand) {
        super(Bandfolk.EQUIPMENT_MENU.get(), id);
        this.hand = hand;
        var clientInventory = new SimpleContainer(EQUIPMENT.size());
        for (int index = 0; index < EQUIPMENT.size(); index++) {
            addSlot(new EquipmentItemSlot(clientInventory, index, equipmentX(index), hand));
        }
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, 9 + row * 9 + column, 8 + column * 18, 76 + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, 8 + column * 18, 134));
        }
    }

    static int equipmentX(int index) {
        return 12 + index * 27;
    }

    static void open(ServerPlayer player, HandEntity hand) {
        if (!canEdit(player, hand)) return;
        NetworkHooks.openScreen(player, new SimpleMenuProvider((id, inventory, viewer) ->
                new HandEquipmentMenu(id, inventory, hand),
                Component.translatable("equipment.bandfolk.title", hand.getDisplayName())));
    }

    private static boolean canEdit(ServerPlayer player, HandEntity hand) {
        if (!player.isAlive() || player.isSpectator() || !hand.isAlive() || hand.level() != player.level()
                || player.distanceToSqr(hand) > 36 || hand.commander() == null) return false;
        var band = BandData.get(player.serverLevel()).forHand(hand.getUUID());
        return band != null && band.commander.equals(hand.commander()) && band.canManage(player.getUUID());
    }

    @Override public boolean stillValid(Player player) {
        return !(player instanceof ServerPlayer server) || hand != null && canEdit(server, hand);
    }

    @Override public void clicked(int slot, int button, ClickType clickType, Player player) {
        if (stillValid(player)) super.clicked(slot, button, clickType, player);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        var slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        var source = slot.getItem();
        var original = source.copy();
        int equipmentCount = EQUIPMENT.size();
        boolean moved;
        if (index < equipmentCount) {
            moved = moveItemStackTo(source, equipmentCount, slots.size(), true);
        } else {
            int destination = EQUIPMENT.indexOf(LivingEntity.getEquipmentSlotForItem(source));
            moved = destination == 0 ? moveItemStackTo(source, 0, 2, false)
                    : moveItemStackTo(source, destination, destination + 1, false);
        }
        if (!moved) return ItemStack.EMPTY;
        if (source.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, source);
        return original;
    }

    private static final class EquipmentItemSlot extends Slot {
        private final EquipmentSlot part;
        private final HandEntity hand;

        private EquipmentItemSlot(SimpleContainer clientInventory, int index, int x, @Nullable HandEntity hand) {
            super(clientInventory, index, x, 38);
            this.part = EQUIPMENT.get(index);
            this.hand = hand;
        }

        @Override public ItemStack getItem() {
            return hand == null ? super.getItem() : hand.getItemBySlot(part);
        }

        @Override public boolean mayPlace(ItemStack stack) {
            return part.getType() == EquipmentSlot.Type.HAND || LivingEntity.getEquipmentSlotForItem(stack) == part;
        }

        @Override public int getMaxStackSize() {
            return 1;
        }

        @Override public void set(ItemStack stack) {
            if (hand == null) super.set(stack);
            else hand.setItemSlot(part, stack);
        }

        @Override public ItemStack remove(int count) {
            if (hand == null) return super.remove(count);
            var equipped = getItem();
            var taken = equipped.split(count);
            if (equipped.isEmpty()) set(ItemStack.EMPTY);
            return taken;
        }
    }
}
