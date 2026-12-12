package cn.minerealms.ImmersiveAstra.mixin.venus;

import cn.minerealms.ImmersiveAstra.venus.VenusGear;
import net.minecraft.core.Holder;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = AnvilMenu.class, remap = false)
abstract class VenusAnvilMixin {
    @Unique private ItemStack astra$leftInput() {
        return ((AnvilMenu) (Object) this).getSlot(0).getItem();
    }

    @Redirect(method = "createResult", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;getEnchantmentsForCrafting(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/item/enchantment/ItemEnchantments;"))
    private ItemEnchantments astra$filterRightInput(ItemStack right) {
        var enchantments = EnchantmentHelper.getEnchantmentsForCrafting(right);
        var left = astra$leftInput();
        if (!VenusGear.isVenusGear(left)) return enchantments;
        var valid = new ItemEnchantments.Mutable(enchantments);
        valid.removeIf(enchantment -> !VenusGear.acceptsEnchantment(left, enchantment));
        return valid.toImmutable();
    }

    @Redirect(method = "createResult", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;supportsEnchantment(Lnet/minecraft/core/Holder;)Z"))
    private boolean astra$canEnchant(ItemStack stack, Holder<Enchantment> enchantment) {
        return VenusGear.isVenusGear(stack) ? VenusGear.acceptsEnchantment(stack, enchantment)
                : stack.supportsEnchantment(enchantment);
    }

    @Redirect(method = "createResult", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/enchantment/Enchantment;areCompatible(Lnet/minecraft/core/Holder;Lnet/minecraft/core/Holder;)Z"))
    private boolean astra$compatible(Holder<Enchantment> incoming, Holder<Enchantment> existing) {
        return VenusGear.isVenusGear(astra$leftInput()) || Enchantment.areCompatible(incoming, existing);
    }
}
