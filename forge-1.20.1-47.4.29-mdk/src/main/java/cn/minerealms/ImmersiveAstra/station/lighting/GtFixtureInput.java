package cn.minerealms.ImmersiveAstra.station.lighting;

import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.gregtechceu.gtceu.api.capability.compat.FeCompat;
import com.gregtechceu.gtceu.api.capability.forge.GTCapability;
import net.minecraft.core.Direction;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;

/** Loaded only when the optional GTCEu provider is installed. */
final class GtFixtureInput implements IEnergyContainer {
    private static final long VOLTAGE = 32;
    private final FixtureEntity fixture;
    private long lastAmp = Long.MIN_VALUE;

    private GtFixtureInput(FixtureEntity fixture) {
        this.fixture = fixture;
    }

    static LazyOptional<IEnergyContainer> create(FixtureEntity fixture) {
        return LazyOptional.of(() -> new GtFixtureInput(fixture));
    }

    static boolean matches(Capability<?> capability) {
        return capability == GTCapability.CAPABILITY_ENERGY_CONTAINER;
    }

    static int ratio() {
        return Math.max(1, FeCompat.ratio(true));
    }

    @Override
    public long acceptEnergyFromNetwork(Direction side, long voltage, long amperage) {
        var world = fixture.getLevel();
        if (world == null || world.isClientSide || voltage <= 0 || voltage > VOLTAGE || amperage <= 0
                || lastAmp == world.getGameTime()) return 0;
        long fe = voltage * ratio();
        if (fe > FixtureEntity.capacity() - fixture.chargeStored()) return 0;
        fixture.charge((int) fe, false);
        lastAmp = world.getGameTime();
        return 1;
    }

    @Override public boolean inputsEnergy(Direction side) { return true; }

    @Override public long changeEnergy(long eu) {
        if (eu <= 0) return 0;
        long accepted = Math.max(0, Math.min(eu, (FixtureEntity.capacity() - fixture.chargeStored()) / ratio()));
        fixture.charge((int) (accepted * ratio()), false);
        return accepted;
    }

    @Override public long getEnergyStored() { return fixture.chargeStored() / ratio(); }
    @Override public long getEnergyCapacity() { return FixtureEntity.capacity() / ratio(); }
    @Override public long getInputAmperage() { return 1; }
    @Override public long getInputVoltage() { return VOLTAGE; }
}
