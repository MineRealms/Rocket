package cn.minerealms.ImmersiveAstra.catalog;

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

    public static CreativeModeTab build(CatalogPage page, Predicate<String> loaded) {
        var entries = ItemCatalog.entries().stream().filter(e -> e.page() == page).toList();
        return CreativeModeTab.builder()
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
