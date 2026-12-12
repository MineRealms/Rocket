package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.Astra;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;

public final class StationParts {
    static final net.neoforged.neoforge.registries.DeferredItem<net.minecraft.world.item.Item> CORE =
            Astra.ITEMS.registerSimpleItem("s0_station_core_item");

    private StationParts() {}

    public static void init(IEventBus bus) {
        var floor = Astra.ITEMS.registerSimpleBlockItem(StationSystems.DECK);
        var window = Astra.ITEMS.registerSimpleBlockItem(StationSystems.WINDOW);
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() != CreativeModeTabs.FUNCTIONAL_BLOCKS) return;
            event.accept(floor.get());
            event.accept(window.get());
            event.accept(CORE.get());
        });
    }
}
