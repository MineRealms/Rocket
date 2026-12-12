package cn.minerealms.ImmersiveAstra.mixin.venus;

import cn.minerealms.ImmersiveAstra.venus.VenusGear;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Map;

@Mixin(value = AnvilMenu.class, remap = false)
abstract class VenusAnvilMixin {
    @Group(name = "venusAnvilInput", min = 1, max = 1)
    @Redirect(method = "createResult", require = 0, at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;getEnchantments(Lnet/minecraft/world/item/ItemStack;)Ljava/util/Map;"))
    private Map<Enchantment, Integer> astra$devInput(ItemStack right) {
        return astra$filterRightInput(right);
    }

    @Group(name = "venusAnvilInput", min = 1, max = 1)
    @Redirect(method = "m_6640_", require = 0, at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;m_44831_(Lnet/minecraft/world/item/ItemStack;)Ljava/util/Map;"))
    private Map<Enchantment, Integer> astra$srgInput(ItemStack right) {
        return astra$filterRightInput(right);
    }

    @Group(name = "venusAnvilApplicability", min = 1, max = 1)
    @Redirect(method = "createResult", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/enchantment/Enchantment;canEnchant(Lnet/minecraft/world/item/ItemStack;)Z"))
    private boolean astra$devCanEnchant(Enchantment enchantment, ItemStack stack) {
        return astra$canEnchant(enchantment, stack);
    }

    @Group(name = "venusAnvilApplicability", min = 1, max = 1)
    @Redirect(method = "m_6640_", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/enchantment/Enchantment;m_6081_(Lnet/minecraft/world/item/ItemStack;)Z"))
    private boolean astra$srgCanEnchant(Enchantment enchantment, ItemStack stack) {
        return astra$canEnchant(enchantment, stack);
    }

    @Group(name = "venusAnvilCompatibility", min = 1, max = 1)
    @Redirect(method = "createResult", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/enchantment/Enchantment;isCompatibleWith(Lnet/minecraft/world/item/enchantment/Enchantment;)Z"))
    private boolean astra$devCompatibility(Enchantment incoming, Enchantment existing) {
        return astra$compatible(incoming, existing);
    }

    @Group(name = "venusAnvilCompatibility", min = 1, max = 1)
    @Redirect(method = "m_6640_", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/enchantment/Enchantment;m_44695_(Lnet/minecraft/world/item/enchantment/Enchantment;)Z"))
    private boolean astra$srgCompatibility(Enchantment incoming, Enchantment existing) {
        return astra$compatible(incoming, existing);
    }

    @Unique
    private ItemStack astra$leftInput() {
        return ((AnvilMenu) (Object) this).getSlot(0).getItem();
    }

    @Unique
    private Map<Enchantment, Integer> astra$filterRightInput(ItemStack right) {
        var enchantments = EnchantmentHelper.getEnchantments(right);
        ItemStack left = astra$leftInput();
        // Creative players also use the filtered list, before vanilla bypasses canEnchant.
        if (VenusGear.isVenusGear(left)) {
            enchantments.keySet().removeIf(enchantment -> !VenusGear.acceptsEnchantment(left, enchantment));
        }
        return enchantments;
    }

    @Unique
    private static boolean astra$canEnchant(Enchantment enchantment, ItemStack stack) {
        return VenusGear.isVenusGear(stack) ? VenusGear.acceptsEnchantment(stack, enchantment) : enchantment.canEnchant(stack);
    }

    @Unique
    private boolean astra$compatible(Enchantment incoming, Enchantment existing) {
        return VenusGear.isVenusGear(astra$leftInput()) || incoming.isCompatibleWith(existing);
    }
}
