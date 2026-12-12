package cn.minerealms.ImmersiveAstra.environment.equipment;

import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;




import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

final class GearPower {
    interface Device {
        int capacity();
    }

    static final int TRANSFER_FE = 2048;
    private static final String CHARGE = "HabitatChargeFE";

    private GearPower() {}

    static int capacity(ItemStack stack) {
        return stack.getItem() instanceof Device device && stack.getCount() == 1 ? device.capacity() : 0;
    }

    static int stored(ItemStack stack) {
        return Mth.clamp(stack.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.EMPTY).copyTag().getInt(CHARGE), 0, capacity(stack));
    }

    static int receive(ItemStack stack, int offered, boolean simulate) {
        if (offered <= 0) return 0;
        int current = stored(stack);
        int received = Math.min(offered, capacity(stack) - current);
        if (!simulate && received > 0) net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA,stack, data -> data.putInt(CHARGE, current + received));
        return received;
    }

    static boolean spend(ItemStack stack, int amount) {
        int current = stored(stack);
        if (amount <= 0 || current < amount) return false;
        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA,stack, data -> data.putInt(CHARGE, current - amount));
        return true;
    }



    static int barWidth(ItemStack stack) {
        int capacity = capacity(stack);
        return capacity == 0 ? 0 : Math.round(13F * stored(stack) / capacity);
    }

    record FEInput(ItemStack stack) implements IEnergyStorage {
        @Override public int receiveEnergy(int amount, boolean simulate) {
            return receive(stack, Math.min(amount, TRANSFER_FE), simulate);
        }
        @Override public int extractEnergy(int amount, boolean simulate) { return 0; }
        @Override public int getEnergyStored() { return stored(stack); }
        @Override public int getMaxEnergyStored() { return capacity(stack); }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return capacity(stack) > 0; }
    }
}
