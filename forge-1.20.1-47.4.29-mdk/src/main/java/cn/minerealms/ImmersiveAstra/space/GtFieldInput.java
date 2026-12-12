package cn.minerealms.ImmersiveAstra.space;

import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.gregtechceu.gtceu.api.capability.forge.GTCapability;
import net.minecraft.core.Direction;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;

/** This class is linked only in a GTCEu installation. */
final class GtFieldInput implements IEnergyContainer {
    private final FieldDevice device;
    private long lastPacket = Long.MIN_VALUE;

    private GtFieldInput(FieldDevice device) { this.device = device; }

    static <T> LazyOptional<T> resolve(FieldDevice device, Capability<T> cap) {
        if (cap != GTCapability.CAPABILITY_ENERGY_CONTAINER) return LazyOptional.empty();
        if (device.input == null) device.input = LazyOptional.of(() -> new GtFieldInput(device));
        return device.input.cast();
    }

    @Override public long acceptEnergyFromNetwork(Direction side, long voltage, long amps) {
        var level = device.getLevel();
        if (level == null || level.isClientSide || device.isRemoved() || amps < 1 || voltage <= 0
                || voltage > getInputVoltage() || getEnergyCanBeInserted() < voltage
                || lastPacket == level.getGameTime()) return 0;
        lastPacket = level.getGameTime();
        changeEnergy(voltage);
        return 1;
    }

    @Override public boolean inputsEnergy(Direction side) { return true; }
    @Override public long getEnergyStored() { return device.energy; }
    @Override public long getEnergyCapacity() { return device.tier.capacity(); }
    @Override public long getInputAmperage() { return 1; }
    @Override public long getInputVoltage() { return device.tier.voltage; }
    @Override public long changeEnergy(long amount) {
        if (device.isRemoved() || device.getLevel() == null || device.getLevel().isClientSide) return 0;
        int delta = (int) Math.max(-getEnergyStored(), Math.min(getEnergyCanBeInserted(), amount));
        device.energy += delta;
        if (delta != 0) device.setChanged();
        return delta;
    }
}
