package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.environment.HabitatGtPower;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.EnergyStorage;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.items.IItemHandler;

final class ServiceTile extends ServiceStation {
    private static final int VOLTAGE = 512;
    private static final int CAPACITY = 64_000;
    private static final boolean GT = ModList.get().isLoaded("gtceu");
    private final int ratio = GT ? HabitatGtPower.ratio() : 4;
    private final Battery power = new Battery();

    ServiceTile(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    @Override int storedEu() {
        return power.getEnergyStored() / ratio;
    }

    @Override void debitEu(int cost) {
        power.spend(cost * ratio);
    }

    private final class Battery extends EnergyStorage {
        Battery() {
            super(CAPACITY * ratio, VOLTAGE * ratio, 0);
        }

        @Override public int receiveEnergy(int amount, boolean simulate) {
            int received = super.receiveEnergy(Math.max(0, amount), simulate);
            if (!simulate && received > 0) setChanged();
            return received;
        }

        void spend(int amount) {
            energy -= amount;
            setChanged();
        }

        void restore(int stored) {
            energy = Mth.clamp(stored, 0, capacity);
        }
    }

    @Override public void load(CompoundTag tag) {
        super.load(tag);
        loadStation(tag);
        power.restore(tag.getInt("ReserveFE"));
        if (tag.contains("Stock")) {
            CompoundTag stock = tag.getCompound("Stock");
            // Old stations serialized only six slots. Preserve their contents and append the new slots.
            stock.putInt("Size", SLOTS);
            inventory.deserializeNBT(stock);
        }
    }

    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        saveStation(tag);
        tag.putInt("ReserveFE", power.getEnergyStored());
        tag.put("Stock", inventory.serializeNBT());
    }

    private LazyOptional<IItemHandler> items = LazyOptional.of(() -> inventory.automation);
    private LazyOptional<Battery> energy = LazyOptional.of(() -> power);
    private LazyOptional<?> eu = gtPower();

    private LazyOptional<?> gtPower() {
        return GT ? HabitatGtPower.create(this, power, VOLTAGE) : LazyOptional.empty();
    }

    @Override public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
        if (cap == ForgeCapabilities.ITEM_HANDLER) return items.cast();
        if (cap == ForgeCapabilities.ENERGY) return energy.cast();
        if (GT && HabitatGtPower.matches(cap)) return eu.cast();
        return super.getCapability(cap, side);
    }

    @Override public void invalidateCaps() {
        super.invalidateCaps();
        items.invalidate();
        energy.invalidate();
        eu.invalidate();
    }

    @Override public void reviveCaps() {
        super.reviveCaps();
        items = LazyOptional.of(() -> inventory.automation);
        energy = LazyOptional.of(() -> power);
        eu = gtPower();
    }
}
