package cn.minerealms.ImmersiveAstra.mixin.venus;

import cn.minerealms.ImmersiveAstra.venus.VenusGear;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(value = EnchantmentHelper.class, remap = false)
abstract class VenusEnchantingMixin {
    @Inject(method = {"getAvailableEnchantmentResults", "m_44817_"}, at = @At("HEAD"), cancellable = true)
    private static void astra$venusOffers(int power, ItemStack stack, boolean treasure,
                                          CallbackInfoReturnable<List<EnchantmentInstance>> result) {
        if (VenusGear.isVenusGear(stack)) {
            result.setReturnValue(VenusGear.enchantmentOffers(stack, power));
        }
    }

    @Group(name = "venusTableCompatibility", min = 1, max = 1)
    @Redirect(method = "selectEnchantment", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;filterCompatibleEnchantments(Ljava/util/List;Lnet/minecraft/world/item/enchantment/EnchantmentInstance;)V"))
    private static void astra$devFilter(List<EnchantmentInstance> offers, EnchantmentInstance picked,
                                       RandomSource random, ItemStack stack, int power, boolean treasure) {
        astra$filterOffers(offers, picked, stack);
    }

    @Group(name = "venusTableCompatibility", min = 1, max = 1)
    @Redirect(method = "m_220297_", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;m_44862_(Ljava/util/List;Lnet/minecraft/world/item/enchantment/EnchantmentInstance;)V"))
    private static void astra$srgFilter(List<EnchantmentInstance> offers, EnchantmentInstance picked,
                                       RandomSource random, ItemStack stack, int power, boolean treasure) {
        astra$filterOffers(offers, picked, stack);
    }

    @Unique
    private static void astra$filterOffers(List<EnchantmentInstance> offers, EnchantmentInstance picked, ItemStack stack) {
        if (VenusGear.isVenusGear(stack)) {
            offers.removeIf(offer -> offer.enchantment == picked.enchantment);
        } else {
            EnchantmentHelper.filterCompatibleEnchantments(offers, picked);
        }
    }
}
