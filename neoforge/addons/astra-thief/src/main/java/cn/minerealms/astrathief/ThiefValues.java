package cn.minerealms.astrathief;

import java.util.HashSet;
import java.util.Set;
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
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.minecraft.core.registries.BuiltInRegistries;

final class ThiefValues {
    private static final TagKey<Item> VALUABLE = TagKey.create(Registries.ITEM, AstraThief.id("valuables"));
    private static final TagKey<Item> BLOCKED = TagKey.create(Registries.ITEM, AstraThief.id("never_steal"));
    // GT uses the gem processing chain for these bulk materials too.
    private static final Set<String> BULK = Set.of("coal", "charcoal", "coke", "flint", "glass", "salt", "rock_salt", "sugar");
    private static volatile Set<Item> gems = Set.of();

    // Some mods only supply a child tag (e.g. forge:gems/aquamarine). Index once
    // per server datapack load rather than walking tags for every slot on every scan.
    static void refreshGems(TagsUpdatedEvent event) {
        if (event.getUpdateCause() != TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) return;
        var found = new HashSet<Item>();
        var bulk = new HashSet<Item>();
        event.getRegistryAccess().registryOrThrow(Registries.ITEM).getTags().forEach(entry -> {
            String path = entry.getFirst().location().getPath();
            int slash = path.indexOf('/');
            String group = slash < 0 ? path : path.substring(0, slash);
            if (!group.equals("gems") && !group.endsWith("_gems")) return;
            var items = slash >= 0 && BULK.contains(path.substring(slash + 1)) ? bulk : found;
            entry.getSecond().forEach(holder -> items.add(holder.value()));
        });
        found.removeAll(bulk);
        gems = Set.copyOf(found);
    }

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
        if (stack.is(VALUABLE) || gems.contains(item)) return true;
        var rarity = stack.getRarity();
        return rarity == Rarity.RARE || rarity == Rarity.EPIC
                || stack.isEnchanted() || item instanceof ArmorItem || item instanceof TieredItem
                || item instanceof BowItem || item instanceof CrossbowItem || item instanceof ShieldItem
                || item instanceof TridentItem || item instanceof ElytraItem;
    }

    private ThiefValues() {}
}
