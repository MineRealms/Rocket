package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.environment.HabitatGtPower;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.fml.ModList;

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

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        loadStation(tag);
        power.restore(tag.getInt("ReserveFE"));
        if (tag.contains("Stock")) {
            CompoundTag stock = tag.getCompound("Stock");
            // Old stations serialized only six slots. Preserve their contents and append the new slots.
            stock.putInt("Size", SLOTS);
            inventory.deserializeNBT(registries, stock);
        }
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        saveStation(tag);
        tag.putInt("ReserveFE", power.getEnergyStored());
        tag.put("Stock", inventory.serializeNBT(registries));
    }

    static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ServiceBlocks.TILE.get(), (be, side) -> be.inventory.automation);
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ServiceBlocks.TILE.get(), (be, side) -> be.power);
        if (GT) {
            event.registerBlockEntity(com.gregtechceu.gtceu.api.capability.GTCapability.CAPABILITY_ENERGY_CONTAINER,
                    ServiceBlocks.TILE.get(), (be, side) -> HabitatGtPower.create(be, be.power, VOLTAGE));
        }
    }
}
