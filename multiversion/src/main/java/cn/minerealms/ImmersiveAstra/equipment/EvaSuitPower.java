package cn.minerealms.ImmersiveAstra.equipment;

import net.minecraft.world.item.ItemStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;

/** Independent of the oxygen cartridge; legacy and newly crafted suits start discharged. */
public final class EvaSuitPower {
    public static final String ENERGY_KEY = "EvaEnergyEU";
    public static final long CAPACITY = 1_600_000L;
    public static final long CONSUMPTION_PER_SECOND = 512L;
    public static final int TIER = 3;

    private EvaSuitPower() {}

    public static long get(ItemStack stack) {
        if (!(stack.getItem() instanceof EvaSuitItem)) return 0;
        return Math.max(0, Math.min(CAPACITY, stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getLong(ENERGY_KEY)));
    }

    public static long receive(ItemStack stack, long amount, boolean simulate) {
        if (!(stack.getItem() instanceof EvaSuitItem) || stack.getCount() != 1 || amount <= 0) return 0;
        long current = get(stack);
        long received = Math.min(amount, CAPACITY - current);
        if (!simulate && received > 0) CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putLong(ENERGY_KEY, current + received));
        return received;
    }

    public static long extract(ItemStack stack, long amount, boolean simulate) {
        if (!(stack.getItem() instanceof EvaSuitItem) || stack.getCount() != 1 || amount <= 0) return 0;
        long current = get(stack);
        long extracted = Math.min(amount, current);
        if (!simulate && extracted > 0) CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putLong(ENERGY_KEY, current - extracted));
        return extracted;
    }

    public static boolean charged(ItemStack stack) {
        return stack.getCount() == 1 && get(stack) >= CONSUMPTION_PER_SECOND;
    }

    public static boolean consumeSecond(ItemStack stack) {
        if (!charged(stack)) return false;
        return extract(stack, CONSUMPTION_PER_SECOND, false) == CONSUMPTION_PER_SECOND;
    }
}
