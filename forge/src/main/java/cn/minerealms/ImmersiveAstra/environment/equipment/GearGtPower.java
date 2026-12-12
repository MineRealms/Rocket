package cn.minerealms.ImmersiveAstra.environment.equipment;

import com.gregtechceu.gtceu.api.capability.IElectricItem;
import com.gregtechceu.gtceu.api.capability.compat.FeCompat;
import com.gregtechceu.gtceu.api.capability.forge.GTCapability;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.util.LazyOptional;
import org.jetbrains.annotations.Nullable;

/** Isolated so the Forge gear remains usable without GTCEu. */
final class GearGtPower implements IElectricItem {
    private static final int HV = 3;
    private final ItemStack stack;

    private GearGtPower(ItemStack stack) {
        this.stack = stack;
    }

    static ICapabilityProvider provider(ItemStack stack) {
        var gt = LazyOptional.<IElectricItem>of(() -> new GearGtPower(stack));
        return new ICapabilityProvider() {
            @Override
            public <T> LazyOptional<T> getCapability(Capability<T> capability, @Nullable Direction side) {
                return capability == GTCapability.CAPABILITY_ELECTRIC_ITEM ? gt.cast() : LazyOptional.empty();
            }
        };
    }

    static int ratio() { return Math.max(1, FeCompat.ratio(true)); }
    @Override public boolean canProvideChargeExternally() { return false; }
    @Override public boolean chargeable() { return true; }
    @Override public int getTier() { return HV; }
    @Override public long getTransferLimit() { return 512; }
    @Override public long getMaxCharge() { return GearPower.capacity(stack) / ratio(); }
    @Override public long getCharge() { return GearPower.stored(stack) / ratio(); }

    @Override
    public long charge(long amount, int chargerTier, boolean ignoreTransferLimit, boolean simulate) {
        if (chargerTier < HV || amount <= 0) return 0;
        int ratio = ratio();
        long limit = ignoreTransferLimit ? amount : Math.min(amount, getTransferLimit());
        int accepted = (int) Math.min(limit, (GearPower.capacity(stack) - GearPower.stored(stack)) / ratio);
        return GearPower.receive(stack, accepted * ratio, simulate) / ratio;
    }

    @Override
    public long discharge(long amount, int chargerTier, boolean ignoreTransferLimit, boolean externally, boolean simulate) {
        // Runtime consumers use the gear's own charge accounting. Never export EU.
        return 0;
    }
}
