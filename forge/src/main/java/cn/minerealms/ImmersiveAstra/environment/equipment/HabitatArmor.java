package cn.minerealms.ImmersiveAstra.environment.equipment;

import cn.minerealms.ImmersiveAstra.hv.HvContent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import org.jetbrains.annotations.Nullable;

import java.util.List;

final class HabitatArmor extends ArmorItem implements GearPower.Device {
    private final int capacity;

    private enum GearMaterial implements ArmorMaterial {
        FRAME("habitat_gear_frame", 345, 4, 1.0F),
        FIELDMASK("habitat_gear_mask", 240, 2, 0F);

        private final String id;
        private final int durability, defense;
        private final float toughness;

        GearMaterial(String id, int durability, int defense, float toughness) {
            this.id = id;
            this.durability = durability;
            this.defense = defense;
            this.toughness = toughness;
        }

        @Override public int getDurabilityForType(Type type) { return durability; }
        @Override public int getDefenseForType(Type type) { return defense; }
        @Override public int getEnchantmentValue() { return 8; }
        @Override public SoundEvent getEquipSound() { return SoundEvents.ARMOR_EQUIP_IRON; }
        @Override public Ingredient getRepairIngredient() {
            return Ingredient.of(this == FRAME ? HvContent.TANK_PANEL.get() : HvContent.SEAL.get());
        }
        @Override public String getName() { return "immersiveastra:" + id; }
        @Override public float getToughness() { return toughness; }
        @Override public float getKnockbackResistance() { return 0; }
    }

    static HabitatArmor engineeringFrame() { return new HabitatArmor(GearMaterial.FRAME, Type.LEGGINGS, 80_000); }
    static HabitatArmor expeditionHelmet() { return new HabitatArmor(GearMaterial.FIELDMASK, Type.HELMET, 48_000); }

    private HabitatArmor(GearMaterial material, Type type, int capacity) {
        super(material, type, new Properties());
        this.capacity = capacity;
    }

    @Override public int capacity() { return capacity; }

    @Override public ICapabilityProvider initCapabilities(ItemStack stack, @Nullable CompoundTag nbt) {
        return GearPower.provider(stack);
    }

    @Override public boolean isBarVisible(ItemStack stack) { return true; }
    @Override public int getBarWidth(ItemStack stack) { return GearPower.barWidth(stack); }
    @Override public int getBarColor(ItemStack stack) { return GearPower.stored(stack) == 0 ? 0xC57958 : 0x42C6C4; }

    @Override
    public String getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, @Nullable String layer) {
        return slot == EquipmentSlot.LEGS ? "immersiveastra:textures/models/armor/habitat_gear_frame_layer_2.png"
                : "immersiveastra:textures/models/armor/habitat_gear_mask_layer_1.png";
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable(getDescriptionId() + ".hint"));
        lines.add(Component.translatable("item.immersiveastra.habitat_gear.charge", GearPower.stored(stack), capacity));
    }
}
