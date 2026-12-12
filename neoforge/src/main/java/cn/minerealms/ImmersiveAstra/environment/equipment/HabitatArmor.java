package cn.minerealms.ImmersiveAstra.environment.equipment;

import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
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

import org.jetbrains.annotations.Nullable;

import java.util.List;

final class HabitatArmor extends ArmorItem implements GearPower.Device {
    private final int capacity;

    static HabitatArmor engineeringFrame() { return new HabitatArmor(Type.LEGGINGS, 80_000); }
    static HabitatArmor expeditionHelmet() { return new HabitatArmor(Type.HELMET, 48_000); }
    private HabitatArmor(Type type, int capacity) {
        super(net.minecraft.world.item.ArmorMaterials.IRON, type,
                new Properties().durability(type == Type.HELMET ? 240 : 345));
        this.capacity = capacity;
    }
    @Override public int capacity() { return capacity; }



    @Override public boolean isBarVisible(ItemStack stack) { return true; }
    @Override public int getBarWidth(ItemStack stack) { return GearPower.barWidth(stack); }
    @Override public int getBarColor(ItemStack stack) { return GearPower.stored(stack) == 0 ? 0xC57958 : 0x42C6C4; }

    @Override
    public net.minecraft.resources.ResourceLocation getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, net.minecraft.world.item.ArmorMaterial.Layer layer, boolean inner) {
        return net.minecraft.resources.ResourceLocation.parse(slot == EquipmentSlot.LEGS ? "immersiveastra:textures/models/armor/habitat_gear_frame_layer_2.png"
                : "immersiveastra:textures/models/armor/habitat_gear_mask_layer_1.png");
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable(getDescriptionId() + ".hint"));
        lines.add(Component.translatable("item.immersiveastra.habitat_gear.charge", GearPower.stored(stack), capacity));
    }
}
