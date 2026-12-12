package cn.minerealms.ImmersiveAstra.equipment;

import cn.minerealms.ImmersiveAstra.lunar.LunarEVA;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.Level;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.fml.ModList;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.function.Consumer;

/** A complete pressure suit occupies the chest slot; UsedSeconds remains compatible with old saves. */
public final class EvaSuitItem extends ArmorItem {
    private static final ArmorMaterial MATERIAL = new ArmorMaterial() {
        public int getDurabilityForType(Type type) { return 400; }
        public int getDefenseForType(Type type) { return 6; }
        public int getEnchantmentValue() { return 0; }
        public SoundEvent getEquipSound() { return SoundEvents.ARMOR_EQUIP_LEATHER; }
        public Ingredient getRepairIngredient() { return Ingredient.EMPTY; }
        public String getName() { return "immersiveastra:eva"; }
        public float getToughness() { return 0; }
        public float getKnockbackResistance() { return 0; }
    };

    public EvaSuitItem() { super(MATERIAL, Type.CHESTPLATE, new Properties()); }

    @Override public @Nullable ICapabilityProvider initCapabilities(ItemStack stack, @Nullable CompoundTag nbt) {
        var mods = ModList.get();
        return mods != null && mods.isLoaded("gtceu") ? GtEvaSuitPower.create(stack) : null;
    }

    @Override public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(cn.minerealms.ImmersiveAstra.client.rocket.EquipmentRenderer.extensions(true));
    }

    @Override public boolean isBarVisible(ItemStack stack) { return LunarEVA.remainingSeconds(stack) < LunarEVA.CAPACITY_SECONDS; }
    @Override public int getBarWidth(ItemStack stack) { return Math.round(13f * LunarEVA.remainingSeconds(stack) / LunarEVA.CAPACITY_SECONDS); }
    @Override public int getBarColor(ItemStack stack) { return LunarEVA.remainingSeconds(stack) < 300 ? 0xe57539 : 0x45bdcd; }
    @Override public String getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, @Nullable String type) {
        return "immersiveastra:spacecraft/equipment/eva_helmet.png";
    }

    @Override public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        int seconds = LunarEVA.remainingSeconds(stack);
        lines.add(Component.translatable("tooltip.immersiveastra.eva_supply", seconds / 60, seconds % 60));
        lines.add(Component.translatable("tooltip.immersiveastra.eva_power", EvaSuitPower.get(stack), EvaSuitPower.CAPACITY));
        lines.add(Component.translatable("tooltip.immersiveastra.eva_charge"));
        lines.add(Component.translatable("tooltip.immersiveastra.eva_worn"));
        lines.add(Component.translatable("tooltip.immersiveastra.eva_refill"));
    }
}
