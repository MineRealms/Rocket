package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Optional;

/** Small 1.21 compatibility boundary for data written by the shared Bandfolk logic. */
final class NeoCivilCompat {
    static final HolderLookup.Provider REGISTRIES =
            RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);

    private NeoCivilCompat() {}

    static ItemStack item(CompoundTag tag) {
        return ItemStack.parseOptional(REGISTRIES, tag);
    }

    static CompoundTag save(ItemStack stack) {
        return (CompoundTag) stack.save(REGISTRIES);
    }

    static CompoundTag data(ItemStack stack) {
        return save(stack);
    }

    static boolean hasData(ItemStack stack) {
        return !stack.getComponentsPatch().isEmpty();
    }

    static boolean same(ItemStack first, ItemStack second) {
        return ItemStack.isSameItemSameComponents(first, second);
    }

    /** Legacy NBT view used by older addon probes; callers should migrate writes to CustomData. */
    static CompoundTag tag(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    static ItemStack named(ItemStack stack, Component name) {
        stack.set(DataComponents.CUSTOM_NAME, name);
        return stack;
    }

    static boolean hasName(ItemStack stack) { return stack.has(DataComponents.CUSTOM_NAME); }

    static ItemStack potion(Holder<Potion> potion) {
        var stack = new ItemStack(Items.POTION);
        stack.set(DataComponents.POTION_CONTENTS,
                new PotionContents(Optional.of(potion), Optional.empty(), List.of()));
        return stack;
    }
}
