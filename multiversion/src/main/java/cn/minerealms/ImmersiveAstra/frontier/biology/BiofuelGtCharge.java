package cn.minerealms.ImmersiveAstra.frontier.biology;

import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import net.minecraft.world.item.ItemStack;

/** Only reached when GregTech is present. */
final class BiofuelGtCharge {
    private static final int FE_PER_EU = 4;

    static int charge(ItemStack stack, int available) {
        var device = GTCapabilityHelper.getElectricItem(stack);
        if (device == null || !device.chargeable() || available < FE_PER_EU) return 0;
        long charged = device.charge(available / FE_PER_EU, device.getTier(), false, false);
        return (int) (charged * FE_PER_EU);
    }

    private BiofuelGtCharge() {}
}
