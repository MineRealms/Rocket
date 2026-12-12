package cn.minerealms.ImmersiveAstra.frontier.biology;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.ItemStackHandler;

final class CloningMachine extends BlockEntity implements MenuProvider {
    static final int CELL = 0;
    static final int FAT = 1;
    static final int ENDER_EYE = 2;
    static final int SPIDER_EYE = 3;
    static final int DONOR = 4;
    static final int OUTPUT = 5;
    static final int SIZE = 6;

    final ItemStackHandler contents = inventory(this::setChanged);

    CloningMachine(BlockPos pos, BlockState state) {
        super(BioResources.CLONER_ENTITY.get(), pos, state);
    }

    static ItemStackHandler inventory(Runnable dirty) {
        return new ItemStackHandler(SIZE) {
            @Override public boolean isItemValid(int slot, ItemStack stack) {
                return switch (slot) {
                    case CELL -> stack.is(BioResources.CELL.get());
                    case FAT -> stack.is(BioResources.FAT.get());
                    case ENDER_EYE -> stack.is(Items.ENDER_EYE);
                    case SPIDER_EYE -> stack.is(Items.SPIDER_EYE);
                    case DONOR -> eggFor(stack) != null;
                    default -> false;
                };
            }

            @Override protected void onContentsChanged(int slot) { dirty.run(); }
        };
    }

    @Nullable static Item eggFor(ItemStack donor) {
        if (donor.is(BioResources.SALT_SAMPLE.get())) return BioResources.SALT_EGG.get();
        if (donor.is(BioResources.FAT.get())) return BioResources.ICE_EGG.get();
        if (donor.is(BioResources.CRYSTAL.get())) return BioResources.CRYSTAL_EGG.get();
        if (donor.is(Items.BEEF)) return Items.COW_SPAWN_EGG;
        if (donor.is(Items.PORKCHOP)) return Items.PIG_SPAWN_EGG;
        if (donor.is(Items.MUTTON)) return Items.SHEEP_SPAWN_EGG;
        if (donor.is(Items.CHICKEN)) return Items.CHICKEN_SPAWN_EGG;
        if (donor.is(Items.RABBIT)) return Items.RABBIT_SPAWN_EGG;
        return switch (BioResources.sulfurDonor(donor)) {
            case "sulfur_glider" -> BioResources.GLIDER_EGG.get();
            case "mirror_moth" -> BioResources.MOTH_EGG.get();
            default -> null;
        };
    }

    static ItemStack availableResult(ItemStackHandler slots) {
        for (int slot = CELL; slot < DONOR; slot++) {
            var stack = slots.getStackInSlot(slot);
            if (stack.isEmpty() || !slots.isItemValid(slot, stack)) return ItemStack.EMPTY;
        }
        var egg = eggFor(slots.getStackInSlot(DONOR));
        if (egg == null) return ItemStack.EMPTY;
        var output = slots.getStackInSlot(OUTPUT);
        var result = new ItemStack(egg);
        if (!output.isEmpty() && (!ItemStack.isSameItemSameComponents(output, result)
                || output.getCount() >= output.getMaxStackSize())) return ItemStack.EMPTY;
        return result;
    }

    boolean cloneEgg() {
        if (level == null || level.isClientSide || isRemoved()) return false;
        var result = availableResult(contents);
        if (result.isEmpty()) return false;
        for (int slot = CELL; slot <= DONOR; slot++) contents.extractItem(slot, 1, false);
        result.grow(contents.getStackInSlot(OUTPUT).getCount());
        contents.setStackInSlot(OUTPUT, result);
        level.playSound(null, worldPosition, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, .7f, 1);
        return true;
    }

    void dropContents() {
        if (level == null) return;
        for (int slot = 0; slot < SIZE; slot++) {
            var stack = contents.extractItem(slot, contents.getStackInSlot(slot).getCount(), false);
            if (!stack.isEmpty()) Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), stack);
        }
    }

    @Override public Component getDisplayName() { return Component.translatable("block.immersiveastra.cloning_machine"); }

    @Override public CloningMenu createMenu(int id, Inventory inventory, Player player) {
        return new CloningMenu(id, inventory, this);
    }

    @Override protected void saveAdditional(CompoundTag data, HolderLookup.Provider registries) {
        super.saveAdditional(data, registries);
        data.put("Items", contents.serializeNBT(registries));
    }

    @Override public void loadAdditional(CompoundTag data, HolderLookup.Provider registries) {
        super.loadAdditional(data, registries);
        if (data.contains("Items")) contents.deserializeNBT(registries, data.getCompound("Items"));
    }
}
