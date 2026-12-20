package cn.minerealms.ImmersiveAstra.frontier.biology;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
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
import net.minecraftforge.items.ItemStackHandler;

final class CloningMachine extends BlockEntity implements MenuProvider {
    static final int CELL = 0;
    static final int DONOR = 1;
    static final int OUTPUT = 2;
    static final int SIZE = 3;
    private static final int LEGACY_SIZE = 6;

    final ItemStackHandler contents = inventory(this::setChanged);
    private final List<ItemStack> legacyReturns = new ArrayList<>();

    CloningMachine(BlockPos pos, BlockState state) {
        super(BioResources.CLONER_ENTITY.get(), pos, state);
    }

    static ItemStackHandler inventory(Runnable dirty) {
        return new ItemStackHandler(SIZE) {
            @Override public boolean isItemValid(int slot, ItemStack stack) {
                return switch (slot) {
                    case CELL -> stack.is(BioResources.CELL.get());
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
        if (donor.is(Items.ENDER_EYE)) return Items.ENDERMAN_SPAWN_EGG;
        if (donor.is(Items.SPIDER_EYE)) return Items.SPIDER_SPAWN_EGG;
        if (donor.is(Items.BEEF) || donor.is(Items.COOKED_BEEF)) return Items.COW_SPAWN_EGG;
        if (donor.is(Items.PORKCHOP) || donor.is(Items.COOKED_PORKCHOP)) return Items.PIG_SPAWN_EGG;
        if (donor.is(Items.MUTTON) || donor.is(Items.COOKED_MUTTON)) return Items.SHEEP_SPAWN_EGG;
        if (donor.is(Items.CHICKEN) || donor.is(Items.COOKED_CHICKEN)) return Items.CHICKEN_SPAWN_EGG;
        if (donor.is(Items.RABBIT) || donor.is(Items.COOKED_RABBIT)) return Items.RABBIT_SPAWN_EGG;
        if (donor.is(Items.COD) || donor.is(Items.COOKED_COD)) return Items.COD_SPAWN_EGG;
        if (donor.is(Items.SALMON) || donor.is(Items.COOKED_SALMON)) return Items.SALMON_SPAWN_EGG;
        if (donor.is(Items.TROPICAL_FISH)) return Items.TROPICAL_FISH_SPAWN_EGG;
        if (donor.is(Items.PUFFERFISH)) return Items.PUFFERFISH_SPAWN_EGG;
        if (donor.is(Items.ROTTEN_FLESH)) return Items.ZOMBIE_SPAWN_EGG;
        return switch (BioResources.sulfurDonor(donor)) {
            case "sulfur_glider" -> BioResources.GLIDER_EGG.get();
            case "mirror_moth" -> BioResources.MOTH_EGG.get();
            default -> null;
        };
    }

    static ItemStack availableResult(ItemStackHandler slots) {
        if (!slots.getStackInSlot(CELL).is(BioResources.CELL.get())) return ItemStack.EMPTY;
        var egg = eggFor(slots.getStackInSlot(DONOR));
        if (egg == null) return ItemStack.EMPTY;
        var output = slots.getStackInSlot(OUTPUT);
        var result = new ItemStack(egg);
        if (!output.isEmpty() && (!ItemStack.isSameItemSameTags(output, result)
                || output.getCount() >= output.getMaxStackSize())) return ItemStack.EMPTY;
        return result;
    }

    boolean cloneEgg() {
        if (level == null || level.isClientSide || isRemoved()) return false;
        var result = availableResult(contents);
        if (result.isEmpty()) return false;
        contents.extractItem(CELL, 1, false);
        contents.extractItem(DONOR, 1, false);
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
        for (var stack : legacyReturns)
            Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), stack);
        legacyReturns.clear();
    }

    @Override public Component getDisplayName() { return Component.translatable("block.immersiveastra.cloning_machine"); }

    @Override public CloningMenu createMenu(int id, Inventory inventory, Player player) {
        if (!player.level().isClientSide && !legacyReturns.isEmpty()) {
            for (var stack : legacyReturns) {
                inventory.add(stack);
                if (!stack.isEmpty()) player.drop(stack, false);
            }
            legacyReturns.clear();
            setChanged();
        }
        return new CloningMenu(id, inventory, this);
    }

    @Override protected void saveAdditional(CompoundTag data) {
        super.saveAdditional(data);
        data.put("Items", contents.serializeNBT());
        if (!legacyReturns.isEmpty()) {
            var returns = new ListTag();
            legacyReturns.forEach(stack -> returns.add(stack.save(new CompoundTag())));
            data.put("LegacyReturns", returns);
        }
    }

    @Override public void load(CompoundTag data) {
        super.load(data);
        legacyReturns.clear();
        for (var entry : data.getList("LegacyReturns", Tag.TAG_COMPOUND)) {
            var stack = ItemStack.of((CompoundTag)entry);
            if (!stack.isEmpty()) legacyReturns.add(stack);
        }
        if (!data.contains("Items", Tag.TAG_COMPOUND)) return;
        var saved = data.getCompound("Items");
        if (saved.getInt("Size") != LEGACY_SIZE) {
            contents.deserializeNBT(saved);
            return;
        }
        var old = new ItemStackHandler(LEGACY_SIZE);
        old.deserializeNBT(saved);
        contents.setStackInSlot(CELL, old.getStackInSlot(0));
        contents.setStackInSlot(DONOR, old.getStackInSlot(4));
        contents.setStackInSlot(OUTPUT, old.getStackInSlot(5));
        for (int slot = 1; slot <= 3; slot++) {
            var stack = old.getStackInSlot(slot);
            if (!stack.isEmpty()) legacyReturns.add(stack);
        }
    }
}
