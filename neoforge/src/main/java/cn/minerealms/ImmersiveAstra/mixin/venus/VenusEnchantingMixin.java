package cn.minerealms.ImmersiveAstra.mixin.venus;

import cn.minerealms.ImmersiveAstra.venus.VenusGear;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = EnchantmentHelper.class, remap = false)
abstract class VenusEnchantingMixin {
    @Inject(method = "getAvailableEnchantmentResults", at = @At("HEAD"), cancellable = true)
    private static void astra$venusOffers(int power, ItemStack stack, Stream<Holder<Enchantment>> pool,
                                          CallbackInfoReturnable<List<EnchantmentInstance>> result) {
        if (VenusGear.isVenusGear(stack)) {
            result.setReturnValue(VenusGear.enchantmentOffers(stack, power, pool));
        }
    }

    @Group(name = "venusTableCompatibility", min = 1, max = 1)
    @Redirect(method = "selectEnchantment", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;filterCompatibleEnchantments(Ljava/util/List;Lnet/minecraft/world/item/enchantment/EnchantmentInstance;)V"))
    private static void astra$devFilter(List<EnchantmentInstance> offers, EnchantmentInstance picked,
                                       RandomSource random, ItemStack stack, int power, Stream<Holder<Enchantment>> pool) {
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
