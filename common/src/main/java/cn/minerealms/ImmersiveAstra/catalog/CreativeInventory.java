package cn.minerealms.ImmersiveAstra.catalog;

import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Resolve actual holders only when the tab is built, after GT registration. */
public final class CreativeInventory {
    private CreativeInventory() {}

    private static Item resolve(String id) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath(ItemCatalog.MOD_ID, id))
                .orElse(Items.AIR);
    }

    public static List<CreativeModeTab> screenTabs(List<CreativeModeTab> tabs) {
        // Both loaders omit the pinned search tab from normal sorting. A full
        // creative_mode_tab_ordering.json explicitly includes it and takes precedence.
        if (tabs.stream().anyMatch(tab -> tab.getType() == CreativeModeTab.Type.SEARCH)) return tabs;
        return CatalogPage.groupForScreen(tabs, page -> BuiltInRegistries.CREATIVE_MODE_TAB
                .get(ResourceLocation.fromNamespaceAndPath(ItemCatalog.MOD_ID, page.path)));
    }

    public static CreativeModeTab build(CatalogPage page, ResourceLocation previous, Predicate<String> loaded) {
        var entries = ItemCatalog.entries().stream().filter(e -> e.page() == page).toList();
        return CreativeModeTab.builder()
                .withTabsBefore(previous)
                .title(Component.translatable(page.titleKey()))
                .icon(() -> {
                    var icon = resolve(page.icon);
                    return new ItemStack(icon == Items.AIR ? Items.COMPASS : icon);
                })
                .displayItems((parameters, output) -> {
                    if (page == CatalogPage.EXPLORATION && loaded.test("tacz")) {
                        cn.minerealms.ImmersiveAstra.compat.tacz.TaczIntegration.addExplorationItems(output);
                    }
                    for (var entry : entries) {
                        if (!entry.requires().met(loaded)) continue;
                        var item = resolve(entry.id());
                        if (item != Items.AIR && item.isEnabled(parameters.enabledFeatures())) {
                            output.accept(item);
                        }
                    }
                }).build();
    }
}
