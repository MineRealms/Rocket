package cn.minerealms.ImmersiveAstra.frontier.exchange;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;

final class ExchangeEnchantments {
    static boolean vanishing(ItemStack stack) {
        return stack.getEnchantments().entrySet().stream()
                .anyMatch(entry -> entry.getKey().is(Enchantments.VANISHING_CURSE) && entry.getIntValue() > 0);
    }

    private ExchangeEnchantments() {}
}
