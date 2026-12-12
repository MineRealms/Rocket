package cn.minerealms.ImmersiveAstra.equipment;

import com.gregtechceu.gtceu.api.capability.IElectricItem;
import com.gregtechceu.gtceu.api.capability.GTCapability;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import cn.minerealms.ImmersiveAstra.lunar.LunarSystems;

public final class GtEvaSuitPower implements IElectricItem {
    private final ItemStack stack;

    private GtEvaSuitPower(ItemStack stack) { this.stack = stack; }

    public static void register(RegisterCapabilitiesEvent event) {
        event.registerItem(GTCapability.CAPABILITY_ELECTRIC_ITEM,
                (stack, context) -> new GtEvaSuitPower(stack), LunarSystems.EVA_KIT.get(),
                LunarSystems.COLD_EVA_SUIT.get(), LunarSystems.HEAT_EVA_SUIT.get());
    }

    @Override public boolean isDischargeMode() { return false; }
    @Override public void setDischargeMode(boolean mode) {}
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
