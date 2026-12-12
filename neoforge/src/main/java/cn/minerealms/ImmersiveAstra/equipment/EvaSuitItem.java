package cn.minerealms.ImmersiveAstra.equipment;

import cn.minerealms.ImmersiveAstra.lunar.LunarEVA;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import java.util.List;

/** A full pressure suit occupying only the chest slot. */
public final class EvaSuitItem extends ArmorItem {
    public EvaSuitItem() {
        super(ArmorMaterials.IRON, Type.CHESTPLATE, new Properties().durability(400));
    }

    @Override public boolean isBarVisible(ItemStack stack) { return true; }
    @Override public int getBarColor(ItemStack stack) { return 0x56c4ee; }
    @Override public int getBarWidth(ItemStack stack) {
        return Math.round(13f * LunarEVA.remainingSeconds(stack) / LunarEVA.CAPACITY_SECONDS);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> text, TooltipFlag flag) {
        super.appendHoverText(stack, context, text, flag);
        text.add(Component.translatable("astra.lunar.oxygen", LunarEVA.remainingSeconds(stack)));
        text.add(Component.translatable("astra.lunar.energy", EvaSuitPower.get(stack), EvaSuitPower.CAPACITY));
        text.add(Component.translatable("astra.lunar.refill"));
    }
}
