package cn.minerealms.ImmersiveAstra.station.interior;

import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** One chest menu with an independent inventory and a static furniture model. */
abstract class HabitatStorage extends BaseContainerBlockEntity {
    private static final int SLOTS = 27;
    protected NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);

    HabitatStorage(BlockPos pos, BlockState state) {
        super(HabitatFurnitureRegistration.STORAGE.get(), pos, state);
    }

    protected NonNullList<ItemStack> getItems() { return items; }
    protected void setItems(NonNullList<ItemStack> items) { this.items = items; }
    @Override public int getContainerSize() { return SLOTS; }
    @Override public boolean isEmpty() { return items.stream().allMatch(ItemStack::isEmpty); }
    @Override public ItemStack getItem(int slot) { return items.get(slot); }
    @Override public boolean stillValid(Player player) { return Container.stillValidBlockEntity(this, player); }

    @Override public void setItem(int slot, ItemStack stack) {
        if (stack.getCount() > Math.min(getMaxStackSize(), stack.getMaxStackSize())) {
            stack.setCount(Math.min(getMaxStackSize(), stack.getMaxStackSize()));
        }
        items.set(slot, stack);
        setChanged();
    }

    @Override public ItemStack removeItem(int slot, int count) {
        var stack = ContainerHelper.removeItem(items, slot, count);
        if (!stack.isEmpty()) setChanged();
        return stack;
    }

    @Override public ItemStack removeItemNoUpdate(int slot) { return ContainerHelper.takeItem(items, slot); }

    @Override public void clearContent() {
        items.clear();
        setChanged();
    }

    @Override protected Component getDefaultName() { return getBlockState().getBlock().getName(); }

    @Override protected AbstractContainerMenu createMenu(int id, Inventory inventory) {
        return ChestMenu.threeRows(id, inventory, this);
    }

    static final class Unit extends HabitatFurnitureBlock implements EntityBlock {
        Unit(Kind kind) { super(kind); }

        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new HabitatStoragePlatform(pos, state);
        }

        @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
            if (!level.isClientSide && !next.is(this) && level.getBlockEntity(pos) instanceof HabitatStorage storage) {
                Containers.dropContents(level, pos, storage);
                level.updateNeighbourForOutputSignal(pos, this);
            }
            super.onRemove(state, level, pos, next, moving);
        }
    }
}
