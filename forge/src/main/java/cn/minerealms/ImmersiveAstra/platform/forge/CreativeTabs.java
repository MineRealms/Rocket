package cn.minerealms.ImmersiveAstra.platform.forge;

import cn.minerealms.ImmersiveAstra.catalog.CatalogPage;
import cn.minerealms.ImmersiveAstra.catalog.CreativeInventory;
import cn.minerealms.ImmersiveAstra.catalog.ItemCatalog;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.DeferredRegister;

public final class CreativeTabs {
    private CreativeTabs() {}

    public static void register(IEventBus bus) {
        DeferredRegister<CreativeModeTab> tabs = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ItemCatalog.MOD_ID);
        var previous = CreativeModeTabs.SPAWN_EGGS.location();
        for (var page : CatalogPage.values()) {
            var anchor = previous;
            previous = tabs.register(page.path, () -> CreativeInventory.build(page, anchor, ModList.get()::isLoaded)).getId();
        }
        tabs.register(bus);
    }
}
