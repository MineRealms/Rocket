package cn.minerealms.ImmersiveAstra.frontier.proxima;

import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import net.minecraft.world.item.ItemStack;

/** Called only with GT loaded, on a disposable copy of the player's battery. */
final class CultivationPower {
    private CultivationPower() {}

    static boolean discharge(ItemStack battery) {
        var device = GTCapabilityHelper.getElectricItem(battery);
        return device != null && device.discharge(8000, device.getTier(), true, true, false) == 8000;
    }
}
