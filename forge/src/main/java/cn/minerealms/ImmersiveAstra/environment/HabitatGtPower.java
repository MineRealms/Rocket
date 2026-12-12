package cn.minerealms.ImmersiveAstra.environment;

import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.gregtechceu.gtceu.api.capability.compat.FeCompat;
import com.gregtechceu.gtceu.api.capability.forge.GTCapability;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.IEnergyStorage;

/** An optional input adapter. A GT cable and an FE cable charge the same storage. */
public final class HabitatGtPower implements IEnergyContainer {
    private final BlockEntity tile;
    private final IEnergyStorage storage;
    private final long voltage;
    private long lastAmp = Long.MIN_VALUE;

    private HabitatGtPower(BlockEntity tile, IEnergyStorage storage, long voltage) {
        this.tile = tile;
        this.storage = storage;
        this.voltage = voltage;
    }

    public static LazyOptional<IEnergyContainer> create(BlockEntity tile, IEnergyStorage storage, long voltage) {
        return LazyOptional.of(() -> new HabitatGtPower(tile, storage, voltage));
    }

    public static boolean matches(Capability<?> cap) { return cap == GTCapability.CAPABILITY_ENERGY_CONTAINER; }

    public static int ratio() { return Math.max(1, FeCompat.ratio(true)); }

    @Override public long acceptEnergyFromNetwork(Direction side, long offeredVoltage, long amperage) {
        var level = tile.getLevel();
        if (level == null || level.isClientSide || amperage <= 0 || offeredVoltage <= 0 || offeredVoltage > voltage
                || lastAmp == level.getGameTime()) return 0;
        long offered = offeredVoltage * ratio();
        if (offered > Integer.MAX_VALUE || storage.receiveEnergy((int) offered, true) != offered) return 0;
        storage.receiveEnergy((int) offered, false);
        lastAmp = level.getGameTime();
        return 1;
    }

    @Override public long changeEnergy(long eu) {
        if (eu <= 0) return 0;
        int ratio = ratio();
        int amount = (int) Math.min(eu, Integer.MAX_VALUE / ratio) * ratio;
        int accepted = storage.receiveEnergy(amount, true);
        return storage.receiveEnergy(accepted - accepted % ratio, false) / ratio;
    }

    @Override public boolean inputsEnergy(Direction side) { return true; }
    @Override public long getEnergyStored() { return storage.getEnergyStored() / ratio(); }
    @Override public long getEnergyCapacity() { return storage.getMaxEnergyStored() / ratio(); }
    @Override public long getInputAmperage() { return 1; }
    @Override public long getInputVoltage() { return voltage; }
}
