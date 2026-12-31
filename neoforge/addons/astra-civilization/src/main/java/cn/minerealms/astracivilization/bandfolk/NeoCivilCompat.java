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
    /** Enchantments and other datapack entries only exist in the running server's registries. */
    static final HolderLookup.Provider REGISTRIES = new HolderLookup.Provider() {
        private final HolderLookup.Provider fixed = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);

        private HolderLookup.Provider current() {
            var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
            return server == null ? fixed : server.registryAccess();
        }

        @Override public java.util.stream.Stream<net.minecraft.resources.ResourceKey<? extends net.minecraft.core.Registry<?>>> listRegistries() {
            return current().listRegistries();
        }

        @Override public <T> Optional<HolderLookup.RegistryLookup<T>> lookup(
                net.minecraft.resources.ResourceKey<? extends net.minecraft.core.Registry<? extends T>> key) {
            return current().lookup(key);
        }
    };

    private NeoCivilCompat() {}

    static ItemStack item(CompoundTag tag) {
        return ItemStack.parseOptional(REGISTRIES, tag);
    }

    static CompoundTag save(ItemStack stack) {
        return stack.isEmpty() ? new CompoundTag() : (CompoundTag) stack.save(REGISTRIES);
    }

    static CompoundTag save(net.neoforged.neoforge.fluids.FluidStack stack) {
        return stack.isEmpty() ? new CompoundTag() : (CompoundTag) stack.save(REGISTRIES);
    }

    static net.neoforged.neoforge.fluids.FluidStack fluid(CompoundTag tag) {
        return net.neoforged.neoforge.fluids.FluidStack.parseOptional(REGISTRIES, tag);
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

    /** A copy of what 1.20 kept in the root of the item tag. */
    static CompoundTag tag(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    /** Changes the custom data itself; {@link #tag} only returns a copy. */
    static void edit(ItemStack stack, java.util.function.Consumer<CompoundTag> change) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, change);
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

    static void enchant(ItemStack stack, net.minecraft.resources.ResourceKey<net.minecraft.world.item.enchantment.Enchantment> kind, int level) {
        stack.enchant(REGISTRIES.holderOrThrow(kind), level);
    }

    /** The sum an item adds to one attribute while it is worn or held in this slot. */
    static double modifier(ItemStack stack, net.minecraft.world.entity.EquipmentSlot slot, Holder<net.minecraft.world.entity.ai.attributes.Attribute> kind) {
        double[] sum = {0};
        stack.forEachModifier(slot, (attribute, modifier) -> { if (attribute.equals(kind)) sum[0] += modifier.amount(); });
        return sum[0];
    }

    static void named(net.minecraft.world.level.block.entity.BaseContainerBlockEntity box, Component name) {
        box.applyComponents(net.minecraft.core.component.DataComponentMap.builder().set(DataComponents.CUSTOM_NAME, name).build(),
                net.minecraft.core.component.DataComponentPatch.EMPTY);
    }
}
