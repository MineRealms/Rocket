package cn.minerealms.ImmersiveAstra.platform.neo;

import cn.minerealms.ImmersiveAstra.catalog.CatalogPage;
import cn.minerealms.ImmersiveAstra.catalog.CreativeInventory;
import cn.minerealms.ImmersiveAstra.catalog.ItemCatalog;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class CreativeTabs {
    private CreativeTabs() {}

    public static void register(IEventBus bus) {
        DeferredRegister<CreativeModeTab> tabs = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ItemCatalog.MOD_ID);
        for (var page : CatalogPage.values()) {
            tabs.register(page.path, () -> CreativeInventory.build(page, ModList.get()::isLoaded));
        }
        tabs.register(bus);
    }
}
