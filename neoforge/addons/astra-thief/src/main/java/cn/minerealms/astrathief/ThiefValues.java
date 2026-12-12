package cn.minerealms.astrathief;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ElytraItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.core.registries.BuiltInRegistries;

final class ThiefValues {
    private static final TagKey<Item> VALUABLE = TagKey.create(Registries.ITEM, AstraThief.id("valuables"));
    private static final TagKey<Item> BLOCKED = TagKey.create(Registries.ITEM, AstraThief.id("never_steal"));

    static boolean valuable(ItemStack stack) {
        if (stack.isEmpty() || stack.is(BLOCKED)) return false;
        var item = stack.getItem();
        var blockedIds = ThiefConfig.BLACKLIST.get();
        var addedIds = ThiefConfig.VALUABLE.get();
        if (!blockedIds.isEmpty() || !addedIds.isEmpty()) {
            var key = BuiltInRegistries.ITEM.getKey(item);
            if (key != null) {
                String id = key.toString();
                if (blockedIds.contains(id)) return false;
                if (addedIds.contains(id)) return true;
            }
        }
        var rarity = stack.getRarity();
        return stack.is(VALUABLE) || rarity == Rarity.RARE || rarity == Rarity.EPIC
                || stack.isEnchanted() || item instanceof ArmorItem || item instanceof TieredItem
                || item instanceof BowItem || item instanceof CrossbowItem || item instanceof ShieldItem
                || item instanceof TridentItem || item instanceof ElytraItem;
    }

    private ThiefValues() {}
}
