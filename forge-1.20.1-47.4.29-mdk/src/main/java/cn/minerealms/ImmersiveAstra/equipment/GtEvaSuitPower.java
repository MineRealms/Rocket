package cn.minerealms.ImmersiveAstra.equipment;

import com.gregtechceu.gtceu.api.capability.IElectricItem;
import com.gregtechceu.gtceu.api.capability.forge.GTCapability;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.util.LazyOptional;
import org.jetbrains.annotations.Nullable;

/** Loaded only when GTM is present. The suit accepts HV charging without supplying other devices. */
final class GtEvaSuitPower implements ICapabilityProvider, IElectricItem {
    private final ItemStack stack;
    private final LazyOptional<IElectricItem> electric = LazyOptional.of(() -> this);

    private GtEvaSuitPower(ItemStack stack) { this.stack = stack; }

    static ICapabilityProvider create(ItemStack stack) { return new GtEvaSuitPower(stack); }

    @Override public <T> LazyOptional<T> getCapability(Capability<T> capability, @Nullable Direction side) {
        return capability == GTCapability.CAPABILITY_ELECTRIC_ITEM ? electric.cast() : LazyOptional.empty();
    }

    @Override public boolean canProvideChargeExternally() { return false; }
    @Override public boolean chargeable() { return true; }
    @Override public int getTier() { return EvaSuitPower.TIER; }
    @Override public long getTransferLimit() { return 512L; }
    @Override public long getMaxCharge() { return EvaSuitPower.CAPACITY; }
    @Override public long getCharge() { return EvaSuitPower.get(stack); }

    @Override public long charge(long amount, int chargerTier, boolean ignoreTransferLimit, boolean simulate) {
        if (chargerTier < getTier() || amount <= 0) return 0;
        return EvaSuitPower.receive(stack, ignoreTransferLimit ? amount : Math.min(amount, getTransferLimit()), simulate);
    }

    @Override public long discharge(long amount, int chargerTier, boolean ignoreTransferLimit, boolean externally, boolean simulate) {
        if (externally || chargerTier < getTier() || amount <= 0) return 0;
        return EvaSuitPower.extract(stack, ignoreTransferLimit ? amount : Math.min(amount, getTransferLimit()), simulate);
    }
}
