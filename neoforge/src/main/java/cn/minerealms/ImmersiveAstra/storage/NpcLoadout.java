package cn.minerealms.ImmersiveAstra.storage;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;

public final class NpcLoadout {
    private static final String ISSUED = "AstraNpcEquipmentIssued";
    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };
    private static final Item[] LEATHER = {
            Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS
    };
    private static final Item[] IRON = {
            Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS
    };
    private static final Item[] DIAMOND = {
            Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS
    };

    public static boolean hasIssuedEquipment(PathfinderMob mob) {
        return mob.getPersistentData().getBoolean(ISSUED);
    }

    public static void equip(PathfinderMob mob, boolean guard, boolean allowsArchery) {
        if (mob.isBaby() || hasIssuedEquipment(mob)) return;
        mob.getPersistentData().putBoolean(ISSUED, true);
        var random = mob.getRandom();
        int damage = guard ? 12 + random.nextInt(7) : 7 + random.nextInt(7);
        int armor = guard ? 18 + random.nextInt(11) : 8 + random.nextInt(13);
        if (mob.getMainHandItem().isEmpty()) {
            var weapon = new ItemStack(damage >= 15 ? Items.DIAMOND_SWORD : Items.IRON_SWORD);
            setAttribute(weapon, EquipmentSlot.MAINHAND, Attributes.ATTACK_DAMAGE, damage - 1);
            give(mob, EquipmentSlot.MAINHAND, weapon);
        }
        if (allowsArchery && mob.getOffhandItem().isEmpty() && !(mob.getMainHandItem().getItem() instanceof BowItem)
                && (guard || random.nextInt(7) == 0)) {
            give(mob, EquipmentSlot.OFFHAND, guardBow(mob));
        }
        var material = armor >= 22 ? DIAMOND : armor >= 13 ? IRON : LEATHER;
        int chest = armor * 4 / 10, legs = armor * 3 / 10, boots = armor * 2 / 10;
        int[] protection = {armor - chest - legs - boots, chest, legs, boots};
        for (int i = 0; i < ARMOR_SLOTS.length; i++) {
            var slot = ARMOR_SLOTS[i];
            if (!mob.getItemBySlot(slot).isEmpty()) continue;
            var piece = new ItemStack(material[i]);
            setAttribute(piece, slot, Attributes.ARMOR, protection[i]);
            give(mob, slot, piece);
        }
    }

    public static ItemStack guardBow(PathfinderMob mob) {
        var bow = new ItemStack(Items.BOW);
        bow.enchant(mob.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getOrThrow(Enchantments.INFINITY), 1);
        return bow;
    }

    public static void equipSidearm(PathfinderMob mob, Item item) {
        if (mob.isBaby() || hasIssuedEquipment(mob)) return;
        if (mob.getMainHandItem().isEmpty()) give(mob, EquipmentSlot.MAINHAND, new ItemStack(item));
        else if (mob.getOffhandItem().isEmpty()) give(mob, EquipmentSlot.OFFHAND, new ItemStack(item));
        mob.getPersistentData().putBoolean(ISSUED, true);
    }

    private static void setAttribute(ItemStack stack, EquipmentSlot slot, net.minecraft.core.Holder<Attribute> attribute, int value) {
        var builder = net.minecraft.world.item.component.ItemAttributeModifiers.builder();
        for (var entry : stack.getAttributeModifiers().modifiers()) {
            if (!entry.attribute().equals(attribute)) builder.add(entry.attribute(), entry.modifier(), entry.slot());
        }
        var id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("immersiveastra", "npc_equipment/" + slot.getName());
        builder.add(attribute, new AttributeModifier(id, value, AttributeModifier.Operation.ADD_VALUE),
                net.minecraft.world.entity.EquipmentSlotGroup.bySlot(slot));
        stack.set(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS, builder.build());
    }

    private static void give(PathfinderMob mob, EquipmentSlot slot, ItemStack item) {
        mob.setItemSlot(slot, item);
        mob.setDropChance(slot, 0);
    }

    private NpcLoadout() {}
}
